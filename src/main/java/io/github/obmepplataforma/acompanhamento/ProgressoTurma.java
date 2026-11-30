package io.github.obmepplataforma.acompanhamento;

import java.text.Collator;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Progresso dos alunos de uma edição (RF22), conforme os dados calculados do §5.1. Nada é gravado:
 * os indicadores saem do plano semanal (T11) e das tentativas concluídas (T10) a cada consulta.
 */
@Service
class ProgressoTurma {
    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");

    /**
     * Indicadores de um aluno da edição. O plano vale para a semana consultada. As atividades realizadas
     * contam, em toda a edição, as atividades distintas com pelo menos uma tentativa concluída.
     */
    record Aluno(long participacao, String nome, String login, boolean contaAtiva,
                 int itensPlano, int itensConcluidos, int atividadesRealizadas) {
        /** Sem itens na semana, a tela mostra "Sem planejamento" em vez de zero por cento (§5.1). */
        public boolean semPlanejamento() { return itensPlano == 0; }

        /** Itens concluídos divididos pelos itens da semana, em porcentagem inteira. */
        public int percentualPlano() {
            return itensPlano == 0 ? 0 : (int) Math.round(itensConcluidos * 100.0 / itensPlano);
        }
    }

    record Turma(long edicao, LocalDate inicioSemana, LocalDate fimSemana, List<Aluno> alunos) {}

    private final VinculosAcompanhamento vinculos;
    private final Clock relogio;

    ProgressoTurma(VinculosAcompanhamento vinculos, @Qualifier("relogioAcompanhamento") Clock relogio) {
        this.vinculos = vinculos;
        this.relogio = relogio.withZone(CalendarioAcompanhamento.FUSO);
    }

    /** Segunda-feira da semana de hoje, no fuso de São Paulo. */
    LocalDate semanaAtual() {
        return inicioDaSemana(LocalDate.now(relogio));
    }

    static LocalDate inicioDaSemana(LocalDate dia) {
        return dia.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    /**
     * Alunos matriculados na edição, em ordem alfabética, com o plano da semana que contém o dia
     * informado. Sem dia, usa a semana atual.
     */
    @Transactional(readOnly = true)
    Turma consultar(long edicao, LocalDate dia) {
        LocalDate inicio = dia == null ? semanaAtual() : inicioDaSemana(dia);
        Comparator<Aluno> ordem = Comparator.comparing(Aluno::nome, Collator.getInstance(PT_BR))
            .thenComparing(Aluno::login);
        List<Aluno> alunos = vinculos.alunos(edicao, inicio).stream().sorted(ordem).toList();
        return new Turma(edicao, inicio, inicio.plusDays(6), alunos);
    }
}
