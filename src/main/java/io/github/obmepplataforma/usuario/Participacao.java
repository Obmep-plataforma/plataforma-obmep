package io.github.obmepplataforma.usuario;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/** Matrícula de um aluno em uma edição (tabela participacao_aluno). */
@Entity
@Table(name = "participacao_aluno")
class Participacao {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id")
    private Usuario usuario;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "edicao_id")
    private Edicao edicao;
    private boolean ativo;
    @Column(name = "data_entrada")
    private LocalDate dataEntrada;
    @Column(name = "data_saida")
    private LocalDate dataSaida;
    @Column(name = "atualizado_em", insertable = false)
    private OffsetDateTime atualizadoEm;

    protected Participacao() {}

    static Participacao nova(Usuario aluno, Edicao edicao, LocalDate entrada) {
        Participacao participacao = new Participacao();
        participacao.usuario = aluno;
        participacao.edicao = edicao;
        participacao.dataEntrada = entrada;
        participacao.ativo = true;
        return participacao;
    }

    void reativar() {
        ativo = true;
        dataSaida = null;
    }

    @PreUpdate
    void registrarAlteracao() {
        atualizadoEm = OffsetDateTime.now();
    }

    Long id() { return id; }
    Usuario usuario() { return usuario; }
    Edicao edicao() { return edicao; }
    boolean ativo() { return ativo; }
}
