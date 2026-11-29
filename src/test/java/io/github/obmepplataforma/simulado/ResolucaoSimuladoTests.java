package io.github.obmepplataforma.simulado;

import static org.junit.jupiter.api.Assertions.*;

import io.github.obmepplataforma.questao.Dificuldade;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest
@Transactional
@Import(GeracaoSimuladoTests.Tempo.class)
class ResolucaoSimuladoTests {
    @Autowired ResolucaoSimulado resolucao;
    @Autowired GeracaoSimulado geracao;
    @Autowired JdbcTemplate banco;
    @Autowired EntityManager jpa;
    String aluno = "resolve-" + UUID.randomUUID();
    String outro = "outro-resolve-" + UUID.randomUUID();
    String monitor = "monitor-resolve-" + UUID.randomUUID();
    long alunoId;
    long outroId;
    long monitorId;
    int ano;
    long edicao;
    long participacao;
    long tema;
    long foraDoSimulado;
    long simulado;
    final List<Long> questoes = new ArrayList<>();
    final List<Long> arquivos = new ArrayList<>();

    @BeforeEach
    void preparar() {
        alunoId = conta(aluno, "ALUNO");
        outroId = conta(outro, "ALUNO");
        monitorId = conta(monitor, "MONITOR");
        ano = ThreadLocalRandom.current().nextInt(25000, 26000);
        edicao = edicao(ano, "2026-03-01", null);
        participacao = matricular(alunoId, edicao);
        matricular(outroId, edicao);
        tema = banco.queryForObject("""
            INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?) RETURNING id
            """, Long.class, "Álgebra " + UUID.randomUUID(), monitorId, monitorId);
        for (int i = 0; i < 3; i++) questao("FACIL");
        foraDoSimulado = questao("MEDIA");
        simulado = geracao.gerar(aluno, new GeracaoSimulado.Pedido(List.of(tema), Dificuldade.FACIL, 3));
    }

    long conta(String login, String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Conta do T09', ?, ?, 'hash-teste', false) RETURNING id
            """, Long.class, login, perfil);
    }

    long edicao(int anoEdicao, String inicio, String fim) {
        return banco.queryForObject("INSERT INTO edicao (ano, data_inicio, data_fim) VALUES (?, ?::date, ?::date) RETURNING id",
            Long.class, anoEdicao, inicio, fim);
    }

    long matricular(long usuario, long edicaoId) {
        return banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) VALUES (?, ?, '2026-03-01') RETURNING id
            """, Long.class, usuario, edicaoId);
    }

    long questao(String dificuldade) {
        long arquivo = banco.queryForObject("""
            INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
            VALUES (?, 'questao.png', 'image/png', 1) RETURNING id
            """, Long.class, "questoes/t09-" + UUID.randomUUID() + ".png");
        long id = banco.queryForObject("""
            INSERT INTO questao (ano, fase, numero_original, arquivo_id, gabarito, dificuldade, criado_por_id, atualizado_por_id)
            VALUES (?, 1, ?, ?, 'A', ?, ?, ?) RETURNING id
            """, Long.class, ThreadLocalRandom.current().nextInt(1000, 10000),
            ThreadLocalRandom.current().nextInt(1, 32768), arquivo, dificuldade, monitorId, monitorId);
        banco.update("INSERT INTO questao_tema (questao_id, tema_id) VALUES (?, ?)", id, tema);
        arquivos.add(arquivo);
        questoes.add(id);
        return id;
    }

    void reabrir() { jpa.flush(); jpa.clear(); }

    List<Long> questoesDoSimulado() {
        return banco.queryForList("SELECT questao_id FROM atividade_questao WHERE atividade_id = ? ORDER BY ordem",
            Long.class, simulado);
    }

    OffsetDateTime primeiroUso(long questao) {
        return banco.queryForObject("SELECT primeiro_uso_em FROM questao WHERE id = ?", OffsetDateTime.class, questao);
    }

    int tentativasDoSimulado() {
        return banco.queryForObject("SELECT count(*) FROM tentativa WHERE atividade_id = ?", Integer.class, simulado);
    }

    List<String> respostas(long tentativa) {
        return banco.queryForList("""
            SELECT aq.ordem || '=' || r.alternativa FROM resposta r
            JOIN atividade_questao aq ON aq.id = r.atividade_questao_id
            WHERE r.tentativa_id = ? ORDER BY aq.ordem
            """, String.class, tentativa);
    }

    int respostasDoSimulado() {
        return banco.queryForObject("""
            SELECT count(*) FROM resposta r JOIN tentativa t ON t.id = r.tentativa_id WHERE t.atividade_id = ?
            """, Integer.class, simulado);
    }

    void assertRecusa(String mensagem, Executable acao) {
        var erro = assertThrows(IllegalArgumentException.class, acao);
        assertEquals(mensagem, erro.getMessage());
    }

    @AfterEach
    void limparEnsaioConcorrente() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) return;
        banco.update("DELETE FROM resposta WHERE tentativa_id IN (SELECT id FROM tentativa WHERE participacao_aluno_id = ?)", participacao);
        banco.update("DELETE FROM tentativa WHERE participacao_aluno_id = ?", participacao);
        banco.update("DELETE FROM atividade_questao WHERE atividade_id = ?", simulado);
        banco.update("DELETE FROM atividade WHERE id = ?", simulado);
        questoes.forEach(id -> banco.update("DELETE FROM questao_tema WHERE questao_id = ?", id));
        questoes.forEach(id -> banco.update("DELETE FROM questao WHERE id = ?", id));
        arquivos.forEach(id -> banco.update("DELETE FROM arquivo WHERE id = ?", id));
        banco.update("DELETE FROM tema WHERE id = ?", tema);
        banco.update("DELETE FROM participacao_aluno WHERE edicao_id = ?", edicao);
        banco.update("DELETE FROM edicao WHERE id = ?", edicao);
        banco.update("DELETE FROM usuario WHERE id IN (?, ?, ?)", alunoId, outroId, monitorId);
    }

    @Test
    void comecaATentativaERegistraOUsoSoDasQuestoesDoSimulado() {
        long id = resolucao.iniciar(aluno, simulado);
        var linha = banco.queryForMap("SELECT numero, estado, participacao_aluno_id FROM tentativa WHERE id = ?", id);
        assertEquals(1, ((Number) linha.get("numero")).intValue());
        assertEquals("EM_ANDAMENTO", linha.get("estado"));
        assertEquals(participacao, ((Number) linha.get("participacao_aluno_id")).longValue());
        for (long questao : questoesDoSimulado()) assertNotNull(primeiroUso(questao));
        assertNull(primeiroUso(foraDoSimulado));
    }

    @Test
    void voltarAoSimuladoContinuaAMesmaTentativa() {
        long primeira = resolucao.iniciar(aluno, simulado);
        long questao = questoesDoSimulado().getFirst();
        OffsetDateTime uso = primeiroUso(questao);
        assertEquals(primeira, resolucao.iniciar(aluno, simulado));
        assertEquals(1, tentativasDoSimulado());
        assertEquals(uso, primeiroUso(questao));
    }

    @Test
    void marcaETrocaAAlternativaQueContinuaGravadaAoReabrir() {
        long id = resolucao.iniciar(aluno, simulado);
        resolucao.marcar(aluno, simulado, 1, "B");
        resolucao.marcar(aluno, simulado, 2, "C");
        resolucao.marcar(aluno, simulado, 1, "E");
        reabrir();
        assertEquals(List.of("1=E", "2=C"), respostas(id));
    }

    @Test
    void naoMarcaAntesDeComecar() {
        var erro = assertThrows(IllegalStateException.class, () -> resolucao.marcar(aluno, simulado, 1, "A"));
        assertEquals("Comece o simulado para responder.", erro.getMessage());
        assertEquals(0, respostasDoSimulado());
    }

    @Test
    void recusaAlternativaForaDeAaE() {
        resolucao.iniciar(aluno, simulado);
        for (String invalida : Arrays.asList(null, "", " ", "F", "a", "AB")) {
            assertRecusa("Escolha uma alternativa de A a E.", () -> resolucao.marcar(aluno, simulado, 1, invalida));
        }
        reabrir();
        assertEquals(0, respostasDoSimulado());
    }

    @Test
    void recusaQuestaoQueNaoEDoSimulado() {
        resolucao.iniciar(aluno, simulado);
        for (int ordem : new int[] {0, 4, -1}) {
            assertRecusa("Questão inexistente neste simulado.", () -> resolucao.marcar(aluno, simulado, ordem, "A"));
        }
        reabrir();
        assertEquals(0, respostasDoSimulado());
    }

    @Test
    void outroAlunoEMonitorNaoComecamNemMarcam() {
        assertThrows(AccessDeniedException.class, () -> resolucao.iniciar(outro, simulado));
        assertThrows(AccessDeniedException.class, () -> resolucao.iniciar(monitor, simulado));
        resolucao.iniciar(aluno, simulado);
        assertThrows(AccessDeniedException.class, () -> resolucao.marcar(outro, simulado, 1, "A"));
        assertThrows(AccessDeniedException.class, () -> resolucao.iniciar(aluno, Long.MAX_VALUE));
        reabrir();
        assertEquals(1, tentativasDoSimulado());
        assertEquals(0, respostasDoSimulado());
    }

    @Test
    void edicaoEncerradaOuMatriculaInativaFicamSoParaConsulta() {
        long id = resolucao.iniciar(aluno, simulado);
        resolucao.marcar(aluno, simulado, 1, "A");
        banco.update("UPDATE edicao SET data_fim = '2026-11-29' WHERE id = ?", edicao);
        resolucao.marcar(aluno, simulado, 2, "B");
        banco.update("UPDATE edicao SET data_fim = '2026-11-28' WHERE id = ?", edicao);
        assertThrows(AccessDeniedException.class, () -> resolucao.marcar(aluno, simulado, 1, "C"));
        assertThrows(AccessDeniedException.class, () -> resolucao.iniciar(aluno, simulado));
        banco.update("UPDATE edicao SET data_fim = NULL WHERE id = ?", edicao);
        banco.update("UPDATE participacao_aluno SET ativo = false WHERE id = ?", participacao);
        assertThrows(AccessDeniedException.class, () -> resolucao.marcar(aluno, simulado, 1, "C"));
        reabrir();
        assertEquals(List.of("1=A", "2=B"), respostas(id));
    }

    @Test
    void simuladoNaoPublicadoNaoComecaNemRecebeRespostas() {
        long id = resolucao.iniciar(aluno, simulado);
        resolucao.marcar(aluno, simulado, 1, "A");
        reabrir();
        for (String estado : List.of("INATIVA", "ENCERRADA")) {
            banco.update("UPDATE atividade SET estado = ? WHERE id = ?", estado, simulado);
            jpa.clear();
            assertThrows(AccessDeniedException.class, () -> resolucao.marcar(aluno, simulado, 1, "B"));
            jpa.clear();
            assertThrows(AccessDeniedException.class, () -> resolucao.iniciar(aluno, simulado));
        }
        reabrir();
        assertEquals(List.of("1=A"), respostas(id));
        assertEquals(1, tentativasDoSimulado());
    }

    @Test
    void simuladoDaEdicaoAnteriorNaoRecebeRespostas() {
        banco.update("UPDATE edicao SET data_fim = '2026-11-28' WHERE id = ?", edicao);
        long nova = edicao(ano + 1000, "2026-11-29", null);
        matricular(alunoId, nova);
        assertThrows(AccessDeniedException.class, () -> resolucao.iniciar(aluno, simulado));
        assertEquals(0, tentativasDoSimulado());
    }

    @Test
    void depoisDeConcluidaComecaOutraTentativa() {
        long primeira = resolucao.iniciar(aluno, simulado);
        resolucao.marcar(aluno, simulado, 1, "D");
        reabrir();
        banco.update("UPDATE tentativa SET estado = 'CONCLUIDA', concluida_em = now() WHERE id = ?", primeira);
        assertThrows(IllegalStateException.class, () -> resolucao.marcar(aluno, simulado, 1, "A"));
        long segunda = resolucao.iniciar(aluno, simulado);
        assertNotEquals(primeira, segunda);
        assertEquals(2, banco.queryForObject("SELECT numero FROM tentativa WHERE id = ?", Integer.class, segunda));
        resolucao.marcar(aluno, simulado, 1, "A");
        reabrir();
        assertEquals(List.of("1=D"), respostas(primeira));
        assertEquals(List.of("1=A"), respostas(segunda));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void doisCliquesEmComecarCriamUmaSoTentativa() throws Exception {
        CountDownLatch largada = new CountDownLatch(1);
        long primeira;
        long segunda;
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Long> comecar = () -> {
                assertTrue(largada.await(10, TimeUnit.SECONDS));
                return resolucao.iniciar(aluno, simulado);
            };
            var a = executor.submit(comecar);
            var b = executor.submit(comecar);
            largada.countDown();
            primeira = a.get(15, TimeUnit.SECONDS);
            segunda = b.get(15, TimeUnit.SECONDS);
        }
        assertEquals(primeira, segunda);
        assertEquals(1, tentativasDoSimulado());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void doisEnviosDaMesmaQuestaoGuardamUmaSoResposta() throws Exception {
        long id = resolucao.iniciar(aluno, simulado);
        CountDownLatch largada = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var envios = new ArrayList<Future<?>>();
            for (String alternativa : List.of("B", "D")) {
                envios.add(executor.submit(() -> {
                    assertTrue(largada.await(10, TimeUnit.SECONDS));
                    resolucao.marcar(aluno, simulado, 1, alternativa);
                    return null;
                }));
            }
            largada.countDown();
            for (var envio : envios) envio.get(15, TimeUnit.SECONDS);
        }
        List<String> gravadas = respostas(id);
        assertEquals(1, gravadas.size());
        assertTrue(List.of("1=B", "1=D").contains(gravadas.getFirst()), gravadas.toString());
    }
}
