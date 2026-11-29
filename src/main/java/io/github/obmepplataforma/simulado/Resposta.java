package io.github.obmepplataforma.simulado;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

/** Alternativa marcada em uma questão da tentativa (tabela resposta). */
@Entity
@Table(name = "resposta")
class Resposta {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tentativa_id")
    private Tentativa tentativa;
    private long atividadeQuestaoId;
    private char alternativa;
    private OffsetDateTime respondidaEm;

    protected Resposta() {}

    Resposta(Tentativa tentativa, long atividadeQuestaoId, char alternativa, OffsetDateTime agora) {
        this.tentativa = tentativa;
        this.atividadeQuestaoId = atividadeQuestaoId;
        this.alternativa = alternativa;
        respondidaEm = agora;
    }

    void alterar(char nova, OffsetDateTime agora) {
        if (alternativa == nova) return;
        alternativa = nova;
        respondidaEm = agora;
    }

    Long id() { return id; }
    long atividadeQuestaoId() { return atividadeQuestaoId; }
    char alternativa() { return alternativa; }
    OffsetDateTime respondidaEm() { return respondidaEm; }
}
