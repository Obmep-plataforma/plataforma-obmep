package io.github.obmepplataforma.simulado;

import io.github.obmepplataforma.questao.UsoQuestoes;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Começa a tentativa do simulado e grava as alternativas do aluno (RF10), sem expor o gabarito. */
@Service
class ResolucaoSimulado {
    private final Atividades atividades;
    private final Tentativas tentativas;
    private final VinculosSimulado vinculos;
    private final UsoQuestoes usoQuestoes;
    private final Clock relogio;

    ResolucaoSimulado(Atividades atividades, Tentativas tentativas, VinculosSimulado vinculos,
                      UsoQuestoes usoQuestoes, @Qualifier("relogioSimulado") Clock relogio) {
        this.atividades = atividades;
        this.tentativas = tentativas;
        this.vinculos = vinculos;
        this.usoQuestoes = usoQuestoes;
        this.relogio = relogio.withZone(CalendarioSimulado.FUSO);
    }

    /**
     * Começa a tentativa ou devolve a que já está em andamento. Ao começar, registra o uso das versões
     * das questões antes de expô-las, conforme o contrato de UsoQuestoes (T07).
     */
    @Transactional
    public long iniciar(String login, long simuladoId) {
        return iniciar(login, simuladoId, null);
    }

    @Transactional
    public long iniciar(String login, long simuladoId, Long tentativaEsperada) {
        Atividade simulado = simuladoParaResponder(login, simuladoId);
        long participacao = simulado.participacaoDestinatariaId();
        return tentativas.findByAtividadeIdAndParticipacaoAlunoIdAndEstado(simuladoId, participacao, Tentativa.Estado.EM_ANDAMENTO)
            .filter(tentativa -> tentativaEsperada == null || tentativaEsperada.equals(tentativa.id()))
            .map(tentativa -> {
                tentativa.retomar(OffsetDateTime.now(relogio));
                return tentativa.id();
            })
            .orElseGet(() -> {
                if (tentativaEsperada != null) throw semTentativaAberta(simuladoId, participacao);
                usoQuestoes.registrar(simulado.questoes().stream().map(AtividadeQuestao::questaoId).toList());
                int numero = tentativas.findTopByAtividadeIdAndParticipacaoAlunoIdOrderByNumeroDesc(simuladoId, participacao)
                    .map(anterior -> anterior.numero() + 1)
                    .orElse(1);
                return tentativas.saveAndFlush(Tentativa.iniciar(simuladoId, participacao, numero, OffsetDateTime.now(relogio))).id();
            });
    }

    /** Marca ou troca a alternativa da questão na posição informada da tentativa em andamento. */
    @Transactional
    public void marcar(String login, long simuladoId, int ordem, String alternativa) {
        marcar(login, simuladoId, ordem, alternativa, null);
    }

    @Transactional
    public void marcar(String login, long simuladoId, int ordem, String alternativa, Long tentativaEsperada) {
        char letra = letra(alternativa);
        Atividade simulado = simuladoParaResponder(login, simuladoId);
        tentativaAtiva(simulado, tentativaEsperada).marcar(questao(simulado, ordem), letra, OffsetDateTime.now(relogio));
    }

    @Transactional
    public void salvarESair(String login, long simuladoId, long tentativaId, int ordem, String alternativa) {
        Atividade simulado = simuladoParaResponder(login, simuladoId);
        Tentativa tentativa = tentativaAberta(simulado, tentativaId);
        if (tentativa.pausada()) return;
        OffsetDateTime agora = OffsetDateTime.now(relogio);
        if (alternativa != null) tentativa.marcar(questao(simulado, ordem), letra(alternativa), agora);
        tentativa.pausar(agora);
    }

    @Transactional
    public int registrarTempo(String login, long simuladoId, long tentativaId, boolean reabrir) {
        Atividade simulado = simuladoParaResponder(login, simuladoId);
        Tentativa tentativa = tentativaAtiva(simulado, tentativaId);
        OffsetDateTime agora = OffsetDateTime.now(relogio);
        if (reabrir) tentativa.retomar(agora);
        return tentativa.registrarTempo(agora);
    }

    private static AtividadeQuestao questao(Atividade simulado, int ordem) {
        return simulado.questoes().stream()
            .filter(item -> item.ordem() == ordem)
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Questão inexistente neste simulado."));
    }

    private Tentativa tentativaAberta(Atividade simulado, Long tentativaEsperada) {
        long participacao = simulado.participacaoDestinatariaId();
        return tentativas.findByAtividadeIdAndParticipacaoAlunoIdAndEstado(
                simulado.id(), participacao, Tentativa.Estado.EM_ANDAMENTO)
            .filter(tentativa -> tentativaEsperada == null || tentativaEsperada.equals(tentativa.id()))
            .orElseThrow(() -> semTentativaAberta(simulado.id(), participacao));
    }

    private Tentativa tentativaAtiva(Atividade simulado, Long tentativaEsperada) {
        Tentativa tentativa = tentativaAberta(simulado, tentativaEsperada);
        exigirCronometroAtivo(tentativa);
        return tentativa;
    }

    private static void exigirCronometroAtivo(Tentativa tentativa) {
        if (tentativa.pausada()) throw new IllegalStateException("Continue o simulado para voltar a responder.");
    }

    /** Sem tentativa em andamento: explica se o simulado já foi finalizado ou se ainda precisa começar. */
    private IllegalStateException semTentativaAberta(long simuladoId, long participacao) {
        boolean finalizado = tentativas.findTopByAtividadeIdAndParticipacaoAlunoIdOrderByNumeroDesc(simuladoId, participacao)
            .filter(ultima -> ultima.estado() == Tentativa.Estado.CONCLUIDA)
            .isPresent();
        return new IllegalStateException(finalizado
            ? "Este simulado já foi finalizado. Para responder de novo, refaça o simulado."
            : "Comece o simulado para responder.");
    }

    /** Finalização recusada porque há questões sem resposta. A tentativa continua em andamento. */
    static class TentativaIncompleta extends IllegalStateException {
        private final List<Short> pendentes;

        TentativaIncompleta(List<Short> pendentes) {
            super("Responda todas as questões antes de finalizar. " + descrever(pendentes));
            this.pendentes = List.copyOf(pendentes);
        }

        List<Short> pendentes() { return pendentes; }

        private static String descrever(List<Short> pendentes) {
            if (pendentes.size() == 1) return "Falta a questão " + pendentes.getFirst() + ".";
            var numeros = pendentes.stream().map(String::valueOf).toList();
            return "Faltam as questões " + String.join(", ", numeros.subList(0, numeros.size() - 1))
                + " e " + numeros.getLast() + ".";
        }
    }

    /**
     * Finaliza a tentativa em andamento quando todas as questões têm resposta (dicionário de dados).
     * Repetir a finalização devolve a tentativa já concluída sem alterar a data nem as respostas.
     */
    @Transactional
    public long concluir(String login, long simuladoId) {
        return concluir(login, simuladoId, null);
    }

    @Transactional
    public long concluir(String login, long simuladoId, Long tentativaEsperada) {
        Atividade simulado = simuladoParaResponder(login, simuladoId);
        long participacao = simulado.participacaoDestinatariaId();
        var aberta = tentativas.findByAtividadeIdAndParticipacaoAlunoIdAndEstado(
            simuladoId, participacao, Tentativa.Estado.EM_ANDAMENTO);
        if (aberta.isEmpty()) {
            return tentativas.findTopByAtividadeIdAndParticipacaoAlunoIdOrderByNumeroDesc(simuladoId, participacao)
                .filter(ultima -> ultima.estado() == Tentativa.Estado.CONCLUIDA)
                .filter(ultima -> tentativaEsperada == null || tentativaEsperada.equals(ultima.id()))
                .map(Tentativa::id)
                .orElseThrow(() -> new IllegalStateException("Comece o simulado para responder."));
        }
        Tentativa tentativa = aberta.get();
        if (tentativaEsperada != null && !tentativaEsperada.equals(tentativa.id())) {
            throw new IllegalStateException("Abra a tentativa atual para finalizar o simulado.");
        }
        exigirCronometroAtivo(tentativa);
        List<Short> pendentes = simulado.questoes().stream()
            .filter(questao -> tentativa.resposta(questao.id()).isEmpty())
            .map(AtividadeQuestao::ordem)
            .toList();
        if (!pendentes.isEmpty()) throw new TentativaIncompleta(pendentes);
        tentativa.concluir(simulado.questoes().size(), OffsetDateTime.now(relogio));
        return tentativa.id();
    }

    /**
     * O simulado precisa pertencer à matrícula vigente do aluno. Simulado alheio ou de edição encerrada
     * fica só para consulta. A trava da matrícula coloca em fila os pedidos simultâneos do mesmo aluno.
     */
    private Atividade simuladoParaResponder(String login, long simuladoId) {
        var matricula = vinculos.matriculaAtual(login, LocalDate.now(relogio), true)
            .orElseThrow(() -> new AccessDeniedException("É necessário ter uma matrícula ativa para responder simulados."));
        return atividades.findByIdAndTipo(simuladoId, Atividade.Tipo.SIMULADO)
            .filter(simulado -> simulado.participacaoDestinatariaId() == matricula.participacao())
            .filter(simulado -> simulado.estado() == Atividade.Estado.PUBLICADA)
            .orElseThrow(() -> new AccessDeniedException("Simulado indisponível para esta conta."));
    }

    private static char letra(String alternativa) {
        if (alternativa == null || alternativa.length() != 1
                || alternativa.charAt(0) < 'A' || alternativa.charAt(0) > 'E') {
            throw new IllegalArgumentException("Escolha uma alternativa de A a E.");
        }
        return alternativa.charAt(0);
    }
}
