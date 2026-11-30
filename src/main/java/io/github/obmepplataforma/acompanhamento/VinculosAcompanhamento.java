package io.github.obmepplataforma.acompanhamento;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Projeções de leitura dos módulos de usuários, estudo e simulado, sem expor suas entidades internas. */
@Repository
class VinculosAcompanhamento {
    /** A tentativa de maior número entre as concluídas de cada atividade da matrícula (Q09). */
    private static final String TENTATIVAS_E_RESPOSTAS = """
            ultimas_tentativas AS (
                SELECT DISTINCT ON (t.participacao_aluno_id, t.atividade_id)
                       t.id, t.participacao_aluno_id, t.atividade_id
                FROM matriculas p
                JOIN tentativa t ON t.participacao_aluno_id = p.id
                JOIN atividade a ON a.id = t.atividade_id AND a.edicao_id = p.edicao_id
                WHERE t.estado = 'CONCLUIDA'
                  AND (a.tipo = 'LISTA' OR a.participacao_destinataria_id = p.id)
                ORDER BY t.participacao_aluno_id, t.atividade_id, t.numero DESC
            ), respostas_corrigidas AS (
                SELECT t.participacao_aluno_id, q.id AS questao_id, r.alternativa = q.gabarito AS correta
                FROM ultimas_tentativas t
                JOIN resposta r ON r.tentativa_id = t.id
                JOIN atividade_questao aq ON aq.id = r.atividade_questao_id AND aq.atividade_id = t.atividade_id
                JOIN questao q ON q.id = aq.questao_id
            ),
            """;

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
     * da semana informada. Atividades e acertos vêm das tentativas da matrícula na edição inteira.
     */
    List<ProgressoTurma.Aluno> alunos(long edicao, LocalDate inicioSemana) {
        return banco.sql("""
                WITH matriculas AS (
                    SELECT id, usuario_id, edicao_id FROM participacao_aluno WHERE edicao_id = :edicao AND ativo
                ),
                """ + TENTATIVAS_E_RESPOSTAS + """
                atividades_realizadas AS (
                    SELECT participacao_aluno_id, count(*) AS atividades
                    FROM ultimas_tentativas GROUP BY participacao_aluno_id
                ), acertos_da_edicao AS (
                    SELECT participacao_aluno_id, count(*) FILTER (WHERE correta) AS corretas, count(*) AS respondidas
                    FROM respostas_corrigidas GROUP BY participacao_aluno_id
                )
                SELECT p.id AS participacao, u.nome, u.login, u.ativo,
                       plano.itens, plano.concluidos, COALESCE(feitas.atividades, 0) AS atividades,
                       COALESCE(acertos.corretas, 0) AS corretas, COALESCE(acertos.respondidas, 0) AS respondidas
                FROM matriculas p
                JOIN usuario u ON u.id = p.usuario_id
                LEFT JOIN atividades_realizadas feitas ON feitas.participacao_aluno_id = p.id
                LEFT JOIN acertos_da_edicao acertos ON acertos.participacao_aluno_id = p.id
                CROSS JOIN LATERAL (
                    SELECT count(i.id) AS itens, count(i.concluido_em) AS concluidos
                    FROM plano_semanal ps
                    JOIN item_plano i ON i.plano_semanal_id = ps.id
                    WHERE ps.participacao_aluno_id = p.id AND ps.inicio_semana = :semana
                ) plano
                """)
            .param("edicao", edicao).param("semana", inicioSemana)
            .query((rs, linha) -> new ProgressoTurma.Aluno(rs.getLong("participacao"), rs.getString("nome"),
                rs.getString("login"), rs.getBoolean("ativo"), rs.getInt("itens"), rs.getInt("concluidos"),
                rs.getInt("atividades"), new ProgressoTurma.Acertos(rs.getLong("corretas"), rs.getLong("respondidas"))))
            .list();
    }

    /** Mesmo recorte de matrículas do painel, inclusive quando a conta do aluno foi inativada. */
    Optional<String> nomeDoAluno(long edicao, long participacao) {
        return banco.sql("""
                SELECT u.nome FROM participacao_aluno p
                JOIN usuario u ON u.id = p.usuario_id
                WHERE p.id = :participacao AND p.edicao_id = :edicao AND p.ativo
                """)
            .param("edicao", edicao).param("participacao", participacao)
            .query(String.class).optional();
    }

    /** Uma resposta conta para cada tema da versão da questão. Temas ativos aparecem mesmo sem dados. */
    List<ProgressoTurma.DesempenhoTema> desempenhoPorTema(long edicao, long participacao) {
        return banco.sql("""
                WITH matriculas AS (
                    SELECT id, edicao_id FROM participacao_aluno
                    WHERE id = :participacao AND edicao_id = :edicao AND ativo
                ),
                """ + TENTATIVAS_E_RESPOSTAS + """
                acertos_por_tema AS (
                    SELECT qt.tema_id, count(*) FILTER (WHERE r.correta) AS corretas, count(*) AS respondidas
                    FROM respostas_corrigidas r
                    JOIN questao_tema qt ON qt.questao_id = r.questao_id
                    GROUP BY qt.tema_id
                )
                SELECT t.nome, COALESCE(a.corretas, 0) AS corretas, COALESCE(a.respondidas, 0) AS respondidas
                FROM tema t LEFT JOIN acertos_por_tema a ON a.tema_id = t.id
                WHERE t.ativo OR a.tema_id IS NOT NULL
                """)
            .param("edicao", edicao).param("participacao", participacao)
            .query((rs, linha) -> new ProgressoTurma.DesempenhoTema(rs.getString("nome"),
                new ProgressoTurma.Acertos(rs.getLong("corretas"), rs.getLong("respondidas"))))
            .list();
    }
}
