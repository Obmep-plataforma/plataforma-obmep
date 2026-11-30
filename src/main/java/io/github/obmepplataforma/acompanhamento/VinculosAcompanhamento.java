package io.github.obmepplataforma.acompanhamento;

import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Projeções de leitura dos módulos de usuários, estudo e simulado, sem expor suas entidades internas. */
@Repository
class VinculosAcompanhamento {
    private final JdbcClient banco;

    VinculosAcompanhamento(JdbcClient banco) { this.banco = banco; }

    /**
     * Uma linha por matrícula ativa na edição, numa única consulta (RNF09). Os itens vêm só do plano
     * da semana informada. As atividades vêm só das tentativas concluídas da própria matrícula, por
     * isso os planos e as tentativas de outra edição ficam de fora.
     */
    List<ProgressoTurma.Aluno> alunos(long edicao, LocalDate inicioSemana) {
        return banco.sql("""
                SELECT p.id AS participacao, u.nome, u.login, u.ativo,
                       plano.itens, plano.concluidos, feitas.atividades
                FROM participacao_aluno p
                JOIN usuario u ON u.id = p.usuario_id
                CROSS JOIN LATERAL (
                    SELECT count(i.id) AS itens, count(i.concluido_em) AS concluidos
                    FROM plano_semanal ps
                    JOIN item_plano i ON i.plano_semanal_id = ps.id
                    WHERE ps.participacao_aluno_id = p.id AND ps.inicio_semana = :semana
                ) plano
                CROSS JOIN LATERAL (
                    SELECT count(DISTINCT t.atividade_id) AS atividades
                    FROM tentativa t
                    WHERE t.participacao_aluno_id = p.id AND t.estado = 'CONCLUIDA'
                ) feitas
                WHERE p.edicao_id = :edicao AND p.ativo
                """)
            .param("edicao", edicao).param("semana", inicioSemana)
            .query((rs, linha) -> new ProgressoTurma.Aluno(rs.getLong("participacao"), rs.getString("nome"),
                rs.getString("login"), rs.getBoolean("ativo"), rs.getInt("itens"), rs.getInt("concluidos"),
                rs.getInt("atividades")))
            .list();
    }
}
