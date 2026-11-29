package io.github.obmepplataforma.usuario;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/** Edição em que um monitor atua (tabela vinculo_monitor). */
@Entity
@Table(name = "vinculo_monitor")
class VinculoMonitor {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id")
    private Usuario usuario;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "edicao_id")
    private Edicao edicao;
    private boolean ativo;
    @Column(name = "data_inicio")
    private LocalDate dataInicio;
    @Column(name = "data_fim")
    private LocalDate dataFim;
    @Column(name = "atualizado_em", insertable = false)
    private OffsetDateTime atualizadoEm;

    protected VinculoMonitor() {}

    static VinculoMonitor novo(Usuario monitor, Edicao edicao, LocalDate inicio) {
        VinculoMonitor vinculo = new VinculoMonitor();
        vinculo.usuario = monitor;
        vinculo.edicao = edicao;
        vinculo.dataInicio = inicio;
        vinculo.ativo = true;
        return vinculo;
    }

    void reativar() {
        ativo = true;
        dataFim = null;
    }

    @PreUpdate
    void registrarAlteracao() {
        atualizadoEm = OffsetDateTime.now();
    }

    Usuario usuario() { return usuario; }
    Edicao edicao() { return edicao; }
    boolean ativo() { return ativo; }
}
