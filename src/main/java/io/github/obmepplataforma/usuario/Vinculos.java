package io.github.obmepplataforma.usuario;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface Vinculos extends JpaRepository<VinculoMonitor, Long> {
    boolean existsByEdicaoId(Long edicaoId);

    @Query("select v from VinculoMonitor v join fetch v.edicao where v.usuario.id in :usuarios order by v.edicao.ano desc")
    List<VinculoMonitor> comEdicao(Collection<Long> usuarios);

    Optional<VinculoMonitor> findByUsuarioIdAndEdicaoId(Long usuarioId, Long edicaoId);
}
