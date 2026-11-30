package io.github.obmepplataforma.simulado;

import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

interface Tentativas extends JpaRepository<Tentativa, Long> {
    @EntityGraph(attributePaths = "respostas")
    Optional<Tentativa> findByAtividadeIdAndParticipacaoAlunoIdAndEstado(Long atividade, Long participacao,
                                                                        Tentativa.Estado estado);

    Optional<Tentativa> findTopByAtividadeIdAndParticipacaoAlunoIdOrderByNumeroDesc(Long atividade, Long participacao);

    boolean existsByAtividadeIdAndParticipacaoAlunoId(Long atividade, Long participacao);

    boolean existsByAtividadeIdAndParticipacaoAlunoIdAndEstado(Long atividade, Long participacao, Tentativa.Estado estado);

    @EntityGraph(attributePaths = "respostas")
    Optional<Tentativa> findTopByAtividadeIdAndParticipacaoAlunoIdAndEstadoOrderByNumeroDesc(
        Long atividade, Long participacao, Tentativa.Estado estado);

    @EntityGraph(attributePaths = "respostas")
    Optional<Tentativa> findByAtividadeIdAndParticipacaoAlunoIdAndNumeroAndEstado(
        Long atividade, Long participacao, short numero, Tentativa.Estado estado);
}
