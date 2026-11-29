package io.github.obmepplataforma.simulado;

import static io.github.obmepplataforma.questao.Dificuldade.FACIL;
import static org.junit.jupiter.api.Assertions.*;

import io.github.obmepplataforma.questao.Dificuldade;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@SpringBootTest
@Transactional
@Import(GeracaoSimuladoTests.Tempo.class)
class GeracaoSimuladoTests {
    static final OffsetDateTime AGORA = OffsetDateTime.parse("2026-11-29T10:00:00-03:00");

    @TestConfiguration
    static class Tempo {
        @Bean @Primary @Qualifier("relogioSimulado")
        Clock tempoDeTeste() { return Clock.fixed(AGORA.toInstant(), CalendarioSimulado.FUSO); }

        @Bean @Primary @Qualifier("relogioEstudo")
        Clock tempoEstudoDeTeste() { return tempoDeTeste(); }
    }

    @Autowired GeracaoSimulado geracao;
    @Autowired VinculosSimulado vinculos;
    @Autowired JdbcTemplate banco;
    String aluno = "simulado-" + UUID.randomUUID();
    String monitor = "monitor-" + UUID.randomUUID();
    long alunoId;
    long monitorId;
    int ano;
    long edicao;
    long participacao;
    long algebra;
    long geometria;
    long combinatoria;
    long temaInativo;
    long facil1;
    long facil2;
    long facil3;
    long facilAlgebraEGeometria;
    long facilGeometria;
    final List<Long> questoes = new ArrayList<>();
    final List<Long> arquivos = new ArrayList<>();

    @BeforeEach
    void preparar() {
        alunoId = conta(aluno, "ALUNO");
        monitorId = conta(monitor, "MONITOR");
        ano = ThreadLocalRandom.current().nextInt(20000, 21000);
        edicao = edicao(ano, "2026-03-01", null);
        participacao = matricular(alunoId, edicao);
        algebra = tema("Álgebra", true);
        geometria = tema("Geometria", true);
        combinatoria = tema("Combinatória", true);
        temaInativo = tema("Tema antigo", false);
        facil1 = questao("FACIL", 1, true, algebra);
        facil2 = questao("FACIL", 1, true, algebra);
        facil3 = questao("FACIL", 1, true, algebra);
        facilAlgebraEGeometria = questao("FACIL", 1, true, algebra, geometria);
        facilGeometria = questao("FACIL", 1, true, geometria);
        questao("MEDIA", 1, true, algebra);
        questao("FACIL", 1, false, algebra);
        questao("FACIL", 2, true, algebra);
        questao("FACIL", 1, true, temaInativo);
    }

    long conta(String login, String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Conta do T08', ?, ?, 'hash-teste', false) RETURNING id
            """, Long.class, login, perfil);
    }

    long edicao(int anoEdicao, String inicio, String fim) {
        return banco.queryForObject("INSERT INTO edicao (ano, data_inicio, data_fim) VALUES (?, ?::date, ?::date) RETURNING id",
            Long.class, anoEdicao, inicio, fim);
    }

    long matricular(long usuario, long edicaoId) {
        return banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada)
            VALUES (?, ?, '2026-03-01') RETURNING id
            """, Long.class, usuario, edicaoId);
    }

    long tema(String nome, boolean ativo) {
        return banco.queryForObject("""
            INSERT INTO tema (nome, ativo, criado_por_id, atualizado_por_id) VALUES (?, ?, ?, ?) RETURNING id
            """, Long.class, nome + " " + UUID.randomUUID(), ativo, monitorId, monitorId);
    }

    long questao(String dificuldade, int fase, boolean ativa, long... temas) {
        long arquivo = banco.queryForObject("""
            INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
            VALUES (?, 'questao.png', 'image/png', 1) RETURNING id
            """, Long.class, "questoes/t08-" + UUID.randomUUID() + ".png");
        long id = banco.queryForObject("""
            INSERT INTO questao (ano, fase, numero_original, arquivo_id, gabarito, dificuldade, ativo, criado_por_id, atualizado_por_id)
            VALUES (?, ?, ?, ?, 'A', ?, ?, ?, ?) RETURNING id
            """, Long.class, ThreadLocalRandom.current().nextInt(1000, 10000), fase,
            ThreadLocalRandom.current().nextInt(1, 32768), arquivo, dificuldade, ativa, monitorId, monitorId);
        for (long tema : temas) {
            banco.update("INSERT INTO questao_tema (questao_id, tema_id) VALUES (?, ?)", id, tema);
        }
        arquivos.add(arquivo);
        questoes.add(id);
        return id;
    }

    static GeracaoSimulado.Pedido pedido(List<Long> temas, Dificuldade dificuldade, Integer quantidade) {
        return new GeracaoSimulado.Pedido(temas, dificuldade, quantidade);
    }

    List<Long> questoesDo(long simulado) {
        return banco.queryForList("SELECT questao_id FROM atividade_questao WHERE atividade_id = ? ORDER BY ordem",
            Long.class, simulado);
    }

    int simuladosDoAluno() {
        return banco.queryForObject("SELECT count(*) FROM atividade WHERE participacao_destinataria_id = ?",
            Integer.class, participacao);
    }

    void assertRecusa(String mensagem, GeracaoSimulado.Pedido pedido) {
        var erro = assertThrows(IllegalArgumentException.class, () -> geracao.gerar(aluno, pedido));
        assertEquals(mensagem, erro.getMessage());
    }

    @AfterEach
    void limparEnsaioConcorrente() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) return;
        banco.update("""
            DELETE FROM atividade_questao WHERE atividade_id IN
                (SELECT id FROM atividade WHERE participacao_destinataria_id = ?)
            """, participacao);
        banco.update("DELETE FROM atividade WHERE participacao_destinataria_id = ?", participacao);
        questoes.forEach(id -> banco.update("DELETE FROM questao_tema WHERE questao_id = ?", id));
        questoes.forEach(id -> banco.update("DELETE FROM questao WHERE id = ?", id));
        arquivos.forEach(id -> banco.update("DELETE FROM arquivo WHERE id = ?", id));
        banco.update("DELETE FROM tema WHERE id IN (?, ?, ?, ?)", algebra, geometria, combinatoria, temaInativo);
        banco.update("DELETE FROM participacao_aluno WHERE edicao_id = ?", edicao);
        banco.update("DELETE FROM edicao WHERE id = ?", edicao);
        banco.update("DELETE FROM usuario WHERE id IN (?, ?)", alunoId, monitorId);
    }

    @Test
    void geraSimuladoComAsQuestoesElegiveisSemRepeticao() {
        long id = geracao.gerar(aluno, pedido(List.of(algebra, geometria), FACIL, 5));
        List<Long> escolhidas = questoesDo(id);
        assertEquals(5, escolhidas.size());
        assertEquals(Set.of(facil1, facil2, facil3, facilAlgebraEGeometria, facilGeometria), Set.copyOf(escolhidas));
        assertEquals(List.of(1, 2, 3, 4, 5), banco.queryForList(
            "SELECT ordem FROM atividade_questao WHERE atividade_id = ? ORDER BY ordem", Integer.class, id));

        var linha = banco.queryForMap("""
            SELECT tipo, estado, edicao_id, participacao_destinataria_id, criado_por_id, titulo, descricao
            FROM atividade WHERE id = ?
            """, id);
        assertEquals("SIMULADO", linha.get("tipo"));
        assertEquals("PUBLICADA", linha.get("estado"));
        assertEquals(edicao, linha.get("edicao_id"));
        assertEquals(participacao, linha.get("participacao_destinataria_id"));
        assertEquals(alunoId, linha.get("criado_por_id"));
        String titulo = (String) linha.get("titulo");
        assertTrue(titulo.startsWith("Simulado de Álgebra "), titulo);
        assertTrue(titulo.contains(" e Geometria "), titulo);
        assertTrue(((String) linha.get("descricao")).startsWith("Dificuldade: Fácil. Temas: Álgebra "));
        assertEquals(AGORA.toInstant(), banco.queryForObject(
            "SELECT criado_em FROM atividade WHERE id = ?", OffsetDateTime.class, id).toInstant());
    }

    @Test
    void usaSoQuestoesAtivasDaPrimeiraFaseNaDificuldadeEscolhida() {
        assertEquals(List.of(facil1, facil2, facil3, facilAlgebraEGeometria),
            vinculos.questoesElegiveis(Set.of(algebra), FACIL));
        long id = geracao.gerar(aluno, pedido(List.of(algebra), FACIL, 4));
        assertEquals(Set.of(facil1, facil2, facil3, facilAlgebraEGeometria), Set.copyOf(questoesDo(id)));
    }

    @Test
    void acervoInsuficienteBarraAGeracaoSemCriarSimulado() {
        var poucas = assertThrows(GeracaoSimulado.AcervoInsuficiente.class,
            () -> geracao.gerar(aluno, pedido(List.of(algebra), FACIL, 5)));
        assertEquals(4, poucas.disponiveis());
        assertEquals("O acervo tem só 4 questões para esses temas e essa dificuldade. Escolha até 4 ou mude os filtros.",
            poucas.getMessage());
        var nenhuma = assertThrows(GeracaoSimulado.AcervoInsuficiente.class,
            () -> geracao.gerar(aluno, pedido(List.of(combinatoria), FACIL, 1)));
        assertEquals(0, nenhuma.disponiveis());
        assertEquals("Não há questões no acervo para esses temas e essa dificuldade.", nenhuma.getMessage());
        assertEquals(0, simuladosDoAluno());
    }

    @Test
    void aceitaDeUmAVinteQuestoes() {
        assertEquals(1, questoesDo(geracao.gerar(aluno, pedido(List.of(algebra), FACIL, 1))).size());
        for (int i = 0; i < 16; i++) questao("FACIL", 1, true, algebra);
        assertEquals(20, Set.copyOf(questoesDo(geracao.gerar(aluno, pedido(List.of(algebra), FACIL, 20)))).size());
    }

    @Test
    void quantidadeForaDeUmAVinteEBarrada() {
        for (Integer quantidade : Arrays.asList(null, 0, 21)) {
            assertRecusa("Escolha de 1 a 20 questões.", pedido(List.of(algebra), FACIL, quantidade));
        }
        assertEquals(0, simuladosDoAluno());
    }

    @Test
    void exigeAoMenosUmTemaAtivoEUmaDificuldade() {
        assertRecusa("Escolha pelo menos um tema.", pedido(List.of(), FACIL, 1));
        assertRecusa("Escolha pelo menos um tema.", pedido(null, FACIL, 1));
        assertRecusa("Escolha apenas temas ativos do acervo.", pedido(List.of(temaInativo), FACIL, 1));
        assertRecusa("Escolha apenas temas ativos do acervo.", pedido(List.of(algebra, Long.MAX_VALUE), FACIL, 1));
        assertRecusa("Escolha apenas temas ativos do acervo.", pedido(Arrays.asList(algebra, null), FACIL, 1));
        assertRecusa("Escolha a dificuldade.", pedido(List.of(algebra), null, 1));
        assertEquals(0, simuladosDoAluno());
    }

    @Test
    void semMatriculaAtivaDeAlunoNaoGera() {
        var pedido = pedido(List.of(algebra), FACIL, 1);
        assertThrows(AccessDeniedException.class, () -> geracao.gerar(monitor, pedido));
        banco.update("UPDATE usuario SET deve_trocar_senha = true WHERE id = ?", alunoId);
        assertThrows(AccessDeniedException.class, () -> geracao.gerar(aluno, pedido));
        banco.update("UPDATE usuario SET deve_trocar_senha = false WHERE id = ?", alunoId);
        banco.update("UPDATE participacao_aluno SET ativo = false WHERE id = ?", participacao);
        assertThrows(AccessDeniedException.class, () -> geracao.gerar(aluno, pedido));
        assertEquals(0, simuladosDoAluno());
    }

    @Test
    void respeitaOPrimeiroEOUltimoDiaDaEdicao() {
        var pedido = pedido(List.of(algebra), FACIL, 1);
        banco.update("UPDATE edicao SET data_fim = '2026-11-29' WHERE id = ?", edicao);
        geracao.gerar(aluno, pedido);
        banco.update("UPDATE edicao SET data_fim = '2026-11-28' WHERE id = ?", edicao);
        assertThrows(AccessDeniedException.class, () -> geracao.gerar(aluno, pedido));
        banco.update("UPDATE edicao SET data_inicio = '2026-11-29', data_fim = NULL WHERE id = ?", edicao);
        geracao.gerar(aluno, pedido);
        banco.update("UPDATE edicao SET data_inicio = '2026-11-30' WHERE id = ?", edicao);
        assertThrows(AccessDeniedException.class, () -> geracao.gerar(aluno, pedido));
        assertEquals(2, simuladosDoAluno());
    }

    @Test
    void simuladoFicaNaMatriculaDaEdicaoVigente() {
        long anterior = edicao(ano + 1000, "2025-03-01", "2025-12-15");
        long participacaoAnterior = matricular(alunoId, anterior);
        long id = geracao.gerar(aluno, pedido(List.of(algebra), FACIL, 2));
        var linha = banco.queryForMap("SELECT edicao_id, participacao_destinataria_id FROM atividade WHERE id = ?", id);
        assertEquals(edicao, linha.get("edicao_id"));
        assertEquals(participacao, linha.get("participacao_destinataria_id"));
        assertEquals(0, banco.queryForObject(
            "SELECT count(*) FROM atividade WHERE participacao_destinataria_id = ?", Integer.class, participacaoAnterior));
    }

    @Test
    void tituloListaOsTemasDentroDoLimiteDaColuna() {
        assertEquals("Simulado de Álgebra", GeracaoSimulado.titulo(List.of("Álgebra")));
        assertEquals("Simulado de Álgebra, Geometria e Probabilidade",
            GeracaoSimulado.titulo(List.of("Álgebra", "Geometria", "Probabilidade")));
        String longo = GeracaoSimulado.titulo(Collections.nCopies(6, "Tema com um nome bem comprido 😀"));
        assertEquals(150, longo.codePointCount(0, longo.length()));
        assertTrue(longo.endsWith("…"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void pedidosSimultaneosGeramDoisSimuladosCompletos() throws Exception {
        CountDownLatch largada = new CountDownLatch(1);
        long primeiro;
        long segundo;
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Long> gerar = () -> {
                assertTrue(largada.await(10, TimeUnit.SECONDS));
                return geracao.gerar(aluno, pedido(List.of(algebra, geometria), FACIL, 5));
            };
            var a = executor.submit(gerar);
            var b = executor.submit(gerar);
            largada.countDown();
            primeiro = a.get(15, TimeUnit.SECONDS);
            segundo = b.get(15, TimeUnit.SECONDS);
        }
        assertNotEquals(primeiro, segundo);
        assertEquals(5, Set.copyOf(questoesDo(primeiro)).size());
        assertEquals(5, Set.copyOf(questoesDo(segundo)).size());
        assertEquals(2, simuladosDoAluno());
    }
}
