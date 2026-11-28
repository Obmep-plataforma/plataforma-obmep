package io.github.obmepplataforma.questao;

import static org.junit.jupiter.api.Assertions.*;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class CatalogoTemasTests {
    @Autowired CatalogoTemas catalogo;
    @Autowired JdbcTemplate banco;
    @Autowired EntityManager entidades;

    private String cadastrarConta(String perfil) {
        String login = "t05-" + UUID.randomUUID();
        banco.update("insert into usuario (login, nome, senha_hash, perfil) values (?, 'Teste', 'teste', ?)",
                login, perfil);
        return login;
    }

    @Test
    void preservaIdentidadeEAutoriaAoEditarEInativar() {
        String professor = cadastrarConta("PROFESSOR");
        String monitor = cadastrarConta("MONITOR");
        long id = catalogo.criar("Tema " + UUID.randomUUID(), null, professor).getId();
        String novoNome = "Tema " + UUID.randomUUID();
        catalogo.editar(id, novoNome, "Descrição revisada", monitor);
        catalogo.definirAtivo(id, false, monitor);
        entidades.flush();
        entidades.clear();

        Tema tema = catalogo.obter(id);
        assertFalse(tema.isAtivo());
        assertEquals(novoNome, tema.getNome());
        assertEquals("Descrição revisada", tema.getDescricao());
        assertEquals(1, banco.queryForObject("""
                select count(*) from tema t
                join usuario criador on criador.id = t.criado_por_id
                join usuario editor on editor.id = t.atualizado_por_id
                where t.id = ? and criador.login = ? and editor.login = ?
                """, Integer.class, id, professor, monitor));
    }

    @Test
    void reservaNomeMesmoAposInativacao() {
        String login = cadastrarConta("MONITOR");
        String nome = "Tema " + UUID.randomUUID();
        long id = catalogo.criar(nome, null, login).getId();
        catalogo.definirAtivo(id, false, login);
        IllegalArgumentException erro = assertThrows(IllegalArgumentException.class,
                () -> catalogo.criar("  " + nome.toUpperCase(java.util.Locale.ROOT) + "  ", null, login));
        assertEquals("Já existe um tema com esse nome.", erro.getMessage());
    }
}
