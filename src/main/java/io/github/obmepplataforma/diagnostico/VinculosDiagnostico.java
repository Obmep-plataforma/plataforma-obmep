package io.github.obmepplataforma.diagnostico;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class VinculosDiagnostico {
    record Amostra(long temaId, long questaoId) {}
    record Item(long id, long temaId, String tema, long questaoId, short ano, short fase, short numero,
                String dificuldade, RespostaDiagnostico resposta) {
        boolean pendente() { return resposta == null; }
    }

    private final JdbcTemplate banco;

    VinculosDiagnostico(JdbcTemplate banco) { this.banco = banco; }

    Optional<Long> participacaoAtual(String login, LocalDate hoje, boolean bloquear) {
        String sql = """
            SELECT p.id FROM participacao_aluno p
            JOIN usuario u ON u.id = p.usuario_id
            JOIN edicao e ON e.id = p.edicao_id
            WHERE u.login = ? AND u.ativo AND u.perfil = 'ALUNO' AND NOT u.deve_trocar_senha
              AND p.ativo AND e.ativo
              AND e.data_inicio <= ? AND (e.data_fim IS NULL OR e.data_fim >= ?)
            ORDER BY e.ano DESC LIMIT 1
            """;
        if (bloquear) sql += " FOR UPDATE OF p";
        return banco.query(sql, (rs, linha) -> rs.getLong("id"), login, hoje, hoje).stream().findFirst();
    }

    List<Amostra> amostrasElegiveis() {
        return banco.query("""
            SELECT t.id AS tema_id, q.id AS questao_id
            FROM tema t
            JOIN questao q ON q.id = t.questao_amostra_id
            WHERE t.ativo AND q.ativo
              AND EXISTS (SELECT 1 FROM questao_tema qt WHERE qt.tema_id = t.id AND qt.questao_id = q.id)
            ORDER BY t.nome, t.id
            """, (rs, linha) -> new Amostra(rs.getLong("tema_id"), rs.getLong("questao_id")));
    }

    boolean existemAmostrasElegiveis() {
        return Boolean.TRUE.equals(banco.queryForObject("""
            SELECT EXISTS (
              SELECT 1 FROM tema t JOIN questao q ON q.id = t.questao_amostra_id
              WHERE t.ativo AND q.ativo
                AND EXISTS (SELECT 1 FROM questao_tema qt WHERE qt.tema_id = t.id AND qt.questao_id = q.id)
            )
            """, Boolean.class));
    }

    List<Item> itens(long diagnostico) {
        return banco.query("""
            SELECT i.id, i.tema_id, t.nome AS tema, i.questao_amostra_id, q.ano, q.fase,
                   q.numero_original, q.dificuldade, i.resposta
            FROM item_diagnostico i
            JOIN tema t ON t.id = i.tema_id
            JOIN questao q ON q.id = i.questao_amostra_id
            WHERE i.diagnostico_id = ?
            ORDER BY t.nome, t.id
            """, (rs, linha) -> new Item(rs.getLong("id"), rs.getLong("tema_id"), rs.getString("tema"),
                rs.getLong("questao_amostra_id"), rs.getShort("ano"), rs.getShort("fase"),
                rs.getShort("numero_original"), dificuldade(rs.getString("dificuldade")),
                resposta(rs.getString("resposta"))), diagnostico);
    }

    boolean amostraPertenceAoDiagnosticoAtual(String login, LocalDate hoje, long questao) {
        return Boolean.TRUE.equals(banco.queryForObject("""
            SELECT EXISTS (
              SELECT 1 FROM item_diagnostico i
              JOIN diagnostico d ON d.id = i.diagnostico_id
              JOIN participacao_aluno p ON p.id = d.participacao_aluno_id
              JOIN usuario u ON u.id = p.usuario_id
              JOIN edicao e ON e.id = p.edicao_id
              WHERE u.login = ? AND u.ativo AND p.ativo AND e.ativo
                AND e.data_inicio <= ? AND (e.data_fim IS NULL OR e.data_fim >= ?)
                AND i.questao_amostra_id = ?
            )
            """, Boolean.class, login, hoje, hoje, questao));
    }

    private static RespostaDiagnostico resposta(String valor) {
        return valor == null ? null : RespostaDiagnostico.valueOf(valor);
    }

    private static String dificuldade(String valor) {
        return switch (valor) {
            case "FACIL" -> "Fácil";
            case "MEDIA" -> "Moderada";
            case "DIFICIL" -> "Difícil";
            default -> valor;
        };
    }
}
