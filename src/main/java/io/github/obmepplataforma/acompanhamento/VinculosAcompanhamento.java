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
     * Edições que a conta pode acompanhar, da mais recente para a mais antiga. O professor vê todas. O
     * monitor vê as edições em que tem vínculo ativo, com o mesmo critério do T04 e das listas do T18,
     * inclusive as edições encerradas. Aluno e conta inativa ou com senha temporária não veem nenhuma.
     * A situação segue as regras da tela de edições do T03.
     */
    List<ProgressoTurma.EdicaoVisivel> edicoesVisiveis(String login, LocalDate hoje) {
        return banco.sql("""
                SELECT e.id, e.ano, e.data_fim,
                       CASE WHEN NOT e.ativo THEN 'Inativa'
                            WHEN e.data_inicio > :hoje THEN 'Programada'
                            WHEN e.data_fim < :hoje THEN 'Encerrada'
                            ELSE 'Ativa' END AS situacao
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
            .query((rs, linha) -> new ProgressoTurma.EdicaoVisivel(rs.getLong("id"), rs.getShort("ano"),
                rs.getObject("data_fim", LocalDate.class), rs.getString("situacao")))
            .list();
    }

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
