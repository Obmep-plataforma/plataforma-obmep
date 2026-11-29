package io.github.obmepplataforma.usuario;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface Edicoes extends JpaRepository<Edicao, Long> {
    List<Edicao> findAllByOrderByAnoDesc();
    List<Edicao> findAllByAtivoTrueOrderByAnoDesc();
    boolean existsByAno(Short ano);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select e from Edicao e where e.id = :id")
    Optional<Edicao> buscarParaVincular(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Edicao e where e.id = :id")
    Optional<Edicao> buscarParaAlterar(Long id);
}
