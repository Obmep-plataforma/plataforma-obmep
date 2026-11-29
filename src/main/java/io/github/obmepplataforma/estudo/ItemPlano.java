package io.github.obmepplataforma.estudo;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Entity
@Table(name = "item_plano")
class ItemPlano {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "plano_semanal_id", nullable = false)
    private Long planoSemanalId;
    @Column(name = "tema_id")
    private Long temaId;
    private String descricao;
    @Column(name = "data_planejada", nullable = false)
    private LocalDate dataPlanejada;
    @Column(name = "concluido_em")
    private OffsetDateTime concluidoEm;
    @Column(name = "atualizado_em", nullable = false)
    private OffsetDateTime atualizadoEm;

    protected ItemPlano() {}

    ItemPlano(Long plano, Long tema, String descricao, LocalDate dia, OffsetDateTime agora) {
        planoSemanalId = plano;
        temaId = tema;
        this.descricao = descricao;
        dataPlanejada = dia;
        atualizadoEm = agora;
    }

    Long id() { return id; }
    Long temaId() { return temaId; }
    String descricao() { return descricao; }
    LocalDate dataPlanejada() { return dataPlanejada; }
    OffsetDateTime concluidoEm() { return concluidoEm; }

    void definirTema(Long tema, OffsetDateTime agora) {
        temaId = tema;
        atualizadoEm = agora;
    }

    void definirConcluido(boolean concluido, OffsetDateTime agora) {
        // Reenvio do mesmo formulário preserva o instante original da conclusão.
        if (concluido == (concluidoEm != null)) return;
        concluidoEm = concluido ? agora : null;
        atualizadoEm = agora;
    }
}
