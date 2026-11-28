package io.github.obmepplataforma.questao;

import io.github.obmepplataforma.usuario.Contas;
import java.sql.SQLException;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CatalogoTemas {
    private final Temas temas;
    private final Contas contas;

    CatalogoTemas(Temas temas, Contas contas) {
        this.temas = temas;
        this.contas = contas;
    }

    List<Tema> listar() {
        return temas.findAllByOrderByNomeAsc();
    }

    Tema obter(long id) {
        return temas.findById(id).orElseThrow();
    }

    @Transactional
    public Tema criar(String nome, String descricao, String login) {
        return salvar(new Tema(nome, descricao, contas.idPorLogin(login)));
    }

    @Transactional
    public void editar(long id, String nome, String descricao, String login) {
        Tema tema = paraAlterar(id);
        tema.alterar(nome, descricao, contas.idPorLogin(login));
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
}
