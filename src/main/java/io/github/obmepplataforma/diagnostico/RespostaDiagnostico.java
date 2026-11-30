package io.github.obmepplataforma.diagnostico;

public enum RespostaDiagnostico {
    DOMINADO("Domino este tema", "Consigo reconhecer e aplicar as ideias deste tema.",
        "Tema dominado", "Moderada"),
    EM_ESTUDO("Preciso revisar", "Já estudei este tema, mas preciso retomar seus conceitos.",
        "Tema para revisão", "Fácil ou moderada"),
    NAO_ESTUDADO("Ainda não estudei", "Este tema ainda é novo para mim.",
        "Tema ainda não estudado", "Fácil");

    private final String rotulo;
    private final String descricao;
    private final String devolutiva;
    private final String nivelSugerido;

    RespostaDiagnostico(String rotulo, String descricao, String devolutiva, String nivelSugerido) {
        this.rotulo = rotulo;
        this.descricao = descricao;
        this.devolutiva = devolutiva;
        this.nivelSugerido = nivelSugerido;
    }

    public String getRotulo() { return rotulo; }
    public String getDescricao() { return descricao; }
    public String getDevolutiva() { return devolutiva; }
    public String getNivelSugerido() { return nivelSugerido; }
}
