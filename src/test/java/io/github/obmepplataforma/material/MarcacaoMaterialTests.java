package io.github.obmepplataforma.material;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class MarcacaoMaterialTests {
    @Autowired CatalogoMateriais catalogo;
    @Autowired JdbcTemplate banco;
    String loginAluno = "aluno-marcacao-" + UUID.randomUUID();
    String loginOutroAluno = "outro-marcacao-" + UUID.randomUUID();
    String loginMonitor = "monitor-marcacao-" + UUID.randomUUID();
    long aluno;
    long outroAluno;
    long material;

    @BeforeEach
    void preparar() {
        aluno = conta(loginAluno, "ALUNO");
        outroAluno = conta(loginOutroAluno, "ALUNO");
        long monitor = conta(loginMonitor, "MONITOR");
        material = banco.queryForObject("""
            INSERT INTO material (tipo, titulo, url, criado_por_id, atualizado_por_id)
            VALUES ('LINK', 'Material de teste', 'https://example.org', ?, ?) RETURNING id
            """, Long.class, monitor, monitor);
    }

    @Test
    void marcaEDesmarcaUmaVezParaCadaAluno() {
        assertTrue(catalogo.definirEstudado(material, loginAluno, true));
        assertTrue(catalogo.definirEstudado(material, loginAluno, true));
        assertEquals(1, marcacoes(aluno));
        assertEquals(0, marcacoes(outroAluno));

        assertTrue(catalogo.definirEstudado(material, loginOutroAluno, true));
        assertTrue(catalogo.definirEstudado(material, loginAluno, false));
        assertTrue(catalogo.definirEstudado(material, loginAluno, false));
        assertEquals(0, marcacoes(aluno));
        assertEquals(1, marcacoes(outroAluno));
    }

    @Test
    void preservaMarcacaoAoInativarEMaterialInativoRecusaNovasMarcacoes() {
        assertTrue(catalogo.definirEstudado(material, loginAluno, true));
        banco.update("UPDATE material SET ativo = false WHERE id = ?", material);

        assertFalse(catalogo.definirEstudado(material, loginOutroAluno, true));
        assertFalse(catalogo.definirEstudado(material, loginAluno, false));
        assertFalse(catalogo.definirEstudado(-1, loginOutroAluno, true));
        assertEquals(1, marcacoes(aluno));
        assertEquals(0, marcacoes(outroAluno));
    }

    @Test
    void recusaQuemNaoTemContaDeAlunoAtivaELiberada() {
        banco.update("UPDATE usuario SET ativo = false WHERE id = ?", aluno);
        banco.update("UPDATE usuario SET deve_trocar_senha = true WHERE id = ?", outroAluno);

        assertThrows(AccessDeniedException.class, () -> catalogo.definirEstudado(material, loginAluno, true));
        assertThrows(AccessDeniedException.class, () -> catalogo.definirEstudado(material, loginOutroAluno, true));
        assertThrows(AccessDeniedException.class, () -> catalogo.definirEstudado(material, loginMonitor, true));
        assertThrows(AccessDeniedException.class, () -> catalogo.definirEstudado(material, "aluno-inexistente", true));
        assertEquals(0, marcacoes(aluno));
        assertEquals(0, marcacoes(outroAluno));
    }

    private long conta(String login, String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (login, nome, perfil, senha_hash, deve_trocar_senha)
            VALUES (?, 'Conta de teste', ?, 'hash-teste', false) RETURNING id
            """, Long.class, login, perfil);
    }

    private int marcacoes(long usuario) {
        return banco.queryForObject("""
            SELECT count(*) FROM material_estudado WHERE usuario_id = ? AND material_id = ?
            """, Integer.class, usuario, material);
    }
}
