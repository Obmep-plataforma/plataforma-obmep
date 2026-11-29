package io.github.obmepplataforma.usuario;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface Participacoes extends JpaRepository<Participacao, Long> {
    boolean existsByEdicaoId(Long edicaoId);
    Optional<Participacao> findByUsuarioIdAndEdicaoId(Long usuarioId, Long edicaoId);

    @Query("select p from Participacao p join fetch p.edicao where p.usuario.id in :usuarios order by p.edicao.ano desc")
    List<Participacao> comEdicao(Collection<Long> usuarios);

    /** Participações ativas em edições vigentes, da mais recente para a mais antiga. */
    @Query("""
        select p from Participacao p join p.edicao e
        where p.usuario.login = :login and p.ativo = true and e.ativo = true
          and e.dataInicio <= :hoje and (e.dataFim is null or e.dataFim >= :hoje)
        order by e.ano desc
        """)
    List<Participacao> buscarVigentes(String login, LocalDate hoje, Limit limite);
}
