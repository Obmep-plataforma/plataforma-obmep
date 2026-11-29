package io.github.obmepplataforma.questao;

public enum Dificuldade {
    FACIL("Fácil"), MEDIA("Moderada"), DIFICIL("Difícil");

    private final String rotulo;

    Dificuldade(String rotulo) { this.rotulo = rotulo; }

    public String getRotulo() { return rotulo; }
}
