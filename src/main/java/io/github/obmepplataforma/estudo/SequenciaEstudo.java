package io.github.obmepplataforma.estudo;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
class SequenciaEstudo {
    record Dia(LocalDate data, boolean estudado, boolean hoje) {}
    record Resumo(int diasConsecutivos, boolean estudouHoje, List<Dia> ultimosDias) {}

    private final JdbcClient banco;
    private final Clock relogio;

    SequenciaEstudo(JdbcClient banco, @Qualifier("relogioEstudo") Clock relogio) {
        this.banco = banco;
        this.relogio = relogio.withZone(Semana.FUSO);
    }

    Resumo consultar(long participacao) {
        OffsetDateTime agora = OffsetDateTime.now(relogio);
        LocalDate hoje = agora.toLocalDate();
        Set<LocalDate> datas = Set.copyOf(banco.sql("""
            SELECT CAST(timezone(:fuso, i.concluido_em) AS date) AS dia
            FROM item_plano i
            JOIN plano_semanal p ON p.id = i.plano_semanal_id
            WHERE p.participacao_aluno_id = :participacao AND i.concluido_em <= :agora
            UNION
            SELECT CAST(timezone(:fuso, t.concluida_em) AS date) AS dia
            FROM tentativa t
            WHERE t.participacao_aluno_id = :participacao AND t.concluida_em <= :agora
            """)
            .param("fuso", Semana.FUSO.getId())
            .param("participacao", participacao)
            .param("agora", agora)
            .query((rs, linha) -> rs.getObject("dia", LocalDate.class))
            .list());

        boolean estudouHoje = datas.contains(hoje);
        LocalDate dia = estudouHoje ? hoje : hoje.minusDays(1);
        int consecutivos = 0;
        while (datas.contains(dia)) {
            consecutivos++;
            dia = dia.minusDays(1);
        }

        List<Dia> ultimosDias = IntStream.rangeClosed(0, 6)
            .mapToObj(hoje.minusDays(6)::plusDays)
            .map(data -> new Dia(data, datas.contains(data), data.equals(hoje)))
            .toList();
        return new Resumo(consecutivos, estudouHoje, ultimosDias);
    }
}
