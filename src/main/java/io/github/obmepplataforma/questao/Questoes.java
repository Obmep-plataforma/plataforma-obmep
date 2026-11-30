package io.github.obmepplataforma.questao;

import java.util.Optional;
import java.util.Collection;
import java.util.List;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface Questoes extends JpaRepository<Questao, Long> {
    interface AmostraPorTema {
        Long getTemaId();
        Long getId();
        short getAno();
        short getFase();
        short getNivel();
        short getNumero();
        short getVersao();
        Dificuldade getDificuldade();
    }

    @Query("""
        select q from Questao q
        where q.ativo = :ativo
          and (:ativo = true or not exists (select sucessora.id from Questao sucessora where sucessora.questaoAnteriorId = q.id))
          and (:ano is null or q.ano = :ano)
          and (:nivel is null or q.nivel = :nivel)
          and (:dificuldade is null or q.dificuldade = :dificuldade)
          and (:tema is null or exists (select t.id from q.temas t where t.id = :tema))
        order by q.ano desc, q.nivel asc, q.numeroOriginal asc, q.id asc
        """)
    Page<Questao> consultar(Short ano, Short nivel, Dificuldade dificuldade, Long tema, boolean ativo, Pageable pagina);

    @Override
    @EntityGraph(attributePaths = {"arquivo", "temas"})
    Optional<Questao> findById(Long id);

    @Query("select q.id from Questao q where q.questaoAnteriorId = :id")
    Optional<Long> buscarIdDaRevisao(long id);

    @Query("""
        select q from Questao q join q.temas t
        where t.id = :tema and q.ativo = true
        order by q.ano desc, q.fase asc, q.numeroOriginal asc, q.id asc
        """)
    List<Questao> buscarAmostrasAtivas(long tema);

    @Query("""
        select t.id as temaId, q.id as id, q.ano as ano, q.fase as fase, q.nivel as nivel,
               q.numeroOriginal as numero, q.versao as versao, q.dificuldade as dificuldade
        from Questao q join q.temas t
        where t.ativo = true and q.ativo = true
        order by q.ano desc, q.fase asc, q.nivel asc, q.numeroOriginal asc, q.id asc
        """)
    List<AmostraPorTema> buscarAmostrasDosTemasAtivos();

    @Query("""
        select q from Questao q join q.temas t
        where q.id = :questao and t.id = :tema and q.ativo = true
        """)
    Optional<Questao> buscarAmostraAtiva(long tema, long questao);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from Questao q where q.id = :id")
    Optional<Questao> buscarParaAlterar(long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select q from Questao q where q.id in :ids order by q.id")
    List<Questao> buscarParaRegistrarUso(Collection<Long> ids);
}
