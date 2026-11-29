package io.github.obmepplataforma.estudo;

import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class PainelAluno {
    public record Pendencia(Long id, LocalDate dia, String descricao, String tema) {}

    public record Resumo(LocalDate inicio, LocalDate fim, boolean matriculado,
                         long total, long concluidos, List<Pendencia> pendencias) {}

    private final Planejamento planejamento;

    public PainelAluno(Planejamento planejamento) {
        this.planejamento = planejamento;
    }

    public Resumo consultar(String login) {
        var plano = planejamento.consultarSemanaAtual(login);
        var pendencias = plano.dias().stream()
            .flatMap(dia -> dia.itens().stream())
            .filter(item -> !item.concluido())
            .map(item -> new Pendencia(item.id(), item.dia(), item.descricao(), item.tema()))
            .toList();
        return new Resumo(plano.inicio(), plano.fim(), plano.matriculado(), plano.total(), plano.concluidos(), pendencias);
    }
}
