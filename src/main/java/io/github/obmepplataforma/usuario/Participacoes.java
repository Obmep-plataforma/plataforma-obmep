package io.github.obmepplataforma.usuario;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface Participacoes extends JpaRepository<Participacao, Long> {
    Optional<Participacao> findByUsuarioIdAndEdicaoId(Long usuarioId, Long edicaoId);

    @Query("select p from Participacao p join fetch p.edicao where p.usuario.id in :usuarios order by p.edicao.ano desc")
    List<Participacao> comEdicao(Collection<Long> usuarios);

    /** Participação ativa do aluno na edição ativa mais recente. */
    Optional<Participacao> findFirstByUsuarioLoginAndAtivoTrueAndEdicaoAtivoTrueOrderByEdicaoAnoDesc(String login);
}
