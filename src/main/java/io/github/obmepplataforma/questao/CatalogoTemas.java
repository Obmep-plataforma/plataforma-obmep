package io.github.obmepplataforma.questao;

import io.github.obmepplataforma.usuario.Contas;
import java.sql.SQLException;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CatalogoTemas {
    record Amostra(Long id, short ano, short fase, short numero, short versao, Dificuldade dificuldade) {
        public String rotulo() {
            return "OBMEP " + ano + " · fase " + fase + " · questão " + numero + " · versão " + versao;
        }
    }

    record Edicao(Tema tema, List<Amostra> amostras) {}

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

    @Transactional
    public Tema criar(String nome, String descricao, String login) {
        return salvar(new Tema(nome, descricao, contas.idPorLogin(login)));
    }

    @Transactional
    public void editar(long id, String nome, String descricao, Long questaoAmostra, String login) {
        Tema tema = paraAlterar(id);
        long autor = contas.idPorLogin(login);
        if (questaoAmostra != null && questoes.buscarAmostraAtiva(id, questaoAmostra).isEmpty()) {
            throw new IllegalArgumentException("Escolha uma questão ativa associada a este tema.");
        }
        tema.alterar(nome, descricao, autor);
        tema.definirQuestaoAmostra(questaoAmostra, autor);
        salvar(tema);
    }

    @Transactional
    public void definirAtivo(long id, boolean ativo, String login) {
        paraAlterar(id).definirAtivo(ativo, contas.idPorLogin(login));
    }

    private Tema paraAlterar(long id) {
        return temas.buscarParaAlterar(id).orElseThrow();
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
        return new Amostra(questao.id(), questao.ano(), questao.fase(), questao.numero(), questao.versao(),
            questao.dificuldade());
    }
}
