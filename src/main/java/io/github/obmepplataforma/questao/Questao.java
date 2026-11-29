package io.github.obmepplataforma.questao;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Set;

@Entity
@Table(name = "questao")
class Questao {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private short ano;
    private short fase;
    private short nivel;
    private short numeroOriginal;
    private short versao = 1;
    private boolean ativo = true;
    private char gabarito;
    @Enumerated(EnumType.STRING)
    private Dificuldade dificuldade;
    private long criadoPorId;
    private long atualizadoPorId;
    private Instant criadoEm;
    private Instant atualizadoEm;
    @OneToOne(fetch = FetchType.LAZY, optional = false, cascade = CascadeType.PERSIST)
    @JoinColumn(name = "arquivo_id")
    private Arquivo arquivo;
    @ManyToMany
    @JoinTable(name = "questao_tema", joinColumns = @JoinColumn(name = "questao_id"),
        inverseJoinColumns = @JoinColumn(name = "tema_id"))
    private Set<Tema> temas = new LinkedHashSet<>();

    protected Questao() {}

    Questao(DadosQuestao dados, Arquivo arquivo, Iterable<Tema> temas, long autor, Instant agora) {
        ano = dados.ano().shortValue();
        fase = dados.fase().shortValue();
        nivel = dados.nivel().shortValue();
        numeroOriginal = dados.numero().shortValue();
        dificuldade = dados.dificuldade();
        gabarito = dados.gabarito().charAt(0);
        this.arquivo = arquivo;
        temas.forEach(this.temas::add);
        criadoPorId = autor;
        atualizadoPorId = autor;
        criadoEm = agora;
        atualizadoEm = agora;
    }

    Long id() { return id; }
    short ano() { return ano; }
    short fase() { return fase; }
    short nivel() { return nivel; }
    short numero() { return numeroOriginal; }
    Dificuldade dificuldade() { return dificuldade; }
    char gabarito() { return gabarito; }
    Set<Tema> temas() { return temas; }
    Arquivo arquivo() { return arquivo; }
}
