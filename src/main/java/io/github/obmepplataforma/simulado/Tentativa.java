package io.github.obmepplataforma.simulado;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Execução de uma atividade por um aluno, com as alternativas marcadas (tabela tentativa). */
@Entity
@Table(name = "tentativa")
class Tentativa {
    enum Estado { EM_ANDAMENTO, CONCLUIDA, CANCELADA }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long atividadeId;
    private Long participacaoAlunoId;
    private short numero;
    @Enumerated(EnumType.STRING)
    private Estado estado;
    private OffsetDateTime iniciadaEm;
    private OffsetDateTime concluidaEm;
    // cancelada_em e motivo_cancelamento chegam com o cancelamento.
    private int tempoAcumuladoSegundos;
    private OffsetDateTime atualizadoEm;
    @OneToMany(mappedBy = "tentativa", cascade = CascadeType.PERSIST)
    private List<Resposta> respostas = new ArrayList<>();

    protected Tentativa() {}

    static Tentativa iniciar(long atividade, long participacao, int numero, OffsetDateTime agora) {
        if (numero < 1 || numero > Short.MAX_VALUE) {
            throw new IllegalArgumentException("Número de tentativa inválido.");
        }
        Tentativa tentativa = new Tentativa();
        tentativa.atividadeId = atividade;
        tentativa.participacaoAlunoId = participacao;
        tentativa.numero = (short) numero;
        tentativa.estado = Estado.EM_ANDAMENTO;
        tentativa.iniciadaEm = agora;
        tentativa.atualizadoEm = agora;
        return tentativa;
    }

    /**
     * Marca ou troca a alternativa de uma questão desta atividade enquanto a tentativa está em andamento.
     * A questão precisa pertencer à mesma atividade da tentativa, como pede o dicionário de dados.
     */
    void marcar(AtividadeQuestao questao, char alternativa, OffsetDateTime agora) {
        if (estado != Estado.EM_ANDAMENTO) {
            throw new IllegalStateException("A tentativa não está em andamento.");
        }
        if (!atividadeId.equals(questao.atividadeId())) {
            throw new IllegalArgumentException("A questão não pertence a esta atividade.");
        }
        if (alternativa < 'A' || alternativa > 'E') {
            throw new IllegalArgumentException("Escolha uma alternativa de A a E.");
        }
        long atividadeQuestao = questao.id();
        resposta(atividadeQuestao).ifPresentOrElse(
            resposta -> resposta.alterar(alternativa, agora),
            () -> respostas.add(new Resposta(this, atividadeQuestao, alternativa, agora)));
        atualizadoEm = agora;
    }

    /**
     * Conclui a tentativa em andamento quando todas as questões têm resposta. Concluir de novo não altera
     * a data nem as respostas. Depois da conclusão, marcar é recusado.
     */
    void concluir(int totalQuestoes, OffsetDateTime agora) {
        if (estado == Estado.CONCLUIDA) return;
        if (estado != Estado.EM_ANDAMENTO) {
            throw new IllegalStateException("A tentativa não está em andamento.");
        }
        if (respostas.size() < totalQuestoes) {
            throw new IllegalStateException("Responda todas as questões antes de finalizar.");
        }
        estado = Estado.CONCLUIDA;
        concluidaEm = agora;
        atualizadoEm = agora;
    }

    Optional<Resposta> resposta(long atividadeQuestao) {
        return respostas.stream().filter(resposta -> resposta.atividadeQuestaoId() == atividadeQuestao).findFirst();
    }

    Long id() { return id; }
    Long atividadeId() { return atividadeId; }
    Long participacaoAlunoId() { return participacaoAlunoId; }
    short numero() { return numero; }
    Estado estado() { return estado; }
    OffsetDateTime iniciadaEm() { return iniciadaEm; }
    OffsetDateTime concluidaEm() { return concluidaEm; }
    int tempoAcumuladoSegundos() { return tempoAcumuladoSegundos; }
    OffsetDateTime atualizadoEm() { return atualizadoEm; }
    List<Resposta> respostas() { return List.copyOf(respostas); }
}
