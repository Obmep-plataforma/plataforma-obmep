package io.github.obmepplataforma.diagnostico;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface Diagnosticos extends JpaRepository<Diagnostico, Long> {
    boolean existsByParticipacaoAlunoIdAndEstado(Long participacao, Diagnostico.Estado estado);

    @EntityGraph(attributePaths = "itens")
    Optional<Diagnostico> findByParticipacaoAlunoIdAndEstado(Long participacao, Diagnostico.Estado estado);

    Optional<Diagnostico> findTopByParticipacaoAlunoIdAndEstadoOrderByConcluidoEmDescIdDesc(
        Long participacao, Diagnostico.Estado estado);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = "itens")
    @Query("select d from Diagnostico d where d.participacaoAlunoId = :participacao and d.estado = 'EM_ANDAMENTO'")
    Optional<Diagnostico> buscarAbertoParaAlterar(long participacao);
}
