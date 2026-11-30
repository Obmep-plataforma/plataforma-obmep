package io.github.obmepplataforma.simulado;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface Atividades extends JpaRepository<Atividade, Long> {
    @EntityGraph(attributePaths = "questoes")
    List<Atividade> findByTipoAndParticipacaoDestinatariaIdOrderByCriadoEmDescIdDesc(Atividade.Tipo tipo, Long participacao);

    interface SimuladoRecente {
        Long getId();
        String getTitulo();
        OffsetDateTime getCriadoEm();
        Long getTentativa();
    }

    @Query("""
        select a.id as id, a.titulo as titulo, a.criadoEm as criadoEm, t.id as tentativa
        from Atividade a
        left join Tentativa t on t.atividadeId = a.id and t.participacaoAlunoId = :participacao
            and t.estado = io.github.obmepplataforma.simulado.Tentativa.Estado.EM_ANDAMENTO
        where a.tipo = :tipo and a.estado = :estado and a.participacaoDestinatariaId = :participacao
        order by case when t.id is null then 1 else 0 end, a.criadoEm desc, a.id desc
        """)
    List<SimuladoRecente> recentes(Atividade.Tipo tipo, Atividade.Estado estado, long participacao, Limit limite);

    @EntityGraph(attributePaths = "questoes")
    Optional<Atividade> findByIdAndTipo(Long id, Atividade.Tipo tipo);

    @EntityGraph(attributePaths = "questoes")
    List<Atividade> findByTipoAndEdicaoIdInOrderByCriadoEmDescIdDesc(Atividade.Tipo tipo, List<Long> edicoes);
}
