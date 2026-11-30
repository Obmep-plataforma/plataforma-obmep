package io.github.obmepplataforma.estudo;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Entity
@Table(name = "plano_semanal")
class PlanoSemanal {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "participacao_aluno_id", nullable = false)
    private Long participacaoAlunoId;
    @Column(name = "inicio_semana", nullable = false)
    private LocalDate inicioSemana;
    @Column(name = "meta_itens")
    private Integer metaItens;
    @Column(name = "atualizado_em", nullable = false)
    private OffsetDateTime atualizadoEm;

    protected PlanoSemanal() {}

    PlanoSemanal(Long participacao, Semana semana, OffsetDateTime agora) {
        participacaoAlunoId = participacao;
        inicioSemana = semana.inicio();
        atualizadoEm = agora;
    }

    Long id() { return id; }
    Integer metaItens() { return metaItens; }

    void definirMeta(int quantidade, OffsetDateTime agora) {
        metaItens = quantidade;
        registrarAlteracao(agora);
    }

    void registrarAlteracao(OffsetDateTime agora) { atualizadoEm = agora; }
}
