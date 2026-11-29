package io.github.obmepplataforma.usuario;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/** Edição anual do treinamento. Alunos e monitores se ligam a uma edição. */
@Entity
@Table(name = "edicao")
class Edicao {
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Short ano;
    @Column(name = "data_inicio")
    private LocalDate dataInicio;
    @Column(name = "data_fim")
    private LocalDate dataFim;
    private boolean ativo;
    @Column(name = "atualizado_em", insertable = false)
    private OffsetDateTime atualizadoEm;

    protected Edicao() {}

    static Edicao nova(short ano, LocalDate dataInicio, LocalDate dataFim) {
        Edicao edicao = new Edicao();
        edicao.editar(ano, dataInicio, dataFim);
        edicao.ativo = true;
        return edicao;
    }

    void editar(short ano, LocalDate dataInicio, LocalDate dataFim) {
        this.ano = ano;
        this.dataInicio = dataInicio;
        this.dataFim = dataFim;
    }

    void inativar() { ativo = false; }

    void reativar() { ativo = true; }

    @PreUpdate
    void registrarAlteracao() {
        atualizadoEm = OffsetDateTime.now();
    }

    public Long id() { return id; }
    public Short ano() { return ano; }
    public LocalDate dataInicio() { return dataInicio; }
    public LocalDate dataFim() { return dataFim; }
    public boolean ativo() { return ativo; }

    static LocalDate hoje() {
        return LocalDate.now(FUSO);
    }

    boolean vigenteEm(LocalDate data) {
        return ativo && !dataInicio.isAfter(data) && (dataFim == null || !dataFim.isBefore(data));
    }

    public String situacao() {
        if (!ativo) {
            return "Inativa";
        }
        LocalDate data = hoje();
        if (vigenteEm(data)) {
            return "Ativa";
        }
        return dataInicio.isAfter(data) ? "Programada" : "Encerrada";
    }
}
