package io.github.obmepplataforma.simulado;

import io.github.obmepplataforma.questao.Dificuldade;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class VinculosLista {
    record Edicao(long id, short ano, long autor, boolean publicavel) {}
    record Questao(long id, short ano, short nivel, short numero, Dificuldade dificuldade, String temas) {}

    private final JdbcClient banco;

    VinculosLista(JdbcClient banco) {
        this.banco = banco;
    }

    List<Edicao> edicoes(String login, LocalDate hoje) {
        return banco.sql("""
                SELECT e.id, e.ano, u.id AS autor,
                       e.ativo AND e.data_inicio <= :hoje AND (e.data_fim IS NULL OR e.data_fim >= :hoje) AS publicavel
                FROM usuario u CROSS JOIN edicao e
                WHERE u.login = :login AND u.ativo AND NOT u.deve_trocar_senha
                  AND (u.perfil = 'PROFESSOR' OR (u.perfil = 'MONITOR' AND EXISTS (
                    SELECT 1 FROM vinculo_monitor v
                    WHERE v.usuario_id = u.id AND v.edicao_id = e.id AND v.ativo
                      AND v.data_inicio <= :hoje AND (v.data_fim IS NULL OR v.data_fim >= :hoje)
                  )))
                ORDER BY e.ano DESC
                """)
            .param("login", login).param("hoje", hoje)
            .query((rs, linha) -> new Edicao(rs.getLong("id"), rs.getShort("ano"), rs.getLong("autor"),
                rs.getBoolean("publicavel")))
            .list();
    }

    List<Questao> acervo() {
        return banco.sql("""
                SELECT q.id, q.ano, q.nivel, q.numero_original, q.dificuldade,
                       COALESCE(string_agg(t.nome, ', ' ORDER BY t.nome), '') AS temas
                FROM questao q
                LEFT JOIN questao_tema qt ON qt.questao_id = q.id
                LEFT JOIN tema t ON t.id = qt.tema_id
                WHERE q.ativo AND q.fase = 1
                GROUP BY q.id
                ORDER BY q.ano DESC, q.nivel, q.numero_original, q.id
                """)
            .query((rs, linha) -> new Questao(rs.getLong("id"), rs.getShort("ano"), rs.getShort("nivel"),
                rs.getShort("numero_original"), Dificuldade.valueOf(rs.getString("dificuldade")), rs.getString("temas")))
            .list();
    }

    boolean todasPublicaveis(List<Long> ids) {
        return banco.sql("""
                SELECT count(*) FROM questao
                WHERE id IN (:ids) AND ativo AND fase = 1
                """)
            .param("ids", ids).query(Long.class).single() == ids.size();
    }
}
