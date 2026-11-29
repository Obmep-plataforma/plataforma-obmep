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
class ConclusaoSimuladoTests {
    @Autowired ResolucaoSimulado resolucao;
    @Autowired GeracaoSimulado geracao;
    @Autowired JdbcTemplate banco;
    @Autowired EntityManager jpa;
    String aluno = "conclui-" + UUID.randomUUID();
    String outro = "outro-conclui-" + UUID.randomUUID();
    String monitor = "monitor-conclui-" + UUID.randomUUID();
    long alunoId;
    long outroId;
    long monitorId;
    long edicao;
    long tema;
    long simulado;
    final List<Long> questoes = new ArrayList<>();
    final List<Long> arquivos = new ArrayList<>();

    @BeforeEach
    void preparar() {
        alunoId = conta(aluno, "ALUNO");
        outroId = conta(outro, "ALUNO");
        monitorId = conta(monitor, "MONITOR");
        edicao = banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-03-01') RETURNING id",
            Long.class, ThreadLocalRandom.current().nextInt(28000, 29000));
        matricular(alunoId);
        matricular(outroId);
        tema = banco.queryForObject("""
            INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?) RETURNING id
            """, Long.class, "Combinatória " + UUID.randomUUID(), monitorId, monitorId);
        for (int i = 0; i < 3; i++) questao();
        simulado = geracao.gerar(aluno, new GeracaoSimulado.Pedido(List.of(tema), Dificuldade.FACIL, 3));
    }

    long conta(String login, String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Conta do T10', ?, ?, 'hash-teste', false) RETURNING id
            """, Long.class, login, perfil);
    }

    void matricular(long usuario) {
        banco.update("INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) VALUES (?, ?, '2026-03-01')",
            usuario, edicao);
    }

    void questao() {
        long arquivo = banco.queryForObject("""
            INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
            VALUES (?, 'questao.png', 'image/png', 1) RETURNING id
            """, Long.class, "questoes/t10-" + UUID.randomUUID() + ".png");
        long id = banco.queryForObject("""
            INSERT INTO questao (ano, fase, numero_original, arquivo_id, gabarito, dificuldade, criado_por_id, atualizado_por_id)
            VALUES (?, 1, ?, ?, 'A', 'FACIL', ?, ?) RETURNING id
            """, Long.class, ThreadLocalRandom.current().nextInt(1000, 10000),
            ThreadLocalRandom.current().nextInt(1, 32768), arquivo, monitorId, monitorId);
        banco.update("INSERT INTO questao_tema (questao_id, tema_id) VALUES (?, ?)", id, tema);
        arquivos.add(arquivo);
        questoes.add(id);
    }

    void reabrir() { jpa.flush(); jpa.clear(); }

    long responderTodas(String alternativa) {
        long id = resolucao.iniciar(aluno, simulado);
        for (int ordem = 1; ordem <= 3; ordem++) resolucao.marcar(aluno, simulado, ordem, alternativa);
        return id;
    }

    String estado(long tentativa) {
        return banco.queryForObject("SELECT estado FROM tentativa WHERE id = ?", String.class, tentativa);
    }

    OffsetDateTime concluidaEm(long tentativa) {
        return banco.queryForObject("SELECT concluida_em FROM tentativa WHERE id = ?", OffsetDateTime.class, tentativa);
    }

    List<String> respostas(long tentativa) {
        return banco.queryForList("""
            SELECT aq.ordem || '=' || r.alternativa FROM resposta r
            JOIN atividade_questao aq ON aq.id = r.atividade_questao_id
            WHERE r.tentativa_id = ? ORDER BY aq.ordem
            """, String.class, tentativa);
    }

    @AfterEach
    void limparEnsaioConcorrente() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) return;
        banco.update("DELETE FROM resposta WHERE tentativa_id IN (SELECT id FROM tentativa WHERE atividade_id = ?)", simulado);
        banco.update("DELETE FROM tentativa WHERE atividade_id = ?", simulado);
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
    void finalizaComTodasAsRespostasEGravaAData() {
        long id = responderTodas("B");
        assertEquals(id, resolucao.concluir(aluno, simulado));
        reabrir();
        assertEquals("CONCLUIDA", estado(id));
        assertEquals(GeracaoSimuladoTests.AGORA.toInstant(), concluidaEm(id).toInstant());
    }

    @Test
    void naoFinalizaComPendenciasEInformaQuais() {
        long id = resolucao.iniciar(aluno, simulado);
        resolucao.marcar(aluno, simulado, 2, "C");
        var faltando = assertThrows(ResolucaoSimulado.TentativaIncompleta.class, () -> resolucao.concluir(aluno, simulado));
        assertEquals(List.of((short) 1, (short) 3), faltando.pendentes());
        assertEquals("Responda todas as questões antes de finalizar. Faltam as questões 1 e 3.", faltando.getMessage());
        resolucao.marcar(aluno, simulado, 1, "C");
        var falta = assertThrows(ResolucaoSimulado.TentativaIncompleta.class, () -> resolucao.concluir(aluno, simulado));
        assertEquals("Responda todas as questões antes de finalizar. Falta a questão 3.", falta.getMessage());
        reabrir();
        assertEquals("EM_ANDAMENTO", estado(id));
        assertNull(concluidaEm(id));
    }

    @Test
    void finalizarDeNovoNaoMudaADataNemAsRespostas() {
        long id = responderTodas("D");
        resolucao.concluir(aluno, simulado);
        reabrir();
        banco.update("UPDATE tentativa SET concluida_em = '2026-11-29T09:00:00-03:00' WHERE id = ?", id);
        assertEquals(id, resolucao.concluir(aluno, simulado));
        reabrir();
        assertEquals(OffsetDateTime.parse("2026-11-29T09:00:00-03:00").toInstant(), concluidaEm(id).toInstant());
        assertEquals(List.of("1=D", "2=D", "3=D"), respostas(id));
    }

    @Test
    void depoisDeFinalizarAsRespostasFicamTravadas() {
        long id = responderTodas("A");
        resolucao.concluir(aluno, simulado);
        assertThrows(IllegalStateException.class, () -> resolucao.marcar(aluno, simulado, 1, "E"));
        reabrir();
        assertEquals(List.of("1=A", "2=A", "3=A"), respostas(id));
    }

    @Test
    void finalizarSemComecarERecusado() {
        var erro = assertThrows(IllegalStateException.class, () -> resolucao.concluir(aluno, simulado));
        assertEquals("Comece o simulado para responder.", erro.getMessage());
    }

    @Test
    void outroAlunoEMonitorNaoFinalizam() {
        long id = responderTodas("C");
        assertThrows(AccessDeniedException.class, () -> resolucao.concluir(outro, simulado));
        assertThrows(AccessDeniedException.class, () -> resolucao.concluir(monitor, simulado));
        reabrir();
        assertEquals("EM_ANDAMENTO", estado(id));
    }

    @Test
    void edicaoEncerradaNaoFinaliza() {
        long id = responderTodas("C");
        reabrir();
        banco.update("UPDATE edicao SET data_fim = '2026-11-28' WHERE id = ?", edicao);
        assertThrows(AccessDeniedException.class, () -> resolucao.concluir(aluno, simulado));
        assertEquals("EM_ANDAMENTO", estado(id));
    }

    @Test
    void refazerDepoisDeFinalizarComecaATentativaSeguinte() {
        long primeira = responderTodas("B");
        resolucao.concluir(aluno, simulado);
        long segunda = resolucao.iniciar(aluno, simulado);
        assertNotEquals(primeira, segunda);
        assertThrows(ResolucaoSimulado.TentativaIncompleta.class, () -> resolucao.concluir(aluno, simulado));
        reabrir();
        assertEquals(2, banco.queryForObject("SELECT numero FROM tentativa WHERE id = ?", Integer.class, segunda));
        assertEquals("CONCLUIDA", estado(primeira));
        assertEquals("EM_ANDAMENTO", estado(segunda));
        assertEquals(List.of("1=B", "2=B", "3=B"), respostas(primeira));
        assertEquals(List.of(), respostas(segunda));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void doisCliquesEmFinalizarConcluemUmaVez() throws Exception {
        long id = responderTodas("E");
        CountDownLatch largada = new CountDownLatch(1);
        List<Long> concluidas = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Long> finalizar = () -> {
                assertTrue(largada.await(10, TimeUnit.SECONDS));
                return resolucao.concluir(aluno, simulado);
            };
            var a = executor.submit(finalizar);
            var b = executor.submit(finalizar);
            largada.countDown();
            concluidas.add(a.get(15, TimeUnit.SECONDS));
            concluidas.add(b.get(15, TimeUnit.SECONDS));
        }
        assertEquals(List.of(id, id), concluidas);
        assertEquals("CONCLUIDA", estado(id));
        assertEquals(1, banco.queryForObject("SELECT count(*) FROM tentativa WHERE atividade_id = ?", Integer.class, simulado));
    }
}
