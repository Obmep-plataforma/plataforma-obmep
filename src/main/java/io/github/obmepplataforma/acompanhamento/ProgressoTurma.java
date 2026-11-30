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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Progresso e desempenho dos alunos de uma edição (RF22 e RF23), conforme os dados calculados do §5.1.
 * os indicadores saem do plano semanal (T11) e das tentativas concluídas (T10) a cada consulta.
 */
@Service
class ProgressoTurma {
    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");

    record Acertos(long corretas, long respondidas) {
        /** Sem respostas, o percentual não se aplica. */
        public Integer percentual() {
            return respondidas == 0 ? null : (int) Math.round(corretas * 100.0 / respondidas);
        }
    }

    record DesempenhoTema(String tema, Acertos acertos) {}
    record DesempenhoAluno(EdicaoVisivel edicao, long participacao, String nome, List<DesempenhoTema> temas) {}

    /**
     * Indicadores de um aluno da edição. O plano vale para a semana consultada. As atividades realizadas
     * contam as atividades distintas com pelo menos uma tentativa concluída. Acertos e atividades
     * realizadas abrangem a edição inteira.
     */
    record Aluno(long participacao, String nome, String login, boolean contaAtiva,
                 int itensPlano, int itensConcluidos, int atividadesRealizadas, Acertos acertos) {
        /** Sem itens na semana, a tela mostra "Sem planejamento" em vez de zero por cento (§5.1). */
        public boolean semPlanejamento() { return itensPlano == 0; }

        /** Itens concluídos divididos pelos itens da semana, em porcentagem inteira. */
        public int percentualPlano() {
            return itensPlano == 0 ? 0 : (int) Math.round(itensConcluidos * 100.0 / itensPlano);
        }
    }

    record Turma(long edicao, LocalDate inicioSemana, LocalDate fimSemana, List<Aluno> alunos) {}

    /** Edição que a pessoa pode acompanhar, com a situação da tela de edições: Ativa, Programada, Encerrada ou Inativa. */
    record EdicaoVisivel(long id, short ano, LocalDate fim, String situacao) {
        public boolean vigente() { return "Ativa".equals(situacao); }
    }

    /**
     * O que o painel da equipe mostra. Sem edição visível, edicao e turma ficam nulas e a tela só mostra
     * o aviso. encerrada indica que a edição escolhida já terminou e, por isso, abre na última semana dela.
     */
    record Painel(List<EdicaoVisivel> edicoes, EdicaoVisivel edicao, boolean encerrada, Turma turma) {
        public boolean semEdicao() { return edicao == null; }
    }

    private final VinculosAcompanhamento vinculos;
    private final Clock relogio;

    ProgressoTurma(VinculosAcompanhamento vinculos, @Qualifier("relogioAcompanhamento") Clock relogio) {
        this.vinculos = vinculos;
        this.relogio = relogio.withZone(CalendarioAcompanhamento.FUSO);
    }

    /**
     * Painel da equipe (RF22 e RNF12). O professor acompanha todas as edições, e o monitor só as edições
     * em que tem vínculo ativo. Sem edição pedida, abre a vigente mais recente entre as visíveis ou, sem
     * nenhuma vigente, a mais recente. Sem semana pedida, abre a semana atual ou, se a edição já terminou,
     * a última semana dela. Uma edição que a conta não pode ver é recusada, mesmo pedida pelo endereço.
     */
    @Transactional(readOnly = true)
    Painel abrir(String login, Long edicao, LocalDate semana) {
        LocalDate hoje = LocalDate.now(relogio);
        List<EdicaoVisivel> edicoes = vinculos.edicoesVisiveis(login, hoje);
        EdicaoVisivel escolhida;
        if (edicao != null) {
            escolhida = exigirEdicaoVisivel(edicoes, edicao);
        } else if (edicoes.isEmpty()) {
            return new Painel(List.of(), null, false, null);
        } else {
            escolhida = edicoes.stream().filter(EdicaoVisivel::vigente).findFirst().orElse(edicoes.getFirst());
        }
        boolean encerrada = escolhida.fim() != null && escolhida.fim().isBefore(hoje);
        LocalDate dia = semana != null ? semana : encerrada ? escolhida.fim() : hoje;
        return new Painel(edicoes, escolhida, encerrada, consultar(escolhida.id(), dia));
    }

    /** Detalhe da matrícula da edição escolhida, com as mesmas permissões do painel da turma. */
    @Transactional(readOnly = true)
    DesempenhoAluno desempenho(String login, long edicao, long participacao) {
        var escolhida = exigirEdicaoVisivel(vinculos.edicoesVisiveis(login, LocalDate.now(relogio)), edicao);
        String nome = vinculos.nomeDoAluno(edicao, participacao)
            .orElseThrow(() -> new AccessDeniedException("Aluno indisponível nesta edição."));
        var temas = vinculos.desempenhoPorTema(edicao, participacao).stream()
            .sorted(Comparator.comparing(DesempenhoTema::tema, Collator.getInstance(PT_BR)))
            .toList();
        return new DesempenhoAluno(escolhida, participacao, nome, temas);
    }

    private static EdicaoVisivel exigirEdicaoVisivel(List<EdicaoVisivel> edicoes, long edicao) {
        return edicoes.stream().filter(opcao -> opcao.id() == edicao).findFirst()
            .orElseThrow(() -> new AccessDeniedException("Edição indisponível para esta conta."));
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
