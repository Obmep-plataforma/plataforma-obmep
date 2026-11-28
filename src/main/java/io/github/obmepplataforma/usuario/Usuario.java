package io.github.obmepplataforma.usuario;

import jakarta.persistence.*;

@Entity
@Table(name = "usuario")
class Usuario {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String nome;
    private String login;
    @Column(name = "senha_hash")
    private String senhaHash;
    private String perfil;
    private boolean ativo;
    @Column(name = "deve_trocar_senha")
    private boolean deveTrocarSenha;

    protected Usuario() {}

    static Usuario professorInicial(String login, String nome, String hash) {
        Usuario usuario = new Usuario();
        usuario.login = login;
        usuario.nome = nome;
        usuario.senhaHash = hash;
        usuario.perfil = "PROFESSOR";
        usuario.ativo = true;
        usuario.deveTrocarSenha = true;
        return usuario;
    }

    String login() { return login; }
    String senhaHash() { return senhaHash; }
    String perfil() { return perfil; }
    boolean ativo() { return ativo; }
    boolean deveTrocarSenha() { return deveTrocarSenha; }
}
