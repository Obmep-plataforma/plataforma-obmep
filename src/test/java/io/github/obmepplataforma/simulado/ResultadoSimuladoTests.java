package io.github.obmepplataforma.simulado;

import static io.github.obmepplataforma.questao.Dificuldade.FACIL;
import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
@Import(GeracaoSimuladoTests.Tempo.class)
class ResultadoSimuladoTests {
    @Autowired ResultadoSimulado resultados;
    @Autowired ResolucaoSimulado resolucao;
    @Autowired GeracaoSimulado geracao;
    @Autowired JdbcTemplate banco;
    @Autowired EntityManager jpa;
    String aluno = "resultado-" + UUID.randomUUID();
    String outro = "outro-resultado-" + UUID.randomUUID();
    String monitor = "monitor-resultado-" + UUID.randomUUID();
    long monitorId;
    long edicao;
    long geometria;
    String nomeAlgebra = "Álgebra " + UUID.randomUUID();
    String nomeGeometria = "Geometria " + UUID.randomUUID();
    long questaoA;
    long questaoB;
    long questaoC;
    long simulado;

    @BeforeEach
    void preparar() {
        long alunoId = conta(aluno, "ALUNO");
        long outroId = conta(outro, "ALUNO");
        monitorId = conta(monitor, "MONITOR");
        edicao = banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-03-01') RETURNING id",
            Long.class, ThreadLocalRandom.current().nextInt(29000, 30000));
        matricular(alunoId);
        matricular(outroId);
        long algebra = tema(nomeAlgebra);
        geometria = tema(nomeGeometria);
        // Gabaritos A, B e C. A questão B tem dois temas e conta para os dois.
        questaoA = questao("A", algebra);
        questaoB = questao("B", algebra, geometria);
        questaoC = questao("C", geometria);
        simulado = geracao.gerar(aluno, new GeracaoSimulado.Pedido(List.of(algebra, geometria), FACIL, 3));
    }

    long conta(String login, String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Conta do resultado', ?, ?, 'hash-teste', false) RETURNING id
            """, Long.class, login, perfil);
    }

    void matricular(long usuario) {
        banco.update("INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) VALUES (?, ?, '2026-03-01')",
            usuario, edicao);
    }

    long tema(String nome) {
        return banco.queryForObject("""
            INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?) RETURNING id
            """, Long.class, nome, monitorId, monitorId);
    }

    long arquivo() {
        return banco.queryForObject("""
            INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
            VALUES (?, 'questao.png', 'image/png', 1) RETURNING id
            """, Long.class, "questoes/t10-" + UUID.randomUUID() + ".png");
    }

    long questao(String gabarito, long... temas) {
        long id = banco.queryForObject("""
            INSERT INTO questao (ano, fase, numero_original, arquivo_id, gabarito, dificuldade, criado_por_id, atualizado_por_id)
            VALUES (?, 1, ?, ?, ?, 'FACIL', ?, ?) RETURNING id
            """, Long.class, ThreadLocalRandom.current().nextInt(1000, 10000),
            ThreadLocalRandom.current().nextInt(1, 32768), arquivo(), gabarito, monitorId, monitorId);
        for (long tema : temas) banco.update("INSERT INTO questao_tema (questao_id, tema_id) VALUES (?, ?)", id, tema);
        return id;
    }

    /** Como no T07: corrigir uma questão usada retira a versão anterior e cria a seguinte. */
    void revisar(long anterior, String gabarito) {
        banco.update("UPDATE questao SET ativo = false WHERE id = ?", anterior);
        long nova = banco.queryForObject("""
            INSERT INTO questao (ano, fase, nivel, numero_original, versao, questao_anterior_id, arquivo_id,
                                 gabarito, dificuldade, criado_por_id, atualizado_por_id)
            SELECT ano, fase, nivel, numero_original, versao + 1, id, ?, ?, dificuldade, criado_por_id, atualizado_por_id
            FROM questao WHERE id = ? RETURNING id
            """, Long.class, arquivo(), gabarito, anterior);
        banco.update("INSERT INTO questao_tema (questao_id, tema_id) SELECT ?, tema_id FROM questao_tema WHERE questao_id = ?",
            nova, anterior);
    }

    void reabrir() { jpa.flush(); jpa.clear(); }

    /** Começa a tentativa, ou a seguinte depois de uma concluída, e responde cada questão com a letra indicada. */
    void responder(Map<Long, String> letras) {
        resolucao.iniciar(aluno, simulado);
        for (var linha : banco.queryForList(
                "SELECT ordem, questao_id FROM atividade_questao WHERE atividade_id = ? ORDER BY ordem", simulado)) {
            int ordem = ((Number) linha.get("ordem")).intValue();
            long questao = ((Number) linha.get("questao_id")).longValue();
            resolucao.marcar(aluno, simulado, ordem, letras.get(questao));
        }
    }

    Map<Long, String> duasCertas() { return Map.of(questaoA, "A", questaoB, "B", questaoC, "E"); }

    @Test
    void corrigeAcertosTotaisEPorTemaPelaVersaoUsada() {
        responder(duasCertas());
        resolucao.concluir(aluno, simulado);
        var resultado = resultados.ultimo(aluno, simulado).orElseThrow();
        assertEquals(1, resultado.tentativa());
        assertEquals(2, resultado.acertos());
        assertEquals(3, resultado.respondidas());
        assertEquals(67, resultado.percentual());
        assertEquals(GeracaoSimuladoTests.AGORA.toInstant(), resultado.concluidaEm().toInstant());
        assertEquals(List.of(new ResultadoSimulado.DesempenhoTema(nomeAlgebra, 2, 2),
            new ResultadoSimulado.DesempenhoTema(nomeGeometria, 1, 2)), resultado.porTema());
        assertEquals(List.of(1, 2, 3), resultado.itens().stream().map(item -> (int) item.ordem()).toList());
        for (var item : resultado.itens()) {
            switch (item.gabarito()) {
                case 'A' -> {
                    assertTrue(item.correta());
                    assertEquals(List.of(nomeAlgebra), item.temas());
                }
                case 'B' -> {
                    assertTrue(item.correta());
                    assertEquals(List.of(nomeAlgebra, nomeGeometria), item.temas());
                }
                case 'C' -> {
                    assertEquals('E', item.marcada());
                    assertFalse(item.correta());
                    assertEquals(List.of(nomeGeometria), item.temas());
                }
                default -> fail("Gabarito inesperado: " + item.gabarito());
            }
        }
    }

    @Test
    void antesDaConclusaoNaoHaResultadoNemGabarito() {
        assertTrue(resultados.ultimo(aluno, simulado).isEmpty());
        responder(duasCertas());
        assertTrue(resultados.ultimo(aluno, simulado).isEmpty());
    }

    @Test
    void novaVersaoDaQuestaoNaoMudaOResultado() {
        responder(duasCertas());
        resolucao.concluir(aluno, simulado);
        reabrir();
        revisar(questaoC, "E");
        var resultado = resultados.ultimo(aluno, simulado).orElseThrow();
        assertEquals(2, resultado.acertos());
        var corrigida = resultado.itens().stream().filter(item -> item.marcada() == 'E').findFirst().orElseThrow();
        assertEquals('C', corrigida.gabarito());
        assertFalse(corrigida.correta());
    }

    @Test
    void outraContaNaoVeOResultado() {
        responder(duasCertas());
        resolucao.concluir(aluno, simulado);
        assertTrue(resultados.ultimo(outro, simulado).isEmpty());
        assertTrue(resultados.ultimo(monitor, simulado).isEmpty());
        assertTrue(resultados.ultimo(aluno, Long.MAX_VALUE).isEmpty());
    }

    @Test
    void edicaoEncerradaETemaInativadoMantemOResultado() {
        responder(duasCertas());
        resolucao.concluir(aluno, simulado);
        reabrir();
        banco.update("UPDATE edicao SET data_fim = '2026-11-28' WHERE id = ?", edicao);
        banco.update("UPDATE tema SET ativo = false WHERE id = ?", geometria);
        var resultado = resultados.ultimo(aluno, simulado).orElseThrow();
        assertEquals(2, resultado.acertos());
        assertEquals(List.of(nomeAlgebra, nomeGeometria),
            resultado.porTema().stream().map(ResultadoSimulado.DesempenhoTema::tema).toList());
    }

    @Test
    void refazerMostraAUltimaTentativaConcluida() {
        responder(duasCertas());
        resolucao.concluir(aluno, simulado);
        responder(Map.of(questaoA, "A", questaoB, "B", questaoC, "C"));
        assertEquals(1, resultados.ultimo(aluno, simulado).orElseThrow().tentativa());
        resolucao.concluir(aluno, simulado);
        reabrir();
        var resultado = resultados.ultimo(aluno, simulado).orElseThrow();
        assertEquals(2, resultado.tentativa());
        assertEquals(3, resultado.acertos());
        assertEquals(100, resultado.percentual());
        assertEquals(List.of(new ResultadoSimulado.DesempenhoTema(nomeAlgebra, 2, 2),
            new ResultadoSimulado.DesempenhoTema(nomeGeometria, 2, 2)), resultado.porTema());
    }

    @Test
    void historicoMostraAsRepeticoesConcluidasDaMaisRecenteParaAMaisAntiga() {
        assertTrue(resultados.historico(aluno).isEmpty());
        responder(duasCertas());
        long primeira = resolucao.concluir(aluno, simulado);
        responder(duasCertas());
        resolucao.concluir(aluno, simulado);
        long cancelada = resolucao.iniciar(aluno, simulado);
        banco.update("UPDATE tentativa SET estado = 'CANCELADA', cancelada_em = CURRENT_TIMESTAMP WHERE id = ?", cancelada);
        resolucao.iniciar(aluno, simulado);
        reabrir();
        banco.update("UPDATE tentativa SET concluida_em = '2026-11-29 01:30:00+00' WHERE id = ?", primeira);

        var historico = resultados.historico(aluno);
        assertEquals(List.of(2, 1), historico.stream().map(item -> (int) item.numero()).toList());
        assertTrue(historico.stream().allMatch(item -> item.simuladoId() == simulado));
        assertEquals(OffsetDateTime.parse("2026-11-28T22:30:00-03:00"), historico.getLast().concluidaEm());
        assertTrue(resultados.daTentativa(aluno, simulado, (short) 3).isEmpty());
        assertTrue(resultados.daTentativa(aluno, simulado, (short) 4).isEmpty());
    }

    @Test
    void consultaATentativaEscolhidaComSeuProprioResultado() {
        responder(duasCertas());
        resolucao.concluir(aluno, simulado);
        responder(Map.of(questaoA, "A", questaoB, "B", questaoC, "C"));
        resolucao.concluir(aluno, simulado);
        reabrir();

        var primeira = resultados.daTentativa(aluno, simulado, (short) 1).orElseThrow();
        var segunda = resultados.daTentativa(aluno, simulado, (short) 2).orElseThrow();
        assertEquals(67, primeira.percentual());
        assertEquals(100, segunda.percentual());
        assertEquals(1, primeira.porTema().stream().filter(tema -> tema.tema().equals(nomeGeometria))
            .findFirst().orElseThrow().acertos());
        assertEquals(segunda, resultados.ultimo(aluno, simulado).orElseThrow());
        assertTrue(resultados.daTentativa(aluno, simulado, (short) 99).isEmpty());
    }

    @Test
    void historicoDeEdicaoEncerradaContinuaDisponivelSomenteParaODono() {
        responder(duasCertas());
        resolucao.concluir(aluno, simulado);
        reabrir();
        banco.update("UPDATE edicao SET data_fim = '2026-11-28' WHERE id = ?", edicao);

        var tentativa = resultados.historico(aluno).getFirst();
        assertEquals(banco.queryForObject("SELECT ano FROM edicao WHERE id = ?", Short.class, edicao),
            tentativa.anoEdicao());
        assertEquals(simulado, tentativa.simuladoId());
        assertTrue(resultados.daTentativa(aluno, simulado, tentativa.numero()).isPresent());
        assertTrue(resultados.historico(outro).isEmpty());
        assertTrue(resultados.daTentativa(outro, simulado, tentativa.numero()).isEmpty());
    }
}
