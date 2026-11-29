package io.github.obmepplataforma.simulado;

import jakarta.persistence.*;

/** Posição de uma versão de questão dentro de uma atividade (tabela atividade_questao). */
@Entity
@Table(name = "atividade_questao")
class AtividadeQuestao {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "atividade_id")
    private Atividade atividade;
    private Long questaoId;
    private short ordem;

    protected AtividadeQuestao() {}

    AtividadeQuestao(Atividade atividade, Long questaoId, short ordem) {
        this.atividade = atividade;
        this.questaoId = questaoId;
        this.ordem = ordem;
    }

    Long id() { return id; }
    Long atividadeId() { return atividade.id(); }
    Long questaoId() { return questaoId; }
    short ordem() { return ordem; }
}
