package io.github.obmepplataforma.questao;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class TemaTests {
    @Test
    void limpaCamposMantendoNomeDeExibicao() {
        Tema tema = new Tema("  Geometria  ", "  Figuras planas  ", 1);
        assertEquals("Geometria", tema.getNome());
        assertEquals("Figuras planas", tema.getDescricao());
        assertTrue(tema.isAtivo());
        tema.alterar("Álgebra", "  ", 2);
        assertNull(tema.getDescricao());
    }

    @Test
    void rejeitaNomeVazioOuAcimaDoLimite() {
        assertThrows(IllegalArgumentException.class, () -> new Tema("  ", null, 1));
        assertThrows(IllegalArgumentException.class, () -> new Tema("a".repeat(101), null, 1));
        assertDoesNotThrow(() -> new Tema("a".repeat(100), null, 1));
    }

    @Test
    void inativarEReativarMantemOConteudo() {
        Tema tema = new Tema("Geometria", "Figuras", 1);
        tema.definirAtivo(false, 2);
        assertFalse(tema.isAtivo());
        assertEquals("Figuras", tema.getDescricao());
        tema.definirAtivo(true, 2);
        assertTrue(tema.isAtivo());
    }

    @Test
    void associaERemoveQuestaoAmostra() {
        Tema tema = new Tema("Geometria", null, 1);
        tema.definirQuestaoAmostra(42L, 2);
        assertEquals(42L, tema.getQuestaoAmostraId());
        tema.definirQuestaoAmostra(null, 2);
        assertNull(tema.getQuestaoAmostraId());
    }
}
