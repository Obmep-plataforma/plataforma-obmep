package io.github.obmepplataforma.estudo;

import static org.junit.jupiter.api.Assertions.*;
import java.time.*;
import org.junit.jupiter.api.Test;

class SemanaTests {
    @Test
    void domingoPertenceASemanaAnteriorESegundaIniciaOutra() {
        assertEquals(LocalDate.of(2026, 11, 23), Semana.de(LocalDate.of(2026, 11, 29)).inicio());
        Semana semana = Semana.de(LocalDate.of(2026, 11, 30));
        assertEquals(LocalDate.of(2026, 11, 30), semana.inicio());
        assertEquals(LocalDate.of(2026, 12, 6), semana.fim());
        assertEquals(7, semana.dias().size());
    }

    @Test
    void viradaDaSemanaUsaDataDeSaoPaulo() {
        Instant instante = Instant.parse("2026-11-30T02:59:59Z");
        LocalDate domingo = instante.atZone(Semana.FUSO).toLocalDate();
        assertEquals(LocalDate.of(2026, 11, 23), Semana.de(domingo).inicio());
        LocalDate segunda = instante.plusSeconds(1).atZone(Semana.FUSO).toLocalDate();
        assertEquals(LocalDate.of(2026, 11, 30), Semana.de(segunda).inicio());
    }

    @Test
    void somenteSemanasAtuaisEFuturasAceitamAlteracoes() {
        LocalDate hoje = LocalDate.of(2026, 11, 28);
        assertThrows(IllegalArgumentException.class, () -> Semana.de(hoje.minusWeeks(1)).exigirEdicao(hoje));
        assertDoesNotThrow(() -> Semana.de(hoje).exigirEdicao(hoje));
        assertDoesNotThrow(() -> Semana.de(hoje.plusWeeks(1)).exigirEdicao(hoje));
    }

    @Test
    void rejeitaDiaForaDaSemanaEInicioQueNaoSejaSegunda() {
        Semana semana = Semana.de(LocalDate.of(2026, 11, 28));
        assertDoesNotThrow(() -> semana.exigirDia(semana.fim()));
        assertThrows(IllegalArgumentException.class, () -> semana.exigirDia(semana.inicio().minusDays(1)));
        assertThrows(IllegalArgumentException.class, () -> semana.exigirDia(semana.fim().plusDays(1)));
        assertThrows(IllegalArgumentException.class, () -> semana.exigirDia(null));
        assertThrows(IllegalArgumentException.class, () -> new Semana(LocalDate.of(2026, 11, 29)));
    }
}
