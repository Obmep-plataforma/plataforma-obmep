package io.github.obmepplataforma.questao;

import io.github.obmepplataforma.armazenamento.ImagensQuestoes;
import io.github.obmepplataforma.armazenamento.ImagensQuestoes.Imagem;
import io.github.obmepplataforma.usuario.Contas;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Service
class AcervoQuestoes {
    private static final Logger LOG = LoggerFactory.getLogger(AcervoQuestoes.class);
    private static final int ITENS_POR_PAGINA = 20;

    record Resumo(Long id, short ano, short fase, short nivel, short numero, short versao, Dificuldade dificuldade) {}
    record Detalhe(Resumo resumo, List<String> temas, char gabarito, boolean imagemDisponivel,
                   boolean ativa, Long anteriorId, Long seguinteId, Instant atualizadoEm) {}
    record Edicao(long id, DadosQuestao dados, List<Tema> temasDisponiveis, boolean usada,
                  boolean imagemDisponivel, Instant atualizadoEm) {}
    record Alteracao(long id, boolean novaVersao) {}
    record ConteudoImagem(Path arquivo, String tipoMime) {}

    static class FalhaAoGravarImagem extends RuntimeException {
        FalhaAoGravarImagem(IOException causa) { super(causa); }
    }

    static class QuestaoAusente extends RuntimeException {}
    static class AlteracaoDesatualizada extends RuntimeException {}

    private final Questoes questoes;
    private final Temas temas;
    private final Contas contas;
    private final ImagensQuestoes imagens;

    AcervoQuestoes(Questoes questoes, Temas temas, Contas contas, ImagensQuestoes imagens) {
        this.questoes = questoes;
        this.temas = temas;
        this.contas = contas;
        this.imagens = imagens;
    }

    @Transactional
    public long cadastrar(DadosQuestao dados, MultipartFile arquivo, String login) {
        long autor = contas.idPorLogin(login);
        var selecionados = selecionarTemas(dados, Set.of());
        Instant agora = Instant.now();
        var metadados = novoArquivo(arquivo, agora);
        return salvar(new Questao(dados, metadados, selecionados, autor, agora));
    }

    @Transactional
    public Alteracao editar(long id, Instant atualizadoEm, DadosQuestao dados, MultipartFile imagem, String login) {
        Questao questao = bloquearAlteracao(id, atualizadoEm);
        var dadosAtuais = questao.dadosFormulario();
        var selecionados = selecionarTemas(dados, Set.copyOf(dadosAtuais.temas()));
        List<Long> idsSelecionados = selecionados.stream().map(Tema::getId).toList();
        var dadosValidados = new DadosQuestao(dados.ano(), dados.fase(), dados.nivel(), dados.numero(),
            dados.dificuldade(), dados.gabarito(), idsSelecionados);
        boolean enviouImagem = imagem != null && !imagem.isEmpty();
        if (dadosAtuais.equals(dadosValidados) && !enviouImagem) return new Alteracao(id, false);

        long autor = contas.idPorLogin(login);
        Instant agora = Instant.now();
        if (questao.usada()) {
            Arquivo arquivo = enviouImagem ? novoArquivo(imagem, agora) : copiarArquivo(questao.arquivo(), agora);
            Questao revisao = questao.revisar(dados, arquivo, selecionados, autor, agora);
            // Libera a origem no índice de questões ativas antes de inserir a revisão.
            questoes.flush();
            return new Alteracao(salvar(revisao), true);
        }
        var temasRemovidos = dadosAtuais.temas().stream().filter(tema -> !idsSelecionados.contains(tema)).toList();
        if (!temasRemovidos.isEmpty() && temas.existsByIdInAndQuestaoAmostraId(temasRemovidos, id)) {
            throw new IllegalArgumentException("Desvincule esta questão como amostra em Diagnóstico antes de remover o tema.");
        }
        if (enviouImagem) {
            Arquivo arquivoAtual = questao.arquivo();
            String chaveAnterior = arquivoAtual.chave();
            arquivoAtual.substituir(gravarImagem(imagem), nomeOriginal(imagem.getOriginalFilename()), agora);
            removerImagemAoConcluir(chaveAnterior, TransactionSynchronization.STATUS_COMMITTED);
        } else if (!imagemDisponivel(questao)) {
            throw new IllegalArgumentException("A imagem atual está indisponível. Envie uma nova imagem para salvar a edição.");
        }
        questao.editar(dados, selecionados, autor, agora);
        return new Alteracao(salvar(questao), false);
    }

    @Transactional
    public void retirar(long id, Instant atualizadoEm, String login) {
        Questao questao = bloquearAlteracao(id, atualizadoEm);
        questao.retirar(contas.idPorLogin(login), Instant.now());
    }

    private Questao bloquearAlteracao(long id, Instant atualizadoEm) {
        Questao questao = questoes.buscarParaAlterar(id).orElseThrow(QuestaoAusente::new);
        if (!questao.ativa() || !questao.atualizadoEm().equals(atualizadoEm)) throw new AlteracaoDesatualizada();
        return questao;
    }

    private List<Tema> selecionarTemas(DadosQuestao dados, Set<Long> existentes) {
        var ids = new LinkedHashSet<>(dados.temas());
        var selecionados = temas.buscarParaQuestao(ids).stream()
            .filter(tema -> tema.isAtivo() || existentes.contains(tema.getId())).toList();
        if (selecionados.size() != ids.size()) {
            throw new IllegalArgumentException(existentes.isEmpty() ? "Selecione apenas temas ativos do acervo."
                : "Para adicionar um tema, selecione um tema ativo do acervo.");
        }
        return selecionados;
    }

    private long salvar(Questao questao) {
        try {
            return questoes.saveAndFlush(questao).id();
        } catch (DataIntegrityViolationException erro) {
            for (Throwable causa = erro; causa != null; causa = causa.getCause()) {
                if (causa instanceof ConstraintViolationException violacao
                        && ("uq_questao_origem_versao".equals(violacao.getConstraintName())
                        || "uq_questao_origem_ativa".equals(violacao.getConstraintName()))) {
                    throw new IllegalArgumentException("Já existe uma questão com esse ano, fase, nível e número.", erro);
                }
            }
            throw erro;
        }
    }

    private Arquivo novoArquivo(MultipartFile arquivo, Instant agora) {
        Imagem imagem = gravarImagem(arquivo);
        return new Arquivo(imagem, nomeOriginal(arquivo.getOriginalFilename()), agora);
    }

    private Arquivo copiarArquivo(Arquivo original, Instant agora) {
        try {
            Imagem copia = imagens.copiar(original.chave());
            removerImagemAoConcluir(copia.chave(), TransactionSynchronization.STATUS_ROLLED_BACK);
            return new Arquivo(copia, original.nomeOriginal(), agora);
        } catch (IOException erro) {
            LOG.warn("Não foi possível copiar a imagem da questão.", erro);
            throw new FalhaAoGravarImagem(erro);
        }
    }

    private Imagem gravarImagem(MultipartFile arquivo) {
        if (arquivo == null || arquivo.isEmpty()) {
            throw new IllegalArgumentException("Selecione a imagem da questão.");
        }
        try (var entrada = arquivo.getInputStream()) {
            Imagem imagem = imagens.gravar(entrada, arquivo.getSize());
            removerImagemAoConcluir(imagem.chave(), TransactionSynchronization.STATUS_ROLLED_BACK);
            return imagem;
        } catch (IOException erro) {
            LOG.warn("Não foi possível gravar a imagem de questão.", erro);
            throw new FalhaAoGravarImagem(erro);
        }
    }

    private void removerImagemAoConcluir(String chave, int situacaoEsperada) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int situacao) {
                if (situacao != situacaoEsperada) return;
                try {
                    imagens.remover(chave);
                } catch (IOException erro) {
                    LOG.warn("Não foi possível remover a imagem {} após a transação.", chave, erro);
                }
            }
        });
    }

    private static String nomeOriginal(String nome) {
        if (nome == null || nome.isBlank()) return "imagem";
        String normalizado = nome.replace('\\', '/');
        String base = normalizado.substring(normalizado.lastIndexOf('/') + 1)
            .replaceAll("\\p{Cntrl}", "").strip();
        if (base.isEmpty()) return "imagem";
        return base.substring(0, base.offsetByCodePoints(0, Math.min(255, base.codePointCount(0, base.length()))));
    }

    @Transactional(readOnly = true)
    public Page<Resumo> listar(Short ano, Short nivel, Dificuldade dificuldade, Long tema, boolean retiradas, int pagina) {
        return questoes.consultar(ano, nivel, dificuldade, tema, !retiradas, PageRequest.of(pagina, ITENS_POR_PAGINA))
            .map(AcervoQuestoes::resumir);
    }

    @Transactional(readOnly = true)
    public Optional<Detalhe> detalhe(long id) {
        return questoes.findById(id).map(q -> new Detalhe(resumir(q),
            q.temas().stream().map(Tema::getNome).sorted().toList(), q.gabarito(),
            imagemDisponivel(q), q.ativa(), q.questaoAnteriorId(),
            q.ativa() ? null : questoes.buscarIdDaRevisao(id).orElse(null), q.atualizadoEm()));
    }

    @Transactional(readOnly = true)
    public Optional<Edicao> edicao(long id) {
        return questoes.findById(id).filter(Questao::ativa).map(q -> {
            var dados = q.dadosFormulario();
            var disponiveis = temas.findAllByOrderByNomeAsc().stream()
                .filter(tema -> tema.isAtivo() || dados.temas().contains(tema.getId())).toList();
            return new Edicao(id, dados, disponiveis, q.usada(), imagemDisponivel(q), q.atualizadoEm());
        });
    }

    @Transactional(readOnly = true)
    public Optional<ConteudoImagem> imagem(long id) {
        return questoes.findById(id)
            .map(Questao::arquivo)
            .flatMap(arquivo -> imagens.localizar(arquivo.chave())
                .map(caminho -> new ConteudoImagem(caminho, arquivo.tipoMime())));
    }

    private boolean imagemDisponivel(Questao q) {
        return imagens.localizar(q.arquivo().chave()).isPresent();
    }

    private static Resumo resumir(Questao q) {
        return new Resumo(q.id(), q.ano(), q.fase(), q.nivel(), q.numero(), q.versao(), q.dificuldade());
    }
}
