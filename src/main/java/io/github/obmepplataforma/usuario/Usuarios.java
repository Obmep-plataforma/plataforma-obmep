package io.github.obmepplataforma.usuario;

import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface Usuarios extends JpaRepository<Usuario, Long> {
    Optional<Usuario> findByLogin(String login);
    boolean existsByPerfil(String perfil);
    List<Usuario> findAllByPerfilOrderByNomeAsc(String perfil);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Usuario u where u.id = :id and u.perfil = :perfil")
    Optional<Usuario> buscarParaMatricular(Long id, String perfil);

    @Query("select u.id from Usuario u where u.login = :login")
    Optional<Long> buscarIdPorLogin(String login);

    @Modifying
    @Query(value = "lock table usuario in share row exclusive mode", nativeQuery = true)
    void bloquearCadastroInicial();

    @Modifying
    @Query(value = "update usuario set ultimo_acesso_em = current_timestamp where login = :login", nativeQuery = true)
    void registrarLogin(String login);

    @Modifying
    @Query(value = """
        update usuario set senha_hash = :novaHash, deve_trocar_senha = false, atualizado_em = current_timestamp
        where login = :login and ativo and deve_trocar_senha and senha_hash = :hashAnterior
        """, nativeQuery = true)
    int trocarSenhaTemporaria(String login, String hashAnterior, String novaHash);
}
