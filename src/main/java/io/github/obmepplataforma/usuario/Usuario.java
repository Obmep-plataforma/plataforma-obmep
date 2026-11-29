package io.github.obmepplataforma.usuario;

import jakarta.persistence.*;
import java.time.OffsetDateTime;

@Entity
@Table(name = "usuario")
class Usuario {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String nome;
    private String login;
    @Column(name = "senha_hash", updatable = false)
    private String senhaHash;
    private String telefone;
    private String perfil;
    private boolean ativo;
    @Column(name = "deve_trocar_senha", updatable = false)
    private boolean deveTrocarSenha;
    @Column(name = "inativado_em")
    private OffsetDateTime inativadoEm;
    @Column(name = "cadastrado_por_id")
    private Long cadastradoPorId;
    @Column(name = "atualizado_em", insertable = false)
    private OffsetDateTime atualizadoEm;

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

    /** Conta criada pela equipe: começa ativa e com a senha temporária para trocar no primeiro acesso. */
    static Usuario nova(String perfil, String login, String nome, String telefone, String hash, Long cadastradoPorId) {
        Usuario usuario = new Usuario();
        usuario.perfil = perfil;
        usuario.login = login;
        usuario.nome = nome;
        usuario.telefone = telefone;
        usuario.senhaHash = hash;
        usuario.cadastradoPorId = cadastradoPorId;
        usuario.ativo = true;
        usuario.deveTrocarSenha = true;
        return usuario;
    }

    void editar(String nome, String telefone) {
        this.nome = nome;
        this.telefone = telefone;
    }

    /** Inativar bloqueia o login, mas mantém a conta e o histórico ligados ao mesmo id. */
    void inativar() {
        if (ativo) {
            ativo = false;
            inativadoEm = OffsetDateTime.now();
        }
    }

    void reativar() {
        ativo = true;
        inativadoEm = null;
    }

    @PreUpdate
    void registrarAlteracao() {
        atualizadoEm = OffsetDateTime.now();
    }

    Long id() { return id; }
    String nome() { return nome; }
    String login() { return login; }
    String senhaHash() { return senhaHash; }
    String telefone() { return telefone; }
    String perfil() { return perfil; }
    boolean ativo() { return ativo; }
    boolean deveTrocarSenha() { return deveTrocarSenha; }
}
