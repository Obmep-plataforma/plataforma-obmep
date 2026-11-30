package io.github.obmepplataforma.questao;

import io.github.obmepplataforma.usuario.Contas;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CatalogoTemas {
    record Amostra(Long id, short ano, short fase, short nivel, short numero, short versao, Dificuldade dificuldade) {
        public String rotulo() {
            return "Questão " + numero + " · " + ano + " · nível " + nivel + " · fase " + fase + " · versão " + versao;
        }
    }

    record Edicao(Tema tema, List<Amostra> amostras) {
        public boolean amostraDisponivel() {
            return amostras.stream().anyMatch(amostra -> amostra.id().equals(tema.getQuestaoAmostraId()));
        }
    }

    private final Temas temas;
    private final Contas contas;
    private final Questoes questoes;

    CatalogoTemas(Temas temas, Contas contas, Questoes questoes) {
        this.temas = temas;
        this.contas = contas;
        this.questoes = questoes;
    }

    List<Tema> listar() {
        return temas.findAllByOrderByNomeAsc();
    }

    Tema obter(long id) {
        return temas.findById(id).orElseThrow();
    }

    Edicao edicao(long id) {
        Tema tema = obter(id);
        return new Edicao(tema, questoes.buscarAmostrasAtivas(id).stream().map(CatalogoTemas::resumir).toList());
    }

    List<Edicao> configuracaoDiagnostico() {
        var porTema = questoes.buscarAmostrasDosTemasAtivos().stream().collect(Collectors.groupingBy(
            Questoes.AmostraPorTema::getTemaId,
            Collectors.mapping(amostra -> new Amostra(amostra.getId(), amostra.getAno(), amostra.getFase(),
                amostra.getNivel(), amostra.getNumero(), amostra.getVersao(), amostra.getDificuldade()),
                Collectors.toList())));
        return temas.findAllByAtivoTrueOrderByNomeAsc().stream()
            .map(tema -> new Edicao(tema, porTema.getOrDefault(tema.getId(), List.of())))
            .toList();
    }

    @Transactional
    public Tema criar(String nome, String descricao, String login) {
        return salvar(new Tema(nome, descricao, contas.idPorLogin(login)));
    }

    @Transactional
    public void editar(long id, String nome, String descricao, Long questaoAmostra, String login) {
        bloquearAmostra(questaoAmostra);
        Tema tema = paraAlterar(id);
        long autor = contas.idPorLogin(login);
        validarAmostra(id, questaoAmostra);
        tema.alterar(nome, descricao, autor);
        tema.definirQuestaoAmostra(questaoAmostra, autor);
        salvar(tema);
    }

    @Transactional
    public String definirAmostra(long id, Long questaoAmostra, String login) {
        bloquearAmostra(questaoAmostra);
        Tema tema = paraAlterar(id);
        if (!tema.isAtivo()) throw new IllegalArgumentException("Ative o tema antes de configurar a amostra.");
        validarAmostra(id, questaoAmostra);
        tema.definirQuestaoAmostra(questaoAmostra, contas.idPorLogin(login));
        return tema.getNome();
    }

    @Transactional
    public void definirAtivo(long id, boolean ativo, String login) {
        paraAlterar(id).definirAtivo(ativo, contas.idPorLogin(login));
    }

    private Tema paraAlterar(long id) {
        return temas.buscarParaAlterar(id).orElseThrow();
    }

    private void bloquearAmostra(Long questaoAmostra) {
        if (questaoAmostra != null) questoes.buscarParaAlterar(questaoAmostra);
    }

    private void validarAmostra(long tema, Long questaoAmostra) {
        if (questaoAmostra != null && questoes.buscarAmostraAtiva(tema, questaoAmostra).isEmpty()) {
            throw new IllegalArgumentException("Escolha uma questão ativa associada a este tema.");
        }
    }

    private Tema salvar(Tema tema) {
        try {
            return temas.saveAndFlush(tema);
        } catch (DataIntegrityViolationException ex) {
            // O nome é a única chave única fornecida pelo usuário.
            if (ex.getMostSpecificCause() instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                throw new IllegalArgumentException("Já existe um tema com esse nome.", ex);
            }
            throw ex;
        }
    }

    private static Amostra resumir(Questao questao) {
        return new Amostra(questao.id(), questao.ano(), questao.fase(), questao.nivel(), questao.numero(), questao.versao(),
            questao.dificuldade());
    }
}
