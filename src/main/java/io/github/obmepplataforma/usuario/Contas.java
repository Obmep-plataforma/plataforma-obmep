package io.github.obmepplataforma.usuario;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Contas implements UserDetailsService {
    static final String PRIMEIRO_ACESSO = "TROCAR_SENHA";
    private final Usuarios usuarios;
    private final PasswordEncoder encoder;

    Contas(Usuarios usuarios, PasswordEncoder encoder) {
        this.usuarios = usuarios;
        this.encoder = encoder;
    }

    @Override
    public UserDetails loadUserByUsername(String login) {
        Usuario usuario = usuarios.findByLogin(login).orElseThrow(() -> new UsernameNotFoundException("Conta inválida"));
        return User.withUsername(usuario.login())
            .password(usuario.senhaHash() == null ? "" : usuario.senhaHash())
            .disabled(!usuario.ativo())
            .authorities(usuario.deveTrocarSenha() ? PRIMEIRO_ACESSO : "ROLE_" + usuario.perfil())
            .build();
    }

    @Transactional
    public String criarProfessor(String login, String nome) {
        if (login.isBlank() || login.length() > 80 || nome.isBlank() || nome.length() > 150) {
            throw new IllegalArgumentException("Informe um login de até 80 caracteres e um nome de até 150.");
        }
        usuarios.bloquearCadastroInicial();
        if (usuarios.existsByPerfil("PROFESSOR") || usuarios.findByLogin(login).isPresent()) {
            throw new IllegalStateException("Já existe um professor ou o login informado está em uso.");
        }
        byte[] bytes = new byte[18];
        new SecureRandom().nextBytes(bytes);
        String temporaria = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        usuarios.save(Usuario.professorInicial(login, nome, encoder.encode(temporaria)));
        return temporaria;
    }

    @Transactional
    public void registrarLogin(String login) {
        usuarios.registrarLogin(login);
    }

    public long idPorLogin(String login) {
        return usuarios.buscarIdPorLogin(login).orElseThrow();
    }

    @Transactional
    public void trocarSenha(String login, String atual, String nova, String confirmacao) {
        Usuario usuario = usuarios.findByLogin(login).orElseThrow();
        if (!usuario.ativo() || !usuario.deveTrocarSenha() || atual.getBytes(StandardCharsets.UTF_8).length > 72
                || !encoder.matches(atual, usuario.senhaHash())) {
            throw new IllegalArgumentException("A senha temporária é inválida.");
        }
        if (!nova.equals(confirmacao)) {
            throw new IllegalArgumentException("As duas entradas da nova senha precisam ser iguais.");
        }
        if (nova.isBlank() || nova.codePointCount(0, nova.length()) < 8 || nova.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Use pelo menos 8 caracteres e até 72 bytes na nova senha.");
        }
        if (atual.equals(nova)) {
            throw new IllegalArgumentException("Escolha uma senha diferente da temporária.");
        }
        if (usuarios.trocarSenhaTemporaria(login, usuario.senhaHash(), encoder.encode(nova)) != 1) {
            throw new IllegalArgumentException("A conta mudou. Entre novamente.");
        }
    }
}
