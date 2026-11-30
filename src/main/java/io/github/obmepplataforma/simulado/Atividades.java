package io.github.obmepplataforma.simulado;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

interface Atividades extends JpaRepository<Atividade, Long> {
    @EntityGraph(attributePaths = "questoes")
    List<Atividade> findByTipoAndParticipacaoDestinatariaIdOrderByCriadoEmDescIdDesc(Atividade.Tipo tipo, Long participacao);

    List<Atividade> findTop3ByTipoAndEstadoAndParticipacaoDestinatariaIdOrderByCriadoEmDescIdDesc(
        Atividade.Tipo tipo, Atividade.Estado estado, Long participacao);

    @EntityGraph(attributePaths = "questoes")
    Optional<Atividade> findByIdAndTipo(Long id, Atividade.Tipo tipo);

    @EntityGraph(attributePaths = "questoes")
    List<Atividade> findByTipoAndEdicaoIdInOrderByCriadoEmDescIdDesc(Atividade.Tipo tipo, List<Long> edicoes);
}
