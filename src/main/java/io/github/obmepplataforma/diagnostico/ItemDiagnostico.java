package io.github.obmepplataforma.diagnostico;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "item_diagnostico")
class ItemDiagnostico {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "diagnostico_id")
    private Diagnostico diagnostico;
    private long temaId;
    private long questaoAmostraId;
    @Enumerated(EnumType.STRING)
    private RespostaDiagnostico resposta;
    private OffsetDateTime respondidoEm;

    protected ItemDiagnostico() {}

    ItemDiagnostico(Diagnostico diagnostico, long tema, long questao) {
        this.diagnostico = diagnostico;
        temaId = tema;
        questaoAmostraId = questao;
    }

    void responder(RespostaDiagnostico resposta, OffsetDateTime agora) {
        if (resposta == null) throw new IllegalArgumentException("Escolha uma resposta para este tema.");
        this.resposta = resposta;
        respondidoEm = agora;
    }

    Long id() { return id; }
    long temaId() { return temaId; }
    boolean respondido() { return resposta != null; }
}
