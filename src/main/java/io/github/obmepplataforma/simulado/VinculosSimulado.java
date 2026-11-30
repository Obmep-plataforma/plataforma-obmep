package io.github.obmepplataforma.simulado;

import io.github.obmepplataforma.questao.Dificuldade;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Projeções de leitura dos módulos de usuários e questões, sem expor suas entidades internas. */
@Repository
class VinculosSimulado {
    record Matricula(long participacao, long edicao, long aluno) {}
    record TemaDisponivel(Long id, String nome) {}
    record Origem(short ano, short fase, short nivel, short numero) {}
    record ArquivoDaQuestao(String chave, String tipoMime) {}

    private final JdbcClient banco;

    VinculosSimulado(JdbcClient banco) { this.banco = banco; }

    /**
     * Mesmo critério do contrato Matriculas de T03 e do plano semanal de T11: edição vigente mais recente.
     * Com trava, a matrícula não pode ser encerrada durante a geração e os pedidos do mesmo aluno ficam em fila.
     */
    Optional<Matricula> matriculaAtual(String login, LocalDate hoje, boolean bloquear) {
        String sql = """
            SELECT p.id AS participacao, p.edicao_id AS edicao, u.id AS aluno
            FROM participacao_aluno p
            JOIN usuario u ON u.id = p.usuario_id
            JOIN edicao e ON e.id = p.edicao_id
            WHERE u.login = :login AND u.ativo AND u.perfil = 'ALUNO' AND NOT u.deve_trocar_senha
              AND p.ativo AND e.ativo
              AND e.data_inicio <= :hoje AND (e.data_fim IS NULL OR e.data_fim >= :hoje)
            ORDER BY e.ano DESC LIMIT 1
            """;
        if (bloquear) sql += " FOR UPDATE OF p";
        return banco.sql(sql)
            .param("login", login).param("hoje", hoje)
            .query((rs, linha) -> new Matricula(rs.getLong("participacao"), rs.getLong("edicao"), rs.getLong("aluno")))
            .optional();
    }

    /** A participação pertence à conta informada, em qualquer edição. */
    boolean participacaoDaConta(long participacao, String login) {
        return banco.sql("""
                SELECT EXISTS (SELECT 1 FROM participacao_aluno p JOIN usuario u ON u.id = p.usuario_id
                               WHERE p.id = :participacao AND u.login = :login)
                """)
            .param("participacao", participacao).param("login", login)
            .query(Boolean.class)
            .single();
    }

    /** Uma linha por tentativa concluída dos simulados pessoais, sem carregar respostas nem gabaritos. */
    List<ResultadoSimulado.TentativaConcluida> historico(String login) {
        return banco.sql("""
                SELECT a.id AS simulado, a.titulo, e.ano, t.numero, t.concluida_em
                FROM usuario u
                JOIN participacao_aluno p ON p.usuario_id = u.id
                JOIN edicao e ON e.id = p.edicao_id
                JOIN atividade a ON a.participacao_destinataria_id = p.id AND a.edicao_id = e.id
                JOIN tentativa t ON t.atividade_id = a.id AND t.participacao_aluno_id = p.id
                WHERE u.login = :login AND u.perfil = 'ALUNO' AND u.ativo AND NOT u.deve_trocar_senha
                  AND a.tipo = 'SIMULADO' AND t.estado = 'CONCLUIDA'
                ORDER BY t.concluida_em DESC, t.id DESC
                """)
            .param("login", login)
            .query((rs, linha) -> new ResultadoSimulado.TentativaConcluida(rs.getLong("simulado"),
                rs.getString("titulo"), rs.getShort("ano"), rs.getShort("numero"),
                rs.getObject("concluida_em", OffsetDateTime.class)
                    .atZoneSameInstant(CalendarioSimulado.FUSO).toOffsetDateTime()))
            .list();
    }

    /** Todos os temas ativos, em ordem alfabética, para o formulário de geração. */
    List<TemaDisponivel> temasAtivos() {
        return banco.sql("SELECT id, nome FROM tema WHERE ativo ORDER BY nome")
            .query((rs, linha) -> new TemaDisponivel(rs.getLong("id"), rs.getString("nome")))
            .list();
    }

    /** Prova de origem das questões informadas: ano, fase, nível e número. O gabarito fica de fora. */
    Map<Long, Origem> origens(Collection<Long> questoes) {
        return banco.sql("SELECT id, ano, fase, nivel, numero_original FROM questao WHERE id IN (:questoes)")
            .param("questoes", questoes)
            .query((rs, linha) -> Map.entry(rs.getLong("id"), new Origem(rs.getShort("ano"), rs.getShort("fase"),
                rs.getShort("nivel"), rs.getShort("numero_original"))))
            .list().stream()
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** Gabarito da versão exata de cada questão. Só a correção de tentativa concluída usa este dado (RNF13). */
    Map<Long, Character> gabaritos(Collection<Long> questoes) {
        return banco.sql("SELECT id, gabarito FROM questao WHERE id IN (:questoes)")
            .param("questoes", questoes)
            .query((rs, linha) -> Map.entry(rs.getLong("id"), rs.getString("gabarito").charAt(0)))
            .list().stream()
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** Nomes dos temas ligados a cada versão de questão, inclusive temas inativados depois do uso. */
    Map<Long, List<String>> temasDasQuestoes(Collection<Long> questoes) {
        return banco.sql("""
                SELECT qt.questao_id, t.nome FROM questao_tema qt JOIN tema t ON t.id = qt.tema_id
                WHERE qt.questao_id IN (:questoes) ORDER BY t.nome
                """)
            .param("questoes", questoes)
            .query((rs, linha) -> Map.entry(rs.getLong("questao_id"), rs.getString("nome")))
            .list().stream()
            .collect(Collectors.groupingBy(Map.Entry::getKey,
                Collectors.mapping(Map.Entry::getValue, Collectors.toList())));
    }

    /** Chave e tipo da imagem da versão exata da questão. */
    Optional<ArquivoDaQuestao> arquivo(long questao) {
        return banco.sql("""
                SELECT a.chave_armazenamento, a.tipo_mime FROM questao q JOIN arquivo a ON a.id = q.arquivo_id
                WHERE q.id = :questao
                """)
            .param("questao", questao)
            .query((rs, linha) -> new ArquivoDaQuestao(rs.getString("chave_armazenamento"), rs.getString("tipo_mime")))
            .optional();
    }

    /** Temas ativos entre os informados, em ordem alfabética. */
    List<TemaDisponivel> temasAtivos(Collection<Long> ids) {
        return banco.sql("SELECT id, nome FROM tema WHERE ativo AND id IN (:ids) ORDER BY nome")
            .param("ids", ids)
            .query((rs, linha) -> new TemaDisponivel(rs.getLong("id"), rs.getString("nome")))
            .list();
    }

    /** Questões que podem entrar em um novo simulado: ativas, da primeira fase, com um dos temas e a dificuldade. */
    List<Long> questoesElegiveis(Collection<Long> temas, Dificuldade dificuldade) {
        return banco.sql("""
                SELECT q.id FROM questao q
                WHERE q.ativo AND q.fase = 1 AND q.dificuldade = :dificuldade
                  AND EXISTS (SELECT 1 FROM questao_tema qt WHERE qt.questao_id = q.id AND qt.tema_id IN (:temas))
                ORDER BY q.id
                """)
            .param("dificuldade", dificuldade.name()).param("temas", temas)
            .query(Long.class)
            .list();
    }
}
