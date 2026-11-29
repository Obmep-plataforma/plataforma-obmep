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

    record Resumo(Long id, short ano, short fase, short nivel, short numero, Dificuldade dificuldade) {}
    record Detalhe(Resumo resumo, List<String> temas, char gabarito, boolean imagemDisponivel) {}
    record ConteudoImagem(Path arquivo, String tipoMime) {}

    static class FalhaAoGravarImagem extends RuntimeException {
        FalhaAoGravarImagem(IOException causa) { super(causa); }
    }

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
        var ids = new LinkedHashSet<>(dados.temas());
        var selecionados = temas.buscarAtivosParaQuestao(ids);
        if (selecionados.size() != ids.size()) {
            throw new IllegalArgumentException("Selecione apenas temas ativos do acervo.");
        }

        Imagem imagem = gravarImagem(arquivo);
        Instant agora = Instant.now();
        var metadados = new Arquivo(imagem, nomeOriginal(arquivo.getOriginalFilename()), agora);
        var questao = new Questao(dados, metadados, selecionados, autor, agora);
        try {
            return questoes.saveAndFlush(questao).id();
        } catch (DataIntegrityViolationException erro) {
            for (Throwable causa = erro; causa != null; causa = causa.getCause()) {
                if (causa instanceof ConstraintViolationException violacao
                        && "uq_questao_origem_versao".equals(violacao.getConstraintName())) {
                    throw new IllegalArgumentException("Já existe uma questão com esse ano, fase, nível e número.", erro);
                }
            }
            throw erro;
        }
    }

    private Imagem gravarImagem(MultipartFile arquivo) {
        if (arquivo == null || arquivo.isEmpty()) {
            throw new IllegalArgumentException("Selecione a imagem da questão.");
        }
        try (var entrada = arquivo.getInputStream()) {
            Imagem imagem = imagens.gravar(entrada, arquivo.getSize());
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int situacao) {
                    if (situacao != STATUS_ROLLED_BACK) return;
                    try {
                        imagens.remover(imagem.chave());
                    } catch (IOException erro) {
                        LOG.warn("Não foi possível remover a imagem {} após rollback.", imagem.chave(), erro);
                    }
                }
            });
            return imagem;
        } catch (IOException erro) {
            LOG.warn("Não foi possível gravar a imagem de questão.", erro);
            throw new FalhaAoGravarImagem(erro);
        }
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
    public Page<Resumo> listar(Short ano, Short nivel, Dificuldade dificuldade, Long tema, int pagina) {
        return questoes.consultar(ano, nivel, dificuldade, tema, PageRequest.of(pagina, ITENS_POR_PAGINA))
            .map(AcervoQuestoes::resumir);
    }

    @Transactional(readOnly = true)
    public Optional<Detalhe> detalhe(long id) {
        return questoes.findByIdAndAtivoTrue(id).map(q -> new Detalhe(resumir(q),
            q.temas().stream().map(Tema::getNome).sorted().toList(), q.gabarito(),
            imagens.localizar(q.arquivo().chave()).isPresent()));
    }

    @Transactional(readOnly = true)
    public Optional<ConteudoImagem> imagem(long id) {
        return questoes.findByIdAndAtivoTrue(id)
            .map(Questao::arquivo)
            .flatMap(arquivo -> imagens.localizar(arquivo.chave())
                .map(caminho -> new ConteudoImagem(caminho, arquivo.tipoMime())));
    }

    private static Resumo resumir(Questao q) {
        return new Resumo(q.id(), q.ano(), q.fase(), q.nivel(), q.numero(), q.dificuldade());
    }
}
