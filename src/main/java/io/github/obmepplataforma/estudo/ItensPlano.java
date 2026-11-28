package io.github.obmepplataforma.estudo;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface ItensPlano extends JpaRepository<ItemPlano, Long> {
    List<ItemPlano> findByPlanoSemanalIdOrderByDataPlanejadaAscIdAsc(Long plano);
    Optional<ItemPlano> findByIdAndPlanoSemanalId(Long id, Long plano);
}
