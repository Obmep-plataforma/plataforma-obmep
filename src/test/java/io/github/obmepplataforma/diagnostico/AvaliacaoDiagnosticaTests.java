package io.github.obmepplataforma.diagnostico;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
@Import(AvaliacaoDiagnosticaTests.Tempo.class)
class AvaliacaoDiagnosticaTests {
    static final OffsetDateTime AGORA = OffsetDateTime.parse("2026-11-29T14:30:00-03:00");

    @TestConfiguration
    static class Tempo {
        @Bean @Primary @Qualifier("relogioDiagnostico")
        Clock tempoDeTeste() { return Clock.fixed(AGORA.toInstant(), CalendarioDiagnostico.FUSO); }
    }

    @Autowired AvaliacaoDiagnostica avaliacao;
    @Autowired JdbcTemplate banco;
    @Autowired EntityManager jpa;

    String aluno = "diagnostico-" + UUID.randomUUID();
    String outroAluno = "diagnostico-outro-" + UUID.randomUUID();
    long alunoId;
    long autorId;
    long edicao;
    long participacao;
    long algebra;
    long geometria;
    long combinatoria;

    @BeforeEach
    void preparar() {
        alunoId = conta(aluno, "ALUNO");
        autorId = conta("autor-diagnostico-" + UUID.randomUUID(), "MONITOR");
        edicao = edicao(ThreadLocalRandom.current().nextInt(31000, 32000));
        participacao = matricular(alunoId, edicao);
        algebra = temaComAmostra("Álgebra");
        geometria = temaComAmostra("Geometria");
        combinatoria = temaComAmostra("Combinatória");
    }

    long conta(String login, String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Conta do diagnóstico', ?, ?, 'hash-teste', false) RETURNING id
            """, Long.class, login, perfil);
    }

    long edicao(int ano) {
        return banco.queryForObject("""
            INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-03-01') RETURNING id
            """, Long.class, ano);
    }

    long matricular(long usuario, long edicaoId) {
        return banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada)
            VALUES (?, ?, '2026-03-01') RETURNING id
            """, Long.class, usuario, edicaoId);
    }

    long temaComAmostra(String nome) {
        long tema = banco.queryForObject("""
            INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?) RETURNING id
            """, Long.class, nome + " " + UUID.randomUUID(), autorId, autorId);
        long arquivo = banco.queryForObject("""
            INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
            VALUES (?, 'amostra.png', 'image/png', 1) RETURNING id
            """, Long.class, "questoes/diagnostico-" + UUID.randomUUID() + ".png");
        long questao = banco.queryForObject("""
            INSERT INTO questao
              (ano, fase, numero_original, arquivo_id, gabarito, dificuldade, criado_por_id, atualizado_por_id)
            VALUES (?, 1, ?, ?, 'A', 'MEDIA', ?, ?) RETURNING id
            """, Long.class, ThreadLocalRandom.current().nextInt(7000, 8000),
            ThreadLocalRandom.current().nextInt(1, 32000), arquivo, autorId, autorId);
        banco.update("INSERT INTO questao_tema (questao_id, tema_id) VALUES (?, ?)", questao, tema);
        banco.update("UPDATE tema SET questao_amostra_id = ? WHERE id = ?", questao, tema);
        return tema;
    }

    void reabrirPersistencia() {
        jpa.flush();
        jpa.clear();
    }

    @Test
    void iniciaUmaVezERegistraUmaAmostraPorTema() {
        var primeira = avaliacao.abrir(aluno, null);
        var segunda = avaliacao.abrir(aluno, null);

        assertEquals(AvaliacaoDiagnostica.Situacao.EM_ANDAMENTO, primeira.situacao());
        assertEquals(primeira.diagnosticoId(), segunda.diagnosticoId());
        assertEquals(3, primeira.total());
        assertEquals(0, primeira.respondidos());
        assertEquals(3, primeira.pendentes());
        assertEquals(1, banco.queryForObject(
            "SELECT count(*) FROM diagnostico WHERE participacao_aluno_id = ?", Integer.class, participacao));
        assertEquals(3, banco.queryForObject(
            "SELECT count(*) FROM item_diagnostico WHERE diagnostico_id = ?", Integer.class, primeira.diagnosticoId()));
    }

    @Test
    void pularMantemTemaPendenteEAvancaParaOutraAmostra() {
        var visao = avaliacao.abrir(aluno, null);
        long itemAtual = visao.atual().id();

        Long proximoTema = avaliacao.pular(aluno, itemAtual);

        assertNotNull(proximoTema);
        assertNotEquals(visao.atual().temaId(), proximoTema);
        assertNull(banco.queryForObject(
            "SELECT resposta FROM item_diagnostico WHERE id = ?", String.class, itemAtual));
        assertEquals(3, avaliacao.resumo(aluno).pendentes());
    }

    @Test
    void exigeTodasAsRespostasEDevolveRecomendacoesNaOrdemDePrioridade() {
        var itens = avaliacao.abrir(aluno, null).itens();
        avaliacao.responder(aluno, itens.get(0).id(), RespostaDiagnostico.DOMINADO);
        var pendencia = assertThrows(IllegalArgumentException.class, () -> avaliacao.concluir(aluno));
        assertEquals("Responda os temas pendentes antes de concluir o diagnóstico.", pendencia.getMessage());

        avaliacao.responder(aluno, itens.get(1).id(), RespostaDiagnostico.EM_ESTUDO);
        avaliacao.responder(aluno, itens.get(2).id(), RespostaDiagnostico.NAO_ESTUDADO);
        avaliacao.concluir(aluno);
        reabrirPersistencia();

        var resultado = avaliacao.resultado(aluno);
        assertEquals(List.of(RespostaDiagnostico.NAO_ESTUDADO, RespostaDiagnostico.EM_ESTUDO,
            RespostaDiagnostico.DOMINADO), resultado.recomendacoes().stream()
            .map(AvaliacaoDiagnostica.Recomendacao::resposta).toList());
        assertEquals(AvaliacaoDiagnostica.Situacao.CONCLUIDO, avaliacao.resumo(aluno).situacao());
        assertFalse(avaliacao.precisaResponder(aluno));
        assertEquals(AGORA.toInstant(), banco.queryForObject(
            "SELECT concluido_em FROM diagnostico WHERE id = ?", OffsetDateTime.class,
            resultado.diagnosticoId()).toInstant());
    }

    @Test
    void reaplicacaoIncompletaPreservaResultadoVigenteEReaproveitaTentativaAberta() {
        var primeira = avaliacao.abrir(aluno, null);
        concluirCom(primeira, RespostaDiagnostico.DOMINADO);
        var resultadoAnterior = avaliacao.resultado(aluno);

        avaliacao.refazer(aluno, resultadoAnterior.diagnosticoId());
        var nova = avaliacao.abrir(aluno, null);
        assertNotEquals(primeira.diagnosticoId(), nova.diagnosticoId());
        assertEquals(0, nova.respondidos());
        avaliacao.responder(aluno, nova.atual().id(), RespostaDiagnostico.NAO_ESTUDADO);
        avaliacao.refazer(aluno, resultadoAnterior.diagnosticoId());
        reabrirPersistencia();

        var retomada = avaliacao.abrir(aluno, null);
        assertEquals(nova.diagnosticoId(), retomada.diagnosticoId());
        assertEquals(1, retomada.respondidos());
        assertEquals(1, banco.queryForObject("""
            SELECT count(*) FROM diagnostico WHERE participacao_aluno_id = ? AND estado = 'EM_ANDAMENTO'
            """, Integer.class, participacao));
        var vigente = avaliacao.resultado(aluno);
        assertEquals(resultadoAnterior.diagnosticoId(), vigente.diagnosticoId());
        assertEquals(resultadoAnterior.recomendacoes(), vigente.recomendacoes());
        assertTrue(vigente.reaplicacaoAberta());
        assertEquals(resultadoAnterior.recomendacoes(), avaliacao.resumo(aluno).recomendacoes());
        assertEquals(AvaliacaoDiagnostica.Situacao.CONCLUIDO, avaliacao.resumo(aluno).situacao());
        assertFalse(avaliacao.precisaResponder(aluno));
    }

    @Test
    void segundaConclusaoAtualizaResultadoEPreservaRespostasAnteriores() {
        var primeira = avaliacao.abrir(aluno, null);
        concluirCom(primeira, RespostaDiagnostico.DOMINADO);

        avaliacao.refazer(aluno, primeira.diagnosticoId());
        var segunda = avaliacao.abrir(aluno, null);
        concluirCom(segunda, RespostaDiagnostico.NAO_ESTUDADO);
        reabrirPersistencia();

        var resultado = avaliacao.resultado(aluno);
        assertEquals(segunda.diagnosticoId(), resultado.diagnosticoId());
        assertFalse(resultado.reaplicacaoAberta());
        assertTrue(resultado.recomendacoes().stream()
            .allMatch(item -> item.resposta() == RespostaDiagnostico.NAO_ESTUDADO));
        assertEquals(2, banco.queryForObject("""
            SELECT count(*) FROM diagnostico WHERE participacao_aluno_id = ? AND estado = 'CONCLUIDO'
            """, Integer.class, participacao));
        assertEquals(primeira.total(), banco.queryForObject("""
            SELECT count(*) FROM item_diagnostico WHERE diagnostico_id = ? AND resposta = 'DOMINADO'
            """, Long.class, primeira.diagnosticoId()));
        assertThrows(NoSuchElementException.class, () -> avaliacao.refazer(aluno, primeira.diagnosticoId()));
    }

    private void concluirCom(AvaliacaoDiagnostica.Visao visao, RespostaDiagnostico resposta) {
        visao.itens().forEach(item -> avaliacao.responder(aluno, item.id(), resposta));
        avaliacao.concluir(aluno);
    }

    @Test
    void incluiNovoTemaElegivelEnquantoDiagnosticoAindaEstaAberto() {
        var aberto = avaliacao.abrir(aluno, null);
        temaComAmostra("Teoria dos números");

        reabrirPersistencia();
        var atualizado = avaliacao.abrir(aluno, null);

        assertEquals(aberto.diagnosticoId(), atualizado.diagnosticoId());
        assertEquals(4, atualizado.total());
        assertEquals(4, banco.queryForObject(
            "SELECT count(*) FROM item_diagnostico WHERE diagnostico_id = ?", Integer.class,
            aberto.diagnosticoId()));
    }

    @Test
    void alunoNaoRespondeItemDeOutroDiagnostico() {
        long outroId = conta(outroAluno, "ALUNO");
        matricular(outroId, edicao);
        long itemDoPrimeiro = avaliacao.abrir(aluno, null).atual().id();
        avaliacao.abrir(outroAluno, null);

        assertThrows(AccessDeniedException.class,
            () -> avaliacao.responder(outroAluno, itemDoPrimeiro, RespostaDiagnostico.DOMINADO));
    }

    @Test
    void novaEdicaoCriaOutroDiagnosticoSemApagarHistorico() {
        var primeiro = avaliacao.abrir(aluno, null);
        primeiro.itens().forEach(item ->
            avaliacao.responder(aluno, item.id(), RespostaDiagnostico.DOMINADO));
        avaliacao.concluir(aluno);

        int anoAtual = banco.queryForObject("SELECT ano FROM edicao WHERE id = ?", Integer.class, edicao);
        long novaEdicao = edicao(anoAtual + 1);
        long novaParticipacao = matricular(alunoId, novaEdicao);
        reabrirPersistencia();
        assertThrows(NoSuchElementException.class, () -> avaliacao.refazer(aluno, primeiro.diagnosticoId()));
        var segundo = avaliacao.abrir(aluno, null);

        assertNotEquals(primeiro.diagnosticoId(), segundo.diagnosticoId());
        assertEquals(novaParticipacao, banco.queryForObject(
            "SELECT participacao_aluno_id FROM diagnostico WHERE id = ?", Long.class, segundo.diagnosticoId()));
        assertEquals(2, banco.queryForObject("""
            SELECT count(*) FROM diagnostico d JOIN participacao_aluno p ON p.id = d.participacao_aluno_id
            WHERE p.usuario_id = ?
            """, Integer.class, alunoId));
    }

    @Test
    void semAmostraConfiguradaMantemDiagnosticoIndisponivel() {
        banco.update("UPDATE tema SET questao_amostra_id = NULL WHERE id IN (?, ?, ?)",
            algebra, geometria, combinatoria);

        var visao = avaliacao.abrir(aluno, null);

        assertEquals(AvaliacaoDiagnostica.Situacao.INDISPONIVEL, visao.situacao());
        assertFalse(avaliacao.precisaResponder(aluno));
        assertEquals(0, banco.queryForObject(
            "SELECT count(*) FROM diagnostico WHERE participacao_aluno_id = ?", Integer.class, participacao));
    }
}
