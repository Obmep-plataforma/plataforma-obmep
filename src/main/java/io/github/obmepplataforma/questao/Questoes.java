package io.github.obmepplataforma.questao;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface Questoes extends JpaRepository<Questao, Long> {
    @Query("""
        select q from Questao q
        where q.ativo = true
          and (:ano is null or q.ano = :ano)
          and (:nivel is null or q.nivel = :nivel)
          and (:dificuldade is null or q.dificuldade = :dificuldade)
          and (:tema is null or exists (select t.id from q.temas t where t.id = :tema))
        order by q.ano desc, q.nivel asc, q.numeroOriginal asc, q.id asc
        """)
    Page<Questao> consultar(Short ano, Short nivel, Dificuldade dificuldade, Long tema, Pageable pagina);

    @EntityGraph(attributePaths = {"arquivo", "temas"})
    Optional<Questao> findByIdAndAtivoTrue(Long id);
}
