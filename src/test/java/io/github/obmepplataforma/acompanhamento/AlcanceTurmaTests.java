package io.github.obmepplataforma.acompanhamento;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class AlcanceTurmaTests {
    /** Quarta-feira, 25/11/2026, ao meio-dia em São Paulo. A semana atual começa em 23/11. */
    static final Clock QUARTA = Clock.fixed(Instant.parse("2026-11-25T15:00:00Z"), ZoneOffset.UTC);
    static final LocalDate SEMANA_ATUAL = LocalDate.parse("2026-11-23");

    @Autowired VinculosAcompanhamento vinculos;
    @Autowired JdbcTemplate banco;
    ProgressoTurma progresso;
    String professor = "professor-t14-" + UUID.randomUUID();
    String monitor = "monitor-t14-" + UUID.randomUUID();
    long monitorId;
    int anoBase;

    @BeforeEach
    void preparar() {
        progresso = new ProgressoTurma(vinculos, QUARTA);
        conta(professor, "PROFESSOR", true, false);
        monitorId = conta(monitor, "MONITOR", true, false);
        anoBase = ThreadLocalRandom.current().nextInt(15000, 15900);
    }

    long conta(String login, String perfil, boolean ativa, boolean senhaTemporaria) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, ativo, deve_trocar_senha)
            VALUES ('Conta do T14', ?, ?, 'hash-teste', ?, ?) RETURNING id
            """, Long.class, login, perfil, ativa, senhaTemporaria);
    }

    /** Edição com ano relativo à base do teste: um deslocamento maior é uma edição mais recente. */
    long edicao(int deslocamento, String inicio, String fim, boolean ativa) {
        return banco.queryForObject("""
            INSERT INTO edicao (ano, data_inicio, data_fim, ativo) VALUES (?, ?::date, ?::date, ?) RETURNING id
            """, Long.class, anoBase + deslocamento, inicio, fim, ativa);
    }

    void vincular(long usuario, long edicao, boolean ativo, String inicio, String fim) {
        banco.update("""
            INSERT INTO vinculo_monitor (usuario_id, edicao_id, ativo, data_inicio, data_fim)
            VALUES (?, ?, ?, ?::date, ?::date)
            """, usuario, edicao, ativo, inicio, fim);
    }

    /** Vínculo ativo do monitor do teste, sem data de fim. */
    void vincular(long edicao) {
        vincular(monitorId, edicao, true, "2024-03-01", null);
    }

    long matricular(long usuario, long edicao) {
        return banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada)
            VALUES (?, ?, '2026-03-01') RETURNING id
            """, Long.class, usuario, edicao);
    }

    static List<Long> ids(ProgressoTurma.Painel painel) {
        return painel.edicoes().stream().map(ProgressoTurma.EdicaoVisivel::id).toList();
    }

    static String situacao(ProgressoTurma.Painel painel, long edicao) {
        return painel.edicoes().stream().filter(opcao -> opcao.id() == edicao).findFirst().orElseThrow().situacao();
    }

    @Test
    void professorVeTodasAsEdicoesDaMaisRecenteParaAMaisAntiga() {
        long anterior = edicao(0, "2025-03-01", "2025-11-30", true);
        long atual = edicao(1, "2026-03-01", null, true);
        long inativa = edicao(2, "2026-03-01", null, false);

        var painel = progresso.abrir(professor, null, null);

        assertEquals(banco.queryForList("SELECT id FROM edicao ORDER BY ano DESC", Long.class), ids(painel));
        assertEquals("Encerrada", situacao(painel, anterior));
        assertEquals("Ativa", situacao(painel, atual));
        assertEquals("Inativa", situacao(painel, inativa));
        // Pelo seletor, o professor abre qualquer edição, inclusive a inativa.
        assertEquals(inativa, progresso.abrir(professor, inativa, null).edicao().id());
    }

    @Test
    void monitorVeSoAsEdicoesComVinculoAtivoInclusiveEncerradas() {
        long desfeito = edicao(0, "2024-03-01", "2024-11-30", true);
        long anterior = edicao(1, "2025-03-01", "2025-11-30", true);
        long atual = edicao(2, "2026-03-01", null, true);
        long vencido = edicao(3, "2026-03-01", null, true);
        edicao(4, "2026-03-01", null, true);
        vincular(monitorId, desfeito, false, "2024-03-01", null);
        vincular(anterior);
        vincular(atual);
        // O próprio vínculo terminou em 31/10, embora a edição continue.
        vincular(monitorId, vencido, true, "2026-03-01", "2026-10-31");

        var painel = progresso.abrir(monitor, null, null);

        assertEquals(List.of(atual, anterior), ids(painel));
        assertEquals("Encerrada", situacao(painel, anterior));
    }

    @Test
    void monitorNaoAbreEdicaoSemVinculoAtivoPeloEndereco() {
        long atual = edicao(0, "2026-03-01", null, true);
        long desfeito = edicao(1, "2026-03-01", null, true);
        long semVinculo = edicao(2, "2026-03-01", null, true);
        vincular(atual);
        vincular(monitorId, desfeito, false, "2026-03-01", null);

        assertThrows(AccessDeniedException.class, () -> progresso.abrir(monitor, semVinculo, null));
        assertThrows(AccessDeniedException.class, () -> progresso.abrir(monitor, desfeito, null));
        assertThrows(AccessDeniedException.class, () -> progresso.abrir(monitor, -1L, null));
        assertEquals(atual, progresso.abrir(monitor, atual, null).edicao().id());
    }

    @Test
    void monitorSemVinculoVeSoOAviso() {
        edicao(0, "2026-03-01", null, true);

        var painel = progresso.abrir(monitor, null, null);

        assertTrue(painel.semEdicao());
        assertEquals(List.of(), painel.edicoes());
        assertNull(painel.turma());
    }

    @Test
    void alunoEContaInativaOuComSenhaTemporariaNaoVeemEdicao() {
        long atual = edicao(0, "2026-03-01", null, true);
        String aluno = "aluno-t14-" + UUID.randomUUID();
        matricular(conta(aluno, "ALUNO", true, false), atual);
        String inativo = "monitor-inativo-t14-" + UUID.randomUUID();
        vincular(conta(inativo, "MONITOR", false, false), atual, true, "2026-03-01", null);
        String temporaria = "monitor-novo-t14-" + UUID.randomUUID();
        vincular(conta(temporaria, "MONITOR", true, true), atual, true, "2026-03-01", null);
        String professorInativo = "professor-inativo-t14-" + UUID.randomUUID();
        conta(professorInativo, "PROFESSOR", false, false);

        for (String login : List.of(aluno, inativo, temporaria, professorInativo)) {
            assertTrue(progresso.abrir(login, null, null).semEdicao(), login);
            assertThrows(AccessDeniedException.class, () -> progresso.abrir(login, atual, null), login);
        }
    }

    @Test
    void abreNaEdicaoVigenteMaisRecenteENaSemanaAtual() {
        // Sem data de fim, a edição antiga continua vigente, mas a de 2026 é mais recente.
        long antiga = edicao(0, "2025-03-01", null, true);
        long atual = edicao(1, "2026-03-01", null, true);
        long programada = edicao(2, "2027-03-01", null, true);
        long inativa = edicao(3, "2026-03-01", null, false);
        for (long edicao : List.of(antiga, atual, programada, inativa)) vincular(edicao);

        var painel = progresso.abrir(monitor, null, null);

        assertEquals(atual, painel.edicao().id());
        assertEquals(atual, painel.turma().edicao());
        assertFalse(painel.encerrada());
        assertEquals(SEMANA_ATUAL, painel.turma().inicioSemana());
        assertEquals("Ativa", situacao(painel, antiga));
        assertEquals("Programada", situacao(painel, programada));
        assertEquals("Inativa", situacao(painel, inativa));
    }

    @Test
    void semEdicaoVigenteAbreNaMaisRecente() {
        long encerrada = edicao(0, "2025-03-01", "2025-11-30", true);
        long programada = edicao(1, "2027-03-01", null, true);
        vincular(encerrada);
        vincular(programada);

        var painel = progresso.abrir(monitor, null, null);

        assertEquals(programada, painel.edicao().id());
        assertFalse(painel.encerrada());
        assertEquals(SEMANA_ATUAL, painel.turma().inicioSemana());
    }

    @Test
    void edicaoEncerradaAbreNaUltimaSemanaDela() {
        // A edição terminou na quarta-feira, 15/07/2026. A última semana começa em 13/07.
        long encerrada = edicao(0, "2026-03-01", "2026-07-15", true);
        vincular(encerrada);
        long participacao = matricular(conta("aluno-t14-" + UUID.randomUUID(), "ALUNO", true, false), encerrada);
        long plano = banco.queryForObject("""
            INSERT INTO plano_semanal (participacao_aluno_id, inicio_semana) VALUES (?, '2026-07-13') RETURNING id
            """, Long.class, participacao);
        banco.update("""
            INSERT INTO item_plano (plano_semanal_id, descricao, data_planejada, concluido_em)
            VALUES (?, 'Revisar geometria', '2026-07-14', '2026-07-14T10:00:00-03:00'),
                   (?, 'Resolver lista', '2026-07-15', NULL)
            """, plano, plano);

        var painel = progresso.abrir(monitor, null, null);

        assertEquals(encerrada, painel.edicao().id());
        assertTrue(painel.encerrada());
        assertEquals(LocalDate.parse("2026-07-13"), painel.turma().inicioSemana());
        var aluno = painel.turma().alunos().getFirst();
        assertEquals(2, aluno.itensPlano());
        assertEquals(1, aluno.itensConcluidos());
        // A semana pedida continua valendo na edição encerrada.
        var pedida = progresso.abrir(monitor, encerrada, SEMANA_ATUAL.plusDays(2));
        assertEquals(SEMANA_ATUAL, pedida.turma().inicioSemana());
    }

    @Test
    void detalheRespeitaOVinculoDoMonitorEAMatriculaDaEdicaoPedida() {
        long encerrada = edicao(0, "2026-03-01", "2026-07-15", true);
        long restrita = edicao(1, "2026-03-01", null, true);
        vincular(encerrada);
        vincular(monitorId, restrita, true, "2026-03-01", "2026-10-31");
        String aluno = "aluno-t16-" + UUID.randomUUID();
        long conta = conta(aluno, "ALUNO", true, false);
        long anterior = matricular(conta, encerrada);
        long atual = matricular(conta, restrita);
        long semMatriculaAtiva = matricular(conta("outro-t16-" + UUID.randomUUID(), "ALUNO", true, false), encerrada);
        banco.update("UPDATE participacao_aluno SET ativo = false WHERE id = ?", semMatriculaAtiva);

        assertEquals(anterior, progresso.desempenho(monitor, encerrada, anterior).participacao());
        assertEquals(atual, progresso.desempenho(professor, restrita, atual).participacao());
        assertThrows(AccessDeniedException.class, () -> progresso.desempenho(monitor, restrita, atual));
        assertThrows(AccessDeniedException.class, () -> progresso.desempenho(monitor, encerrada, atual));
        assertThrows(AccessDeniedException.class, () -> progresso.desempenho(professor, encerrada, semMatriculaAtiva));
        assertThrows(AccessDeniedException.class, () -> progresso.desempenho(aluno, encerrada, anterior));
        banco.update("UPDATE usuario SET ativo = false, inativado_em = CURRENT_TIMESTAMP WHERE id = ?", conta);
        assertEquals(anterior, progresso.desempenho(monitor, encerrada, anterior).participacao());
    }
}
