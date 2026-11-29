package io.github.obmepplataforma.estudo;

import io.github.obmepplataforma.diagnostico.AvaliacaoDiagnostica;
import io.github.obmepplataforma.simulado.ConsultaSimulados;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class PainelAluno {
    public record Pendencia(Long id, LocalDate dia, String descricao, String tema) {}

    public record Resumo(LocalDate inicio, LocalDate fim, boolean matriculado,
                         long total, long concluidos, List<Pendencia> pendencias,
                         List<ConsultaSimulados.Recente> simulados,
                         AvaliacaoDiagnostica.ResumoPainel diagnostico) {}

    private final Planejamento planejamento;
    private final ConsultaSimulados simulados;
    private final AvaliacaoDiagnostica diagnostico;

    PainelAluno(Planejamento planejamento, ConsultaSimulados simulados, AvaliacaoDiagnostica diagnostico) {
        this.planejamento = planejamento;
        this.simulados = simulados;
        this.diagnostico = diagnostico;
    }

    public Resumo consultar(String login) {
        var plano = planejamento.consultarSemanaAtual(login);
        var pendencias = plano.dias().stream()
            .flatMap(dia -> dia.itens().stream())
            .filter(item -> !item.concluido())
            .map(item -> new Pendencia(item.id(), item.dia(), item.descricao(), item.tema()))
            .toList();
        List<ConsultaSimulados.Recente> recentes = plano.matriculado()
            ? simulados.recentes(plano.participacao()) : List.of();
        return new Resumo(plano.inicio(), plano.fim(), plano.matriculado(), plano.total(), plano.concluidos(),
            pendencias, recentes, diagnostico.resumo(login));
    }
}
