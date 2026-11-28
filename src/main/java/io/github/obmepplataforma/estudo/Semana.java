package io.github.obmepplataforma.estudo;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.stream.IntStream;

record Semana(LocalDate inicio) {
    static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    Semana {
        if (inicio == null || inicio.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw new IllegalArgumentException("A semana deve começar na segunda-feira.");
        }
    }

    static Semana de(LocalDate dia) {
        return new Semana(dia.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)));
    }

    LocalDate fim() { return inicio.plusDays(6); }

    List<LocalDate> dias() {
        return IntStream.range(0, 7).mapToObj(inicio::plusDays).toList();
    }

    boolean editavel(LocalDate hoje) {
        return !inicio.isBefore(de(hoje).inicio());
    }

    void exigirEdicao(LocalDate hoje) {
        if (!editavel(hoje)) {
            throw new IllegalArgumentException("Semanas passadas ficam disponíveis somente para consulta.");
        }
    }

    void exigirDia(LocalDate dia) {
        if (dia == null || dia.isBefore(inicio) || dia.isAfter(fim())) {
            throw new IllegalArgumentException("Escolha um dia da semana exibida.");
        }
    }
}
