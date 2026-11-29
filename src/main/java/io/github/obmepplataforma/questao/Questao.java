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
    private Long questaoAnteriorId;
    private boolean ativo = true;
    private Instant primeiroUsoEm;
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
        aplicarDados(dados, temas);
        this.arquivo = arquivo;
        criadoPorId = autor;
        criadoEm = agora;
        registrarAlteracao(autor, agora);
    }

    private void aplicarDados(DadosQuestao dados, Iterable<Tema> selecionados) {
        ano = dados.ano().shortValue();
        fase = dados.fase().shortValue();
        nivel = dados.nivel().shortValue();
        numeroOriginal = dados.numero().shortValue();
        dificuldade = dados.dificuldade();
        gabarito = dados.gabarito().charAt(0);
        temas.clear();
        selecionados.forEach(temas::add);
    }

    void editar(DadosQuestao dados, Iterable<Tema> temas, long autor, Instant agora) {
        aplicarDados(dados, temas);
        registrarAlteracao(autor, agora);
    }

    Questao revisar(DadosQuestao dados, Arquivo novoArquivo, Iterable<Tema> temas, long autor, Instant agora) {
        if (versao == Short.MAX_VALUE) {
            throw new IllegalArgumentException("Esta questão atingiu o limite de versões.");
        }
        var revisao = new Questao(dados, novoArquivo, temas, autor, agora);
        revisao.versao = (short) (versao + 1);
        revisao.questaoAnteriorId = id;
        retirar(autor, agora);
        return revisao;
    }

    void retirar(long autor, Instant agora) {
        ativo = false;
        registrarAlteracao(autor, agora);
    }

    void registrarUso(Instant agora) {
        if (primeiroUsoEm == null) primeiroUsoEm = agora;
    }

    DadosQuestao dadosFormulario() {
        return new DadosQuestao((int) ano, (int) fase, (int) nivel, (int) numeroOriginal, dificuldade,
            Character.toString(gabarito), temas.stream().map(Tema::getId).sorted().toList());
    }

    private void registrarAlteracao(long autor, Instant agora) {
        atualizadoPorId = autor;
        atualizadoEm = agora;
    }

    Long id() { return id; }
    short ano() { return ano; }
    short fase() { return fase; }
    short nivel() { return nivel; }
    short numero() { return numeroOriginal; }
    short versao() { return versao; }
    Long questaoAnteriorId() { return questaoAnteriorId; }
    boolean ativa() { return ativo; }
    boolean usada() { return primeiroUsoEm != null; }
    Instant atualizadoEm() { return atualizadoEm; }
    Dificuldade dificuldade() { return dificuldade; }
    char gabarito() { return gabarito; }
    Set<Tema> temas() { return temas; }
    Arquivo arquivo() { return arquivo; }
}
