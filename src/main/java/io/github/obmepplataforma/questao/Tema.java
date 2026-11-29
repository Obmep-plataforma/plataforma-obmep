package io.github.obmepplataforma.questao;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "tema")
public class Tema {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 100)
    private String nome;
    @Column(columnDefinition = "text")
    private String descricao;
    private boolean ativo = true;
    private Long questaoAmostraId;
    private long criadoPorId;
    private long atualizadoPorId;
    private Instant criadoEm;
    private Instant atualizadoEm;

    protected Tema() {}

    Tema(String nome, String descricao, long autor) {
        alterar(nome, descricao, autor);
        criadoPorId = autor;
        criadoEm = atualizadoEm;
    }

    void alterar(String nome, String descricao, long autor) {
        String limpo = nome == null ? "" : nome.strip();
        if (limpo.isBlank() || limpo.codePointCount(0, limpo.length()) > 100) {
            throw new IllegalArgumentException("Informe um nome de até 100 caracteres.");
        }
        this.nome = limpo;
        this.descricao = descricao == null || descricao.isBlank() ? null : descricao.strip();
        registrarAlteracao(autor);
    }

    void definirAtivo(boolean ativo, long autor) {
        if (this.ativo != ativo) {
            this.ativo = ativo;
            registrarAlteracao(autor);
        }
    }

    void definirQuestaoAmostra(Long questaoAmostraId, long autor) {
        if (!java.util.Objects.equals(this.questaoAmostraId, questaoAmostraId)) {
            this.questaoAmostraId = questaoAmostraId;
            registrarAlteracao(autor);
        }
    }

    private void registrarAlteracao(long autor) {
        atualizadoPorId = autor;
        atualizadoEm = Instant.now();
    }

    public Long getId() { return id; }
    public String getNome() { return nome; }
    public String getDescricao() { return descricao; }
    public boolean isAtivo() { return ativo; }
    public Long getQuestaoAmostraId() { return questaoAmostraId; }
}
