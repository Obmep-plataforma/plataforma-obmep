package io.github.obmepplataforma.usuario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class ConquistasTests {
    @Autowired Conquistas conquistas;
    @Autowired JdbcTemplate banco;
    long aluno;
    long edicao;
    long participacao;

    @BeforeEach
    void preparar() {
        aluno = aluno();
        edicao = edicao(2026);
        participacao = vincular(aluno, edicao, true);
    }

    @Test
    void ignoraLoginAtividadeNaoConcluidaListaEHistoricoDeOutraConta() {
        banco.update("UPDATE usuario SET ultimo_acesso_em = CURRENT_TIMESTAMP WHERE id = ?", aluno);
        banco.update("INSERT INTO diagnostico (participacao_aluno_id) VALUES (?)", participacao);
        long simulado = simulado(aluno, edicao, participacao);
        banco.update("INSERT INTO tentativa (atividade_id, participacao_aluno_id, numero) VALUES (?, ?, 1)",
            simulado, participacao);
        banco.update("""
            INSERT INTO tentativa (atividade_id, participacao_aluno_id, numero, estado, cancelada_em)
            VALUES (?, ?, 2, 'CANCELADA', CURRENT_TIMESTAMP)
            """, simulado, participacao);
        long lista = banco.queryForObject("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id, titulo)
            VALUES ('LISTA', ?, ?, ?, 'Lista de teste') RETURNING id
            """, Long.class, edicao, aluno, aluno);
        concluirTentativa(lista, participacao, 1, "2026-11-28T15:00:00Z");

        long outroAluno = aluno();
        long outraParticipacao = vincular(outroAluno, edicao, true);
        concluirDiagnostico(outraParticipacao, "2026-11-28T15:00:00Z");
        concluirTentativa(simulado(outroAluno, edicao, outraParticipacao), outraParticipacao, 1, "2026-11-28T16:00:00Z");

        assertTrue(conquistas.consultar(aluno).isEmpty());
        assertEquals(List.of("Primeiro diagnóstico", "Primeiro simulado"), nomes(outroAluno));
    }

    @Test
    void refazerDiagnosticoPreservaUmaConquistaComADataDaPrimeiraConclusao() {
        concluirDiagnostico(participacao, "2026-11-28T01:30:00Z");
        var primeiraConsulta = conquistas.consultar(aluno);
        assertEquals(List.of("Primeiro diagnóstico"), nomes(aluno));
        assertEquals(LocalDate.of(2026, 11, 27), primeiraConsulta.getFirst().data());

        concluirDiagnostico(participacao, "2026-11-29T13:00:00Z");
        assertEquals(primeiraConsulta, conquistas.consultar(aluno));
    }

    @Test
    void contaSimuladosDistintosEntreEdicoesEUsaADataEmQueChegouAoMarco() {
        long edicaoAnterior = edicao(2025);
        long participacaoAnterior = vincular(aluno, edicaoAnterior, false);
        long primeiro = simulado(aluno, edicaoAnterior, participacaoAnterior);
        concluirTentativa(primeiro, participacaoAnterior, 1, "2025-11-28T15:00:00Z");
        concluirTentativa(primeiro, participacaoAnterior, 2, "2025-11-29T15:00:00Z");
        concluirTentativa(primeiro, participacaoAnterior, 3, "2025-11-30T15:00:00Z");
        assertEquals(List.of("Primeiro simulado"), nomes(aluno));

        concluirTentativa(simulado(aluno, edicao, participacao), participacao, 1, "2026-11-28T15:00:00Z");
        assertEquals(List.of("Primeiro simulado"), nomes(aluno));
        concluirTentativa(simulado(aluno, edicao, participacao), participacao, 1, "2026-11-30T02:59:00Z");
        var obtidas = conquistas.consultar(aluno);
        assertEquals(List.of("Primeiro simulado", "Três simulados"), nomes(aluno));
        assertEquals(LocalDate.of(2025, 11, 28), obtidas.getFirst().data());
        assertEquals(LocalDate.of(2026, 11, 29), obtidas.getLast().data());

        concluirTentativa(simulado(aluno, edicao, participacao), participacao, 1, "2026-11-30T15:00:00Z");
        assertEquals(obtidas, conquistas.consultar(aluno));
    }

    private List<String> nomes(long aluno) {
        return conquistas.consultar(aluno).stream().map(Conquistas.Conquista::nome).toList();
    }

    private long aluno() {
        return banco.queryForObject("""
            INSERT INTO usuario (login, nome, perfil, senha_hash, deve_trocar_senha)
            VALUES (?, 'Aluno de teste', 'ALUNO', 'hash-teste', false) RETURNING id
            """, Long.class, "conquistas-" + UUID.randomUUID());
    }

    private long edicao(int ano) {
        return banco.queryForObject("""
            INSERT INTO edicao (ano, data_inicio, data_fim) VALUES (?, ?, ?) RETURNING id
            """, Long.class, ano, LocalDate.of(ano, 1, 1), LocalDate.of(ano, 12, 31));
    }

    private long vincular(long aluno, long edicao, boolean ativo) {
        return banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, ativo, data_entrada)
            SELECT ?, id, ?, data_inicio FROM edicao WHERE id = ? RETURNING id
            """, Long.class, aluno, ativo, edicao);
    }

    private long simulado(long aluno, long edicao, long participacao) {
        return banco.queryForObject("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id, titulo, participacao_destinataria_id)
            VALUES ('SIMULADO', ?, ?, ?, 'Simulado de teste', ?) RETURNING id
            """, Long.class, edicao, aluno, aluno, participacao);
    }

    private void concluirDiagnostico(long participacao, String data) {
        banco.update("""
            INSERT INTO diagnostico (participacao_aluno_id, estado, concluido_em)
            VALUES (?, 'CONCLUIDO', CAST(? AS timestamptz))
            """, participacao, data);
    }

    private void concluirTentativa(long atividade, long participacao, int numero, String data) {
        banco.update("""
            INSERT INTO tentativa (atividade_id, participacao_aluno_id, numero, estado, concluida_em)
            VALUES (?, ?, ?, 'CONCLUIDA', CAST(? AS timestamptz))
            """, atividade, participacao, numero, data);
    }
}
