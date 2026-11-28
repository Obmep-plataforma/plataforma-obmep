package io.github.obmepplataforma.estudo;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface PlanosSemanais extends JpaRepository<PlanoSemanal, Long> {
    Optional<PlanoSemanal> findByParticipacaoAlunoIdAndInicioSemana(Long participacao, LocalDate inicio);
}
