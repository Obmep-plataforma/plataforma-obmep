package io.github.obmepplataforma.usuario;

public record CredencialTemporaria(String nome, String login, String senhaTemporaria) {
    @Override
    public String toString() {
        return "CredencialTemporaria[login=" + login + "]";
    }
}
