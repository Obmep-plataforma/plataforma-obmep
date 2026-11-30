package io.github.obmepplataforma.estudo;

import static org.junit.jupiter.api.Assertions.*;
import java.time.*;
import java.util.UUID;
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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import jakarta.persistence.EntityManager;

@SpringBootTest
@Transactional
@Import(PlanejamentoTests.Tempo.class)
class PlanejamentoTests {
    static final LocalDate SEGUNDA = LocalDate.of(2026, 11, 23);
    static final OffsetDateTime AGORA = OffsetDateTime.parse("2026-11-28T23:30:00-03:00");

    @TestConfiguration
    static class Tempo {
        @Bean @Primary @Qualifier("relogioEstudo")
        Clock tempoDeTeste() { return Clock.fixed(AGORA.toInstant(), Semana.FUSO); }
    }

    @Autowired Planejamento planejamento;
    @Autowired JdbcTemplate banco;
    @Autowired EntityManager jpa;
    String aluno = "plano-" + UUID.randomUUID();
    String outro = "outro-" + UUID.randomUUID();
    long usuario;
    long participacao;
    long edicao;
    long tema;

    @BeforeEach
    void preparar() {
        usuario = conta(aluno);
        long outroId = conta(outro);
        edicao = banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-03-01') RETURNING id",
            Long.class, 6000 + (int) (Math.random() * 2000));
        participacao = matricular(usuario, edicao);
        matricular(outroId, edicao);
        tema = banco.queryForObject("INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?) RETURNING id",
            Long.class, "Tema " + UUID.randomUUID(), usuario, usuario);
    }

    long conta(String login) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Aluno teste', ?, 'ALUNO', 'hash-teste', false) RETURNING id
            """, Long.class, login);
    }

    long matricular(long usuarioId, long edicaoId) {
        return banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada)
            VALUES (?, ?, '2026-03-01') RETURNING id
            """, Long.class, usuarioId, edicaoId);
    }

    void reabrir() { jpa.flush(); jpa.clear(); }

    @AfterEach
    void limparEnsaioConcorrente() {
        if (TransactionSynchronizationManager.isActualTransactionActive()) return;
        banco.update("DELETE FROM item_plano WHERE plano_semanal_id IN (SELECT id FROM plano_semanal WHERE participacao_aluno_id = ?)", participacao);
        banco.update("DELETE FROM plano_semanal WHERE participacao_aluno_id = ?", participacao);
        banco.update("DELETE FROM tema WHERE id = ?", tema);
        banco.update("DELETE FROM participacao_aluno WHERE edicao_id = ?", edicao);
        banco.update("DELETE FROM edicao WHERE id = ?", edicao);
        banco.update("DELETE FROM usuario WHERE login IN (?, ?)", aluno, outro);
    }

    Planejamento.Item primeiroItem(String login) {
        return planejamento.consultar(login, SEGUNDA).dias().stream().flatMap(d -> d.itens().stream()).findFirst().orElseThrow();
    }

    @Test
    void semanaVaziaNaoCriaRegistroAoConsultar() {
        var visao = planejamento.consultar(aluno, SEGUNDA.plusDays(6));
        assertEquals(SEGUNDA, visao.inicio());
        assertEquals(7, visao.dias().size());
        assertTrue(visao.matriculado());
        assertTrue(visao.editavel());
        assertEquals(0, visao.total());
        assertEquals(0, banco.queryForObject("SELECT count(*) FROM plano_semanal WHERE participacao_aluno_id = ?", Integer.class, participacao));
    }

    @Test
    void persisteTextoLivreETemaNoDomingoEMantemUmPlanoPorSemana() {
        planejamento.adicionar(aluno, SEGUNDA, SEGUNDA, "  Revisar frações  ", null);
        planejamento.adicionar(aluno, SEGUNDA, SEGUNDA.plusDays(6), "Resolver questões", tema);
        reabrir();
        var visao = planejamento.consultar(aluno, SEGUNDA);
        assertEquals(2, visao.total());
        assertEquals(2, visao.pendentes());
        assertEquals("Revisar frações", visao.dias().getFirst().itens().getFirst().descricao());
        assertNull(visao.dias().getFirst().itens().getFirst().tema());
        assertNotNull(visao.dias().getLast().itens().getFirst().tema());
        assertEquals(1, banco.queryForObject("SELECT count(*) FROM plano_semanal WHERE participacao_aluno_id = ?", Integer.class, participacao));
    }

    @Test
    void marcarEDesmarcarSobreviveAReaberturaEPreservaInstanteEmReenvio() {
        planejamento.adicionar(aluno, SEGUNDA, SEGUNDA.plusDays(6), "Estudar domingo", null);
        reabrir();
        long id = primeiroItem(aluno).id();
        planejamento.definirConclusao(aluno, SEGUNDA, id, true);
        reabrir();
        assertEquals(AGORA.toInstant(), primeiroItem(aluno).concluidoEm().toInstant());
        assertNotEquals(primeiroItem(aluno).dia(), primeiroItem(aluno).concluidoEm().toLocalDate());
        planejamento.definirConclusao(aluno, SEGUNDA, id, true);
        reabrir();
        assertEquals(AGORA.toInstant(), primeiroItem(aluno).concluidoEm().toInstant());
        assertEquals(0, planejamento.consultar(aluno, SEGUNDA).pendentes());
        planejamento.definirConclusao(aluno, SEGUNDA, id, false);
        reabrir();
        assertNull(primeiroItem(aluno).concluidoEm());
        assertEquals(1, planejamento.consultar(aluno, SEGUNDA).pendentes());
    }

    @Test
    void outroAlunoNaoConsultaNemAlteraItemAlheio() {
        planejamento.adicionar(aluno, SEGUNDA, SEGUNDA, "Privado", null);
        planejamento.adicionar(outro, SEGUNDA, SEGUNDA, "Outro plano", null);
        reabrir();
        long id = primeiroItem(aluno).id();
        assertEquals("Outro plano", primeiroItem(outro).descricao());
        assertThrows(AccessDeniedException.class, () -> planejamento.definirConclusao(outro, SEGUNDA, id, true));
    }

    @Test
    void semanaPassadaPermaneceVisivelMasNaoAceitaAlteracoes() {
        long plano = banco.queryForObject("INSERT INTO plano_semanal (participacao_aluno_id, inicio_semana) VALUES (?, ?) RETURNING id",
            Long.class, participacao, SEGUNDA.minusWeeks(1));
        long id = banco.queryForObject("INSERT INTO item_plano (plano_semanal_id, descricao, data_planejada) VALUES (?, 'Histórico', ?) RETURNING id",
            Long.class, plano, SEGUNDA.minusWeeks(1));
        assertFalse(planejamento.consultar(aluno, SEGUNDA.minusWeeks(1)).editavel());
        assertEquals(1, planejamento.consultar(aluno, SEGUNDA.minusWeeks(1)).total());
        assertThrows(IllegalArgumentException.class,
            () -> planejamento.adicionar(aluno, SEGUNDA.minusWeeks(1), SEGUNDA.minusWeeks(1), "Não", null));
        assertThrows(IllegalArgumentException.class,
            () -> planejamento.definirConclusao(aluno, SEGUNDA.minusWeeks(1), id, true));
    }

    @Test
    void rejeitaDatasTextoInvalidoETemaInativoOuInexistente() {
        assertThrows(IllegalArgumentException.class, () -> planejamento.adicionar(aluno, SEGUNDA, SEGUNDA.plusWeeks(1), "Fora", null));
        assertThrows(IllegalArgumentException.class, () -> planejamento.adicionar(aluno, SEGUNDA, SEGUNDA, " ", null));
        assertThrows(IllegalArgumentException.class, () -> planejamento.adicionar(aluno, SEGUNDA, SEGUNDA, "x".repeat(256), null));
        assertThrows(IllegalArgumentException.class, () -> planejamento.adicionar(aluno, SEGUNDA, SEGUNDA, "Inválido", Long.MAX_VALUE));
        banco.update("UPDATE tema SET ativo = false WHERE id = ?", tema);
        assertThrows(IllegalArgumentException.class, () -> planejamento.adicionar(aluno, SEGUNDA, SEGUNDA, "Inativo", tema));
    }

    @Test
    void temaInativadoPreservaDescricaoDoItemHistorico() {
        planejamento.adicionar(aluno, SEGUNDA, SEGUNDA, "Com tema", tema);
        reabrir();
        banco.update("UPDATE tema SET ativo = false WHERE id = ?", tema);
        assertNotNull(primeiroItem(aluno).tema());
        assertTrue(planejamento.consultar(aluno, SEGUNDA).temas().stream().noneMatch(t -> t.id().equals(tema)));
    }

    @Test
    void semMatriculaAtivaNaoAlteraPlano() {
        banco.update("UPDATE participacao_aluno SET ativo = false WHERE id = ?", participacao);
        assertFalse(planejamento.consultar(aluno, SEGUNDA).matriculado());
        assertThrows(AccessDeniedException.class, () -> planejamento.adicionar(aluno, SEGUNDA, SEGUNDA, "Sem vínculo", null));
    }

    @Test
    void novaEdicaoNaoReutilizaPlanoAnterior() {
        planejamento.adicionar(aluno, SEGUNDA, SEGUNDA, "Edição anterior", null);
        planejamento.definirMeta(aluno, SEGUNDA, 5);
        reabrir();
        assertEquals(5, planejamento.consultar(aluno, SEGUNDA).metaItens());
        assertNull(planejamento.consultar(outro, SEGUNDA).metaItens());
        int ano = banco.queryForObject("SELECT ano FROM edicao WHERE id = ?", Integer.class, edicao);
        long proxima = banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-03-01') RETURNING id", Long.class, ano + 1);
        matricular(usuario, proxima);
        assertEquals(0, planejamento.consultar(aluno, SEGUNDA).total());
        assertNull(planejamento.consultar(aluno, SEGUNDA).metaItens());
        assertEquals(1, banco.queryForObject("SELECT count(*) FROM plano_semanal WHERE participacao_aluno_id = ?", Integer.class, participacao));
    }

    @Test
    void edicaoFuturaOuEncerradaNaoEEscolhidaComoParticipacaoAtual() {
        planejamento.adicionar(aluno, SEGUNDA, SEGUNDA, "Edição vigente", null);
        reabrir();
        int ano = banco.queryForObject("SELECT ano FROM edicao WHERE id = ?", Integer.class, edicao);
        long futura = banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-12-01') RETURNING id", Long.class, ano + 1);
        matricular(usuario, futura);
        assertEquals(1, planejamento.consultar(aluno, SEGUNDA).total());
        banco.update("UPDATE edicao SET data_fim = '2026-11-28' WHERE id = ?", edicao);
        assertTrue(planejamento.consultar(aluno, SEGUNDA).matriculado());
        banco.update("UPDATE edicao SET data_fim = '2026-11-27' WHERE id = ?", edicao);
        assertFalse(planejamento.consultar(aluno, SEGUNDA).matriculado());
        assertThrows(AccessDeniedException.class, () -> planejamento.adicionar(aluno, SEGUNDA, SEGUNDA, "Encerrada", null));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void criacoesSimultaneasMantemUmPlanoComOsDoisItensEAMeta() throws Exception {
        CountDownLatch largada = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(3)) {
            Callable<Void> adicionar = () -> {
                assertTrue(largada.await(10, TimeUnit.SECONDS));
                planejamento.adicionar(aluno, SEGUNDA, SEGUNDA, "Estudo simultâneo", null);
                return null;
            };
            var primeira = executor.submit(adicionar);
            var segunda = executor.submit(adicionar);
            var meta = executor.submit(() -> {
                assertTrue(largada.await(10, TimeUnit.SECONDS));
                planejamento.definirMeta(aluno, SEGUNDA, 3);
                return null;
            });
            largada.countDown();
            primeira.get(15, TimeUnit.SECONDS);
            segunda.get(15, TimeUnit.SECONDS);
            meta.get(15, TimeUnit.SECONDS);
        }
        assertEquals(1, banco.queryForObject("SELECT count(*) FROM plano_semanal WHERE participacao_aluno_id = ?", Integer.class, participacao));
        assertEquals(2, planejamento.consultar(aluno, SEGUNDA).total());
        assertEquals(3, planejamento.consultar(aluno, SEGUNDA).metaItens());
    }
}
