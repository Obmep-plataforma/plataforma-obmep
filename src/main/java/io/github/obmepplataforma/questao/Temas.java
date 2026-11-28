package io.github.obmepplataforma.questao;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface Temas extends JpaRepository<Tema, Long> {
    List<Tema> findAllByOrderByNomeAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Tema t where t.id = :id")
    Optional<Tema> buscarParaAlterar(long id);
}
