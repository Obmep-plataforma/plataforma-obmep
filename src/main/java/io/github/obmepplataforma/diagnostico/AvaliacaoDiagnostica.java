package io.github.obmepplataforma.diagnostico;

import io.github.obmepplataforma.questao.UsoQuestoes;
import java.time.*;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.NoSuchElementException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AvaliacaoDiagnostica {
    public enum Situacao { SEM_MATRICULA, INDISPONIVEL, NAO_INICIADO, EM_ANDAMENTO, CONCLUIDO }

    public record Item(long id, long temaId, String tema, long questaoId, short ano, short fase, short numero,
                       String dificuldade, RespostaDiagnostico resposta) {
        public boolean pendente() { return resposta == null; }
    }

    public record Visao(Situacao situacao, Long diagnosticoId, List<Item> itens, Item atual,
                        long respondidos, long total) {
        public long pendentes() { return total - respondidos; }
        public boolean podeConcluir() { return total > 0 && respondidos == total; }
    }

    public record Recomendacao(String tema, RespostaDiagnostico resposta) {}

    public record Resultado(long diagnosticoId, List<Recomendacao> recomendacoes, boolean reaplicacaoAberta) {}

    public record ResumoPainel(Situacao situacao, long pendentes, List<Recomendacao> recomendacoes) {
        public boolean disponivel() { return situacao != Situacao.SEM_MATRICULA && situacao != Situacao.INDISPONIVEL; }
    }

    private final Diagnosticos diagnosticos;
    private final VinculosDiagnostico vinculos;
    private final UsoQuestoes usoQuestoes;
    private final Clock relogio;

    AvaliacaoDiagnostica(Diagnosticos diagnosticos, VinculosDiagnostico vinculos, UsoQuestoes usoQuestoes,
                         @Qualifier("relogioDiagnostico") Clock relogio) {
        this.diagnosticos = diagnosticos;
        this.vinculos = vinculos;
        this.usoQuestoes = usoQuestoes;
        this.relogio = relogio.withZone(CalendarioDiagnostico.FUSO);
    }

    @Transactional
    public Visao abrir(String login, Long temaSelecionado) {
        Long participacao = participacao(login, true).orElse(null);
        if (participacao == null) return vazio(Situacao.SEM_MATRICULA);
        Diagnostico aberto = diagnosticos.buscarAbertoParaAlterar(participacao).orElse(null);
        if (aberto == null) {
            if (concluido(participacao) != null) return vazio(Situacao.CONCLUIDO);
            List<VinculosDiagnostico.Amostra> amostras = vinculos.amostrasElegiveis();
            if (amostras.isEmpty()) return vazio(Situacao.INDISPONIVEL);
            aberto = iniciar(participacao, amostras);
        } else {
            incluirAmostras(aberto, vinculos.amostrasElegiveis());
        }
        aberto = diagnosticos.saveAndFlush(aberto);
        return visao(aberto.id(), temaSelecionado);
    }

    @Transactional
    public void refazer(String login, long resultadoId) {
        long participacao = participacao(login, true)
            .orElseThrow(() -> new AccessDeniedException("É necessário ter uma matrícula ativa para refazer o diagnóstico."));
        Diagnostico vigente = concluido(participacao);
        if (vigente == null || vigente.id() != resultadoId) {
            throw new NoSuchElementException("Diagnóstico concluído não encontrado.");
        }
        if (diagnosticos.existsByParticipacaoAlunoIdAndEstado(participacao, Diagnostico.Estado.EM_ANDAMENTO)) return;

        List<VinculosDiagnostico.Amostra> amostras = vinculos.amostrasElegiveis();
        if (amostras.isEmpty()) throw new IllegalArgumentException("Ainda não há questões de amostra para um novo diagnóstico.");
        diagnosticos.saveAndFlush(iniciar(participacao, amostras));
    }

    @Transactional
    public Long responder(String login, long item, RespostaDiagnostico resposta) {
        Diagnostico diagnostico = abertoParaAlterar(login);
        diagnostico.responder(item, resposta, agora());
        diagnosticos.saveAndFlush(diagnostico);
        return proximoPendente(diagnostico.id(), item, false);
    }

    @Transactional(readOnly = true)
    public Long pular(String login, long item) {
        Diagnostico diagnostico = aberto(login);
        return proximoPendente(diagnostico.id(), item, true);
    }

    @Transactional
    public void concluir(String login) {
        Diagnostico diagnostico = abertoParaAlterar(login);
        diagnostico.concluir(agora());
        diagnosticos.saveAndFlush(diagnostico);
    }

    @Transactional(readOnly = true)
    public Resultado resultado(String login) {
        long participacao = participacao(login, false)
            .orElseThrow(() -> new AccessDeniedException("É necessário ter uma matrícula ativa para ver o diagnóstico."));
        Diagnostico concluido = concluido(participacao);
        if (concluido == null) throw new NoSuchElementException("Diagnóstico concluído não encontrado.");
        return new Resultado(concluido.id(), recomendacoes(vinculos.itens(concluido.id())),
            diagnosticos.existsByParticipacaoAlunoIdAndEstado(participacao, Diagnostico.Estado.EM_ANDAMENTO));
    }

    @Transactional(readOnly = true)
    public ResumoPainel resumo(String login) {
        Long participacao = participacao(login, false).orElse(null);
        if (participacao == null) return new ResumoPainel(Situacao.SEM_MATRICULA, 0, List.of());
        Diagnostico concluido = concluido(participacao);
        if (concluido != null) {
            return new ResumoPainel(Situacao.CONCLUIDO, 0, recomendacoes(vinculos.itens(concluido.id())));
        }
        Diagnostico aberto = diagnosticos.findByParticipacaoAlunoIdAndEstado(
            participacao, Diagnostico.Estado.EM_ANDAMENTO).orElse(null);
        if (aberto != null) {
            var itens = vinculos.itens(aberto.id());
            return new ResumoPainel(Situacao.EM_ANDAMENTO, itens.stream().filter(VinculosDiagnostico.Item::pendente).count(),
                List.of());
        }
        Situacao situacao = vinculos.existemAmostrasElegiveis() ? Situacao.NAO_INICIADO : Situacao.INDISPONIVEL;
        return new ResumoPainel(situacao, 0, List.of());
    }

    @Transactional(readOnly = true)
    public boolean precisaResponder(String login) {
        Long participacao = participacao(login, false).orElse(null);
        if (participacao == null) return false;
        if (diagnosticos.existsByParticipacaoAlunoIdAndEstado(participacao, Diagnostico.Estado.CONCLUIDO)) return false;
        return diagnosticos.existsByParticipacaoAlunoIdAndEstado(participacao, Diagnostico.Estado.EM_ANDAMENTO)
            || vinculos.existemAmostrasElegiveis();
    }

    @Transactional(readOnly = true)
    public boolean podeVerAmostra(String login, long questao) {
        return vinculos.amostraPertenceAoDiagnosticoAtual(login, hoje(), questao);
    }

    private Visao visao(long diagnostico, Long temaSelecionado) {
        List<Item> itens = vinculos.itens(diagnostico).stream().map(AvaliacaoDiagnostica::item).toList();
        Item atual = temaSelecionado == null ? null : itens.stream()
            .filter(item -> item.temaId() == temaSelecionado).findFirst().orElse(null);
        if (atual == null) atual = itens.stream().filter(Item::pendente).findFirst().orElse(itens.getFirst());
        long respondidos = itens.stream().filter(item -> !item.pendente()).count();
        return new Visao(Situacao.EM_ANDAMENTO, diagnostico, itens, atual, respondidos, itens.size());
    }

    private Long proximoPendente(long diagnostico, long itemAtual, boolean incluirAtualSeUnico) {
        List<VinculosDiagnostico.Item> itens = vinculos.itens(diagnostico);
        int indice = -1;
        for (int i = 0; i < itens.size(); i++) if (itens.get(i).id() == itemAtual) indice = i;
        if (indice < 0) throw new AccessDeniedException("Tema indisponível para este diagnóstico.");
        for (int passo = 1; passo <= itens.size(); passo++) {
            var candidato = itens.get((indice + passo) % itens.size());
            if (candidato.pendente() && (incluirAtualSeUnico || candidato.id() != itemAtual)) return candidato.temaId();
        }
        return null;
    }

    private Diagnostico abertoParaAlterar(String login) {
        long participacao = participacao(login, true)
            .orElseThrow(() -> new AccessDeniedException("É necessário ter uma matrícula ativa para responder."));
        return diagnosticos.buscarAbertoParaAlterar(participacao)
            .orElseThrow(() -> new NoSuchElementException("Diagnóstico em andamento não encontrado."));
    }

    private Diagnostico aberto(String login) {
        long participacao = participacao(login, false)
            .orElseThrow(() -> new AccessDeniedException("É necessário ter uma matrícula ativa para responder."));
        return diagnosticos.findByParticipacaoAlunoIdAndEstado(participacao, Diagnostico.Estado.EM_ANDAMENTO)
            .orElseThrow(() -> new NoSuchElementException("Diagnóstico em andamento não encontrado."));
    }

    private Diagnostico concluido(long participacao) {
        return diagnosticos.findTopByParticipacaoAlunoIdAndEstadoOrderByConcluidoEmDescIdDesc(
            participacao, Diagnostico.Estado.CONCLUIDO).orElse(null);
    }

    private java.util.Optional<Long> participacao(String login, boolean bloquear) {
        return vinculos.participacaoAtual(login, hoje(), bloquear);
    }

    private void incluirAmostras(Diagnostico diagnostico, List<VinculosDiagnostico.Amostra> amostras) {
        var temasIncluidos = diagnostico.itens().stream().map(ItemDiagnostico::temaId).collect(Collectors.toSet());
        var novas = amostras.stream().filter(amostra -> !temasIncluidos.contains(amostra.temaId())).toList();
        usoQuestoes.registrar(novas.stream().map(VinculosDiagnostico.Amostra::questaoId).toList());
        novas.forEach(amostra -> diagnostico.incluir(amostra.temaId(), amostra.questaoId()));
    }

    private Diagnostico iniciar(long participacao, List<VinculosDiagnostico.Amostra> amostras) {
        Diagnostico diagnostico = Diagnostico.iniciar(participacao, agora());
        incluirAmostras(diagnostico, amostras);
        return diagnostico;
    }

    private static Item item(VinculosDiagnostico.Item item) {
        return new Item(item.id(), item.temaId(), item.tema(), item.questaoId(), item.ano(), item.fase(), item.numero(),
            item.dificuldade(), item.resposta());
    }

    private static List<Recomendacao> recomendacoes(List<VinculosDiagnostico.Item> itens) {
        return itens.stream().filter(item -> item.resposta() != null)
            .sorted(Comparator.comparingInt((VinculosDiagnostico.Item item) -> prioridade(item.resposta()))
                .thenComparing(VinculosDiagnostico.Item::tema))
            .map(item -> new Recomendacao(item.tema(), item.resposta())).toList();
    }

    private static int prioridade(RespostaDiagnostico resposta) {
        return switch (resposta) {
            case NAO_ESTUDADO -> 0;
            case EM_ESTUDO -> 1;
            case DOMINADO -> 2;
        };
    }

    private Visao vazio(Situacao situacao) { return new Visao(situacao, null, List.of(), null, 0, 0); }
    private LocalDate hoje() { return LocalDate.now(relogio); }
    private OffsetDateTime agora() { return OffsetDateTime.now(relogio); }
}
