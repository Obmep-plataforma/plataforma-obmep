package io.github.obmepplataforma.estudo;

import java.util.List;
import java.util.Optional;
import java.time.LocalDate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Projeções de leitura dos módulos de usuários e temas, sem expor suas entidades internas. */
@Repository
class VinculosEstudo {
    record TemaDisponivel(Long id, String nome) {}
    private final JdbcTemplate banco;

    VinculosEstudo(JdbcTemplate banco) { this.banco = banco; }

    Optional<Long> participacaoAtual(String login, LocalDate hoje, boolean bloquear) {
        // Mesmo critério do contrato Matriculas de T03: edição vigente mais recente.
        // A trava serializa alterações do aluno, inclusive a criação concorrente do plano.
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

    List<TemaDisponivel> temasAtivos() {
        return banco.query("SELECT id, nome FROM tema WHERE ativo ORDER BY nome",
            (rs, linha) -> new TemaDisponivel(rs.getLong("id"), rs.getString("nome")));
    }

    String nomeTema(Long id) {
        if (id == null) return null;
        return banco.query("SELECT nome FROM tema WHERE id = ?", (rs, linha) -> rs.getString("nome"), id)
            .stream().findFirst().orElse(null);
    }

    boolean temaAtivo(Long id) {
        return Boolean.TRUE.equals(banco.queryForObject("SELECT EXISTS (SELECT 1 FROM tema WHERE id = ? AND ativo)", Boolean.class, id));
    }
}
