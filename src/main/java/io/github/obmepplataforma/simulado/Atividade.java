package io.github.obmepplataforma.simulado;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/** Lista fixa da edição ou simulado pessoal de um aluno (tabela atividade). */
@Entity
@Table(name = "atividade")
class Atividade {
    enum Tipo { LISTA, SIMULADO }
    enum Estado { RASCUNHO, PUBLICADA, ENCERRADA, INATIVA }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Enumerated(EnumType.STRING)
    private Tipo tipo;
    private Long edicaoId;
    private Long criadoPorId;
    private Long atualizadoPorId;
    private Long participacaoDestinatariaId;
    private String titulo;
    @Column(columnDefinition = "text")
    private String descricao;
    @Enumerated(EnumType.STRING)
    private Estado estado;
    // obrigatoria e prazo_em pertencem à lista fixa (T18) e ficam nulos no simulado.
    private OffsetDateTime criadoEm;
    private OffsetDateTime atualizadoEm;
    @OneToMany(mappedBy = "atividade", cascade = CascadeType.PERSIST)
    @OrderBy("ordem")
    private List<AtividadeQuestao> questoes = new ArrayList<>();

    protected Atividade() {}

    /** Simulado gerado pelo próprio aluno: já nasce disponível, com as questões na ordem recebida. */
    static Atividade simuladoPessoal(long edicao, long participacao, long aluno, String titulo, String descricao,
                                     List<Long> questoes, OffsetDateTime agora) {
        if (questoes.isEmpty()) {
            throw new IllegalArgumentException("O simulado precisa de pelo menos uma questão.");
        }
        if (new HashSet<>(questoes).size() != questoes.size()) {
            throw new IllegalArgumentException("Uma questão não pode se repetir no simulado.");
        }
        Atividade simulado = new Atividade();
        simulado.tipo = Tipo.SIMULADO;
        simulado.estado = Estado.PUBLICADA;
        simulado.edicaoId = edicao;
        simulado.participacaoDestinatariaId = participacao;
        simulado.criadoPorId = aluno;
        simulado.atualizadoPorId = aluno;
        simulado.titulo = titulo;
        simulado.descricao = descricao;
        simulado.criadoEm = agora;
        simulado.atualizadoEm = agora;
        for (int posicao = 1; posicao <= questoes.size(); posicao++) {
            simulado.questoes.add(new AtividadeQuestao(simulado, questoes.get(posicao - 1), (short) posicao));
        }
        return simulado;
    }

    static Atividade listaPublicada(long edicao, long autor, String titulo, String descricao,
                                   List<Long> questoes, OffsetDateTime agora) {
        Atividade lista = new Atividade();
        lista.tipo = Tipo.LISTA;
        lista.estado = Estado.PUBLICADA;
        lista.edicaoId = edicao;
        lista.criadoPorId = autor;
        lista.atualizadoPorId = autor;
        lista.titulo = titulo;
        lista.descricao = descricao;
        lista.criadoEm = agora;
        lista.atualizadoEm = agora;
        for (int posicao = 1; posicao <= questoes.size(); posicao++) {
            lista.questoes.add(new AtividadeQuestao(lista, questoes.get(posicao - 1), (short) posicao));
        }
        return lista;
    }

    Long id() { return id; }
    Tipo tipo() { return tipo; }
    Estado estado() { return estado; }
    Long edicaoId() { return edicaoId; }
    Long participacaoDestinatariaId() { return participacaoDestinatariaId; }
    Long criadoPorId() { return criadoPorId; }
    String titulo() { return titulo; }
    String descricao() { return descricao; }
    OffsetDateTime criadoEm() { return criadoEm; }
    List<AtividadeQuestao> questoes() { return List.copyOf(questoes); }
}
