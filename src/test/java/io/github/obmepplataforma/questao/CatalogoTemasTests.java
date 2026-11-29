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
        catalogo.editar(id, novoNome, "Descrição revisada", null, monitor);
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

    @Test
    void aceitaSomenteAmostraAtivaAssociadaAoTema() {
        String login = cadastrarConta("MONITOR");
        long usuario = banco.queryForObject("select id from usuario where login = ?", Long.class, login);
        long tema = catalogo.criar("Geometria " + UUID.randomUUID(), null, login).getId();
        long outroTema = catalogo.criar("Álgebra " + UUID.randomUUID(), null, login).getId();
        long arquivo = banco.queryForObject("""
            insert into arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
            values (?, 'amostra.png', 'image/png', 1) returning id
            """, Long.class, "teste/" + UUID.randomUUID());
        long questao = banco.queryForObject("""
            insert into questao (ano, fase, nivel, numero_original, arquivo_id, gabarito, dificuldade,
                                 criado_por_id, atualizado_por_id)
            values (2026, 1, 3, 32760, ?, 'A', 'FACIL', ?, ?) returning id
            """, Long.class, arquivo, usuario, usuario);
        banco.update("insert into questao_tema (questao_id, tema_id) values (?, ?)", questao, tema);

        catalogo.editar(tema, "Geometria", null, questao, login);
        entidades.flush();
        assertEquals(questao, banco.queryForObject(
            "select questao_amostra_id from tema where id = ?", Long.class, tema));

        var erro = assertThrows(IllegalArgumentException.class,
            () -> catalogo.editar(outroTema, "Álgebra", null, questao, login));
        assertEquals("Escolha uma questão ativa associada a este tema.", erro.getMessage());
    }
}
