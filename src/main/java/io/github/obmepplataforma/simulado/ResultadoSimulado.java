package io.github.obmepplataforma.simulado;

import java.text.Collator;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Corrige a tentativa concluída e monta o resultado do simulado (RF11), conforme os dados calculados do §5.1.
 * O gabarito só sai daqui, e só para tentativa concluída (RNF13). O resultado não é gravado: ele é
 * recalculado a partir das respostas e da versão exata de cada questão, que fica imutável depois do uso.
 */
@Service
class ResultadoSimulado {
    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");

    record Item(short ordem, short ano, short fase, short nivel, short numero, List<String> temas,
                char marcada, char gabarito) {
        public boolean correta() { return marcada == gabarito; }
    }
    record DesempenhoTema(String tema, int acertos, int total) {
        public int percentual() { return total == 0 ? 0 : (int) Math.round(acertos * 100.0 / total); }
    }
    record TentativaConcluida(long simuladoId, String titulo, short anoEdicao, short numero,
                             OffsetDateTime concluidaEm) {}
    record Resultado(Long simuladoId, String titulo, short tentativa, OffsetDateTime concluidaEm,
                     int acertos, int respondidas, List<DesempenhoTema> porTema, List<Item> itens) {
        /** Acertos divididos pelas questões respondidas, em porcentagem inteira. */
        public int percentual() {
            return respondidas == 0 ? 0 : (int) Math.round(acertos * 100.0 / respondidas);
        }
    }

    private final Atividades atividades;
    private final Tentativas tentativas;
    private final VinculosSimulado vinculos;

    ResultadoSimulado(Atividades atividades, Tentativas tentativas, VinculosSimulado vinculos) {
        this.atividades = atividades;
        this.tentativas = tentativas;
        this.vinculos = vinculos;
    }

    /** Resultado da tentativa concluída mais recente. Vazio para outra conta ou antes da primeira conclusão. */
    @Transactional(readOnly = true)
    public Optional<Resultado> ultimo(String login, long simuladoId) {
        return simuladoDaConta(login, simuladoId)
            .flatMap(simulado -> tentativas
                .findTopByAtividadeIdAndParticipacaoAlunoIdAndEstadoOrderByNumeroDesc(
                    simuladoId, simulado.participacaoDestinatariaId(), Tentativa.Estado.CONCLUIDA)
                .map(tentativa -> corrigir(simulado, tentativa)));
    }

    /** Histórico pessoal de tentativas concluídas (RF13), incluindo edições encerradas. */
    @Transactional(readOnly = true)
    public List<TentativaConcluida> historico(String login) {
        return vinculos.historico(login);
    }

    /** Corrige a tentativa concluída pedida pelo aluno, com as mesmas regras do resultado imediato. */
    @Transactional(readOnly = true)
    public Optional<Resultado> daTentativa(String login, long simuladoId, short numero) {
        return simuladoDaConta(login, simuladoId)
            .flatMap(simulado -> tentativas.findByAtividadeIdAndParticipacaoAlunoIdAndNumeroAndEstado(
                simuladoId, simulado.participacaoDestinatariaId(), numero, Tentativa.Estado.CONCLUIDA)
                .map(tentativa -> corrigir(simulado, tentativa)));
    }

    private Optional<Atividade> simuladoDaConta(String login, long simuladoId) {
        return atividades.findByIdAndTipo(simuladoId, Atividade.Tipo.SIMULADO)
            .filter(simulado -> vinculos.participacaoDaConta(simulado.participacaoDestinatariaId(), login));
    }

    private Resultado corrigir(Atividade simulado, Tentativa tentativa) {
        var composicao = simulado.questoes();
        var ids = composicao.stream().map(AtividadeQuestao::questaoId).toList();
        var gabaritos = vinculos.gabaritos(ids);
        var temas = vinculos.temasDasQuestoes(ids);
        var origens = vinculos.origens(ids);
        List<Item> itens = new ArrayList<>();
        for (AtividadeQuestao questao : composicao) {
            tentativa.resposta(questao.id()).ifPresent(resposta -> {
                var origem = origens.get(questao.questaoId());
                itens.add(new Item(questao.ordem(), origem.ano(), origem.fase(), origem.nivel(), origem.numero(),
                    temas.getOrDefault(questao.questaoId(), List.of()), resposta.alternativa(),
                    gabaritos.get(questao.questaoId())));
            });
        }
        // Uma questão com vários temas contribui igualmente para todos eles (§5.1).
        Map<String, int[]> contagem = new TreeMap<>(Collator.getInstance(PT_BR));
        for (Item item : itens) {
            for (String tema : item.temas()) {
                int[] placar = contagem.computeIfAbsent(tema, nome -> new int[2]);
                placar[1]++;
                if (item.correta()) placar[0]++;
            }
        }
        var porTema = contagem.entrySet().stream()
            .map(entrada -> new DesempenhoTema(entrada.getKey(), entrada.getValue()[0], entrada.getValue()[1]))
            .toList();
        int acertos = (int) itens.stream().filter(Item::correta).count();
        return new Resultado(simulado.id(), simulado.titulo(), tentativa.numero(),
            tentativa.concluidaEm().atZoneSameInstant(CalendarioSimulado.FUSO).toOffsetDateTime(),
            acertos, itens.size(), porTema, List.copyOf(itens));
    }
}
