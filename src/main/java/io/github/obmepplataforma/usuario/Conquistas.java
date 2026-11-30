package io.github.obmepplataforma.usuario;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
class Conquistas {
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    record Conquista(String nome, String descricao, LocalDate data) {}

    private final JdbcClient banco;

    Conquistas(JdbcClient banco) {
        this.banco = banco;
    }

    List<Conquista> consultar(long aluno) {
        return banco.sql("""
            WITH primeiros_simulados AS (
                SELECT MIN(t.concluida_em) AS conclusao
                FROM participacao_aluno p
                JOIN atividade a ON a.participacao_destinataria_id = p.id
                JOIN tentativa t ON t.atividade_id = a.id AND t.participacao_aluno_id = p.id
                WHERE p.usuario_id = :aluno AND a.tipo = 'SIMULADO' AND t.estado = 'CONCLUIDA'
                GROUP BY a.id
                ORDER BY conclusao
                LIMIT 3
            )
            SELECT (
                    SELECT MIN(d.concluido_em)
                    FROM diagnostico d
                    JOIN participacao_aluno p ON p.id = d.participacao_aluno_id
                    WHERE p.usuario_id = :aluno AND d.estado = 'CONCLUIDO'
                ) AS diagnostico,
                (SELECT MIN(conclusao) FROM primeiros_simulados) AS primeiro_simulado,
                (SELECT MAX(conclusao) FROM primeiros_simulados HAVING COUNT(*) = 3) AS terceiro_simulado
            """)
            .param("aluno", aluno)
            .query((rs, linha) -> {
                var obtidas = new ArrayList<Conquista>();
                adicionar(obtidas, "Primeiro diagnóstico", "Você concluiu seu primeiro diagnóstico.",
                    rs.getObject("diagnostico", OffsetDateTime.class));
                adicionar(obtidas, "Primeiro simulado", "Você concluiu seu primeiro simulado.",
                    rs.getObject("primeiro_simulado", OffsetDateTime.class));
                adicionar(obtidas, "Três simulados", "Você concluiu três simulados diferentes.",
                    rs.getObject("terceiro_simulado", OffsetDateTime.class));
                return List.copyOf(obtidas);
            })
            .single();
    }

    private void adicionar(List<Conquista> obtidas, String nome, String descricao, OffsetDateTime conclusao) {
        if (conclusao != null) {
            obtidas.add(new Conquista(nome, descricao, conclusao.atZoneSameInstant(FUSO).toLocalDate()));
        }
    }
}
