package io.github.obmepplataforma.simulado;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consultas do aluno sobre os próprios simulados. Outro aluno não encontra o simulado. */
@Service
public class ConsultaSimulados {
    public record Recente(Long id, String titulo, OffsetDateTime criadoEm) {}
    record Resumo(Long id, String titulo, String descricao, OffsetDateTime criadoEm, int questoes) {}
    record Painel(boolean matriculado, List<VinculosSimulado.TemaDisponivel> temas, List<Resumo> simulados) {}
    record QuestaoDoSimulado(short ordem, short ano, short fase, short nivel, short numero) {}
    /**
     * podeResponder: o simulado está publicado e é da matrícula vigente. emAndamento: a tentativa mais recente está aberta.
     * temTentativa: o aluno já começou o simulado alguma vez. temResultado: há tentativa concluída.
     */
    record Detalhe(Long id, String titulo, String descricao, OffsetDateTime criadoEm, List<QuestaoDoSimulado> questoes,
                   boolean podeResponder, boolean emAndamento, boolean temTentativa, boolean temResultado) {}

    private final Atividades atividades;
    private final Tentativas tentativas;
    private final VinculosSimulado vinculos;
    private final Clock relogio;

    ConsultaSimulados(Atividades atividades, Tentativas tentativas, VinculosSimulado vinculos,
                      @Qualifier("relogioSimulado") Clock relogio) {
        this.atividades = atividades;
        this.tentativas = tentativas;
        this.vinculos = vinculos;
        this.relogio = relogio.withZone(CalendarioSimulado.FUSO);
    }

    /** Simulados disponíveis da participação já autorizada para o painel. */
    @Transactional(readOnly = true)
    public List<Recente> recentes(long participacao) {
        return atividades.findTop3ByTipoAndEstadoAndParticipacaoDestinatariaIdOrderByCriadoEmDescIdDesc(
                Atividade.Tipo.SIMULADO, Atividade.Estado.PUBLICADA, participacao)
            .stream()
            .map(simulado -> new Recente(simulado.id(), simulado.titulo(), local(simulado.criadoEm())))
            .toList();
    }

    /** Formulário e simulados da matrícula vigente. Sem matrícula, a tela só mostra o aviso. */
    @Transactional(readOnly = true)
    public Painel painel(String login) {
        return vinculos.matriculaAtual(login, LocalDate.now(relogio), false)
            .map(matricula -> new Painel(true, vinculos.temasAtivos(), atividades
                .findByTipoAndParticipacaoDestinatariaIdOrderByCriadoEmDescIdDesc(Atividade.Tipo.SIMULADO, matricula.participacao())
                .stream()
                .map(simulado -> new Resumo(simulado.id(), simulado.titulo(), simulado.descricao(),
                    local(simulado.criadoEm()), simulado.questoes().size()))
                .toList()))
            .orElseGet(() -> new Painel(false, List.of(), List.of()));
    }

    @Transactional(readOnly = true)
    public Optional<Detalhe> abrir(String login, long id) {
        return atividades.findByIdAndTipo(id, Atividade.Tipo.SIMULADO)
            .filter(simulado -> vinculos.participacaoDaConta(simulado.participacaoDestinatariaId(), login))
            .map(simulado -> {
                var composicao = simulado.questoes();
                var origens = vinculos.origens(composicao.stream().map(AtividadeQuestao::questaoId).toList());
                long participacao = simulado.participacaoDestinatariaId();
                var ultima = tentativas.findTopByAtividadeIdAndParticipacaoAlunoIdOrderByNumeroDesc(simulado.id(), participacao);
                boolean vigente = vinculos.matriculaAtual(login, LocalDate.now(relogio), false)
                    .map(matricula -> matricula.participacao() == participacao)
                    .orElse(false);
                return new Detalhe(simulado.id(), simulado.titulo(), simulado.descricao(), local(simulado.criadoEm()),
                    composicao.stream().map(item -> {
                        var origem = origens.get(item.questaoId());
                        return new QuestaoDoSimulado(item.ordem(), origem.ano(), origem.fase(), origem.nivel(), origem.numero());
                    }).toList(),
                    vigente && simulado.estado() == Atividade.Estado.PUBLICADA,
                    ultima.map(tentativa -> tentativa.estado() == Tentativa.Estado.EM_ANDAMENTO).orElse(false),
                    ultima.isPresent(),
                    tentativas.existsByAtividadeIdAndParticipacaoAlunoIdAndEstado(
                        simulado.id(), participacao, Tentativa.Estado.CONCLUIDA));
            });
    }

    private static OffsetDateTime local(OffsetDateTime instante) {
        return instante.atZoneSameInstant(CalendarioSimulado.FUSO).toOffsetDateTime();
    }
}
