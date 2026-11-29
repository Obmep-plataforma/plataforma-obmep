package io.github.obmepplataforma.simulado;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Confere a V09 e o mapeamento JPA de tentativa e resposta conforme o dicionário de dados. */
@SpringBootTest
@Transactional
class PersistenciaTentativasTests {
    static final OffsetDateTime INICIO = OffsetDateTime.parse("2026-11-29T10:00:00-03:00");
    @Autowired JdbcTemplate banco;
    @Autowired Tentativas tentativas;
    @Autowired Atividades atividades;
    @Autowired EntityManager jpa;
    long aluno;
    long participacao;
    long simulado;
    long primeira;
    long segunda;

    @BeforeEach
    void preparar() {
        aluno = conta("ALUNO");
        long monitor = conta("MONITOR");
        long edicao = banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-03-01') RETURNING id",
            Long.class, ThreadLocalRandom.current().nextInt(24000, 25000));
        participacao = banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) VALUES (?, ?, '2026-03-01') RETURNING id
            """, Long.class, aluno, edicao);
        simulado = banco.queryForObject("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id, participacao_destinataria_id, titulo, estado)
            VALUES ('SIMULADO', ?, ?, ?, ?, 'Simulado da V09', 'PUBLICADA') RETURNING id
            """, Long.class, edicao, aluno, aluno, participacao);
        primeira = composicao(questao(monitor), 1);
        segunda = composicao(questao(monitor), 2);
    }

    long conta(String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Conta da V09', ?, ?, 'hash-teste', false) RETURNING id
            """, Long.class, "v09-" + UUID.randomUUID(), perfil);
    }

    long questao(long autor) {
        long arquivo = banco.queryForObject("""
            INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
            VALUES (?, 'questao.png', 'image/png', 1) RETURNING id
            """, Long.class, "questoes/v09-" + UUID.randomUUID() + ".png");
        return banco.queryForObject("""
            INSERT INTO questao (ano, fase, numero_original, arquivo_id, gabarito, dificuldade, criado_por_id, atualizado_por_id)
            VALUES (?, 1, ?, ?, 'A', 'FACIL', ?, ?) RETURNING id
            """, Long.class, ThreadLocalRandom.current().nextInt(1000, 10000),
            ThreadLocalRandom.current().nextInt(1, 32768), arquivo, autor, autor);
    }

    long composicao(long questao, int ordem) {
        return banco.queryForObject("""
            INSERT INTO atividade_questao (atividade_id, questao_id, ordem) VALUES (?, ?, ?) RETURNING id
            """, Long.class, simulado, questao, ordem);
    }

    long tentativa(int numero, String estado) {
        return banco.queryForObject("""
            INSERT INTO tentativa (atividade_id, participacao_aluno_id, numero, estado, concluida_em)
            VALUES (?, ?, ?, ?, CASE WHEN ? = 'CONCLUIDA' THEN CURRENT_TIMESTAMP END) RETURNING id
            """, Long.class, simulado, participacao, numero, estado, estado);
    }

    void responder(long tentativa, long atividadeQuestao, String alternativa) {
        banco.update("INSERT INTO resposta (tentativa_id, atividade_questao_id, alternativa) VALUES (?, ?, ?)",
            tentativa, atividadeQuestao, alternativa);
    }

    AtividadeQuestao questaoNaOrdem(long atividade, int ordem) {
        return atividades.findById(atividade).orElseThrow().questoes().stream()
            .filter(questao -> questao.ordem() == ordem).findFirst().orElseThrow();
    }

    void assertBarrado(String restricao, Executable insercao) {
        var erro = assertThrows(DataIntegrityViolationException.class, insercao);
        String mensagem = erro.getMostSpecificCause().getMessage();
        assertTrue(mensagem.contains(restricao), mensagem);
    }

    @Test
    void tentativaPersisteRespostasETrocaDeAlternativa() {
        Tentativa nova = Tentativa.iniciar(simulado, participacao, 1, INICIO);
        nova.marcar(questaoNaOrdem(simulado, 1), 'B', INICIO.plusMinutes(1));
        nova.marcar(questaoNaOrdem(simulado, 2), 'C', INICIO.plusMinutes(2));
        nova.marcar(questaoNaOrdem(simulado, 1), 'D', INICIO.plusMinutes(3));
        long id = tentativas.saveAndFlush(nova).id();
        jpa.clear();

        Tentativa salva = tentativas.findById(id).orElseThrow();
        assertEquals(Tentativa.Estado.EM_ANDAMENTO, salva.estado());
        assertEquals(1, salva.numero());
        assertEquals(0, salva.tempoAcumuladoSegundos());
        assertEquals(INICIO.toInstant(), salva.iniciadaEm().toInstant());
        assertEquals(INICIO.plusMinutes(3).toInstant(), salva.atualizadoEm().toInstant());
        assertEquals(2, salva.respostas().size());
        var trocada = salva.resposta(primeira).orElseThrow();
        assertEquals('D', trocada.alternativa());
        assertEquals(INICIO.plusMinutes(3).toInstant(), trocada.respondidaEm().toInstant());
        assertEquals('C', salva.resposta(segunda).orElseThrow().alternativa());
        assertNull(banco.queryForObject("SELECT concluida_em FROM tentativa WHERE id = ?", OffsetDateTime.class, id));
    }

    @Test
    void marcarExigeAlternativaDeAaE() {
        Tentativa nova = Tentativa.iniciar(simulado, participacao, 1, INICIO);
        var questao = questaoNaOrdem(simulado, 1);
        for (char invalida : new char[] {'F', 'a', ' '}) {
            assertThrows(IllegalArgumentException.class, () -> nova.marcar(questao, invalida, INICIO));
        }
        assertTrue(nova.respostas().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> Tentativa.iniciar(simulado, participacao, 0, INICIO));
    }

    @Test
    void concluirGravaADataUmaVezETravaAsRespostas() {
        Tentativa nova = Tentativa.iniciar(simulado, participacao, 1, INICIO);
        nova.marcar(questaoNaOrdem(simulado, 1), 'A', INICIO);
        nova.marcar(questaoNaOrdem(simulado, 2), 'B', INICIO);
        nova.concluir(2, INICIO.plusMinutes(5));
        nova.concluir(2, INICIO.plusMinutes(9));
        assertThrows(IllegalStateException.class,
            () -> nova.marcar(questaoNaOrdem(simulado, 1), 'C', INICIO.plusMinutes(10)));
        long id = tentativas.saveAndFlush(nova).id();
        jpa.clear();
        Tentativa salva = tentativas.findById(id).orElseThrow();
        assertEquals(Tentativa.Estado.CONCLUIDA, salva.estado());
        assertEquals(INICIO.plusMinutes(5).toInstant(), salva.concluidaEm().toInstant());
        assertEquals('A', salva.resposta(primeira).orElseThrow().alternativa());
    }

    @Test
    void concluirExigeTodasAsRespostas() {
        Tentativa nova = Tentativa.iniciar(simulado, participacao, 1, INICIO);
        nova.marcar(questaoNaOrdem(simulado, 1), 'A', INICIO);
        assertThrows(IllegalStateException.class, () -> nova.concluir(2, INICIO));
        assertEquals(Tentativa.Estado.EM_ANDAMENTO, nova.estado());
        assertNull(nova.concluidaEm());
    }

    @Test
    void marcarRecusaQuestaoDeOutraAtividade() {
        long outroSimulado = banco.queryForObject("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id, participacao_destinataria_id, titulo, estado)
            SELECT tipo, edicao_id, criado_por_id, atualizado_por_id, participacao_destinataria_id, 'Outro simulado', estado
            FROM atividade WHERE id = ? RETURNING id
            """, Long.class, simulado);
        banco.update("INSERT INTO atividade_questao (atividade_id, questao_id, ordem) SELECT ?, questao_id, 1 FROM atividade_questao WHERE id = ?",
            outroSimulado, primeira);
        Tentativa nova = Tentativa.iniciar(simulado, participacao, 1, INICIO);
        var erro = assertThrows(IllegalArgumentException.class,
            () -> nova.marcar(questaoNaOrdem(outroSimulado, 1), 'A', INICIO));
        assertEquals("A questão não pertence a esta atividade.", erro.getMessage());
        assertTrue(nova.respostas().isEmpty());
    }

    @Test
    void insercaoDiretaSegueOsPadroesDoDicionario() {
        long id = banco.queryForObject("""
            INSERT INTO tentativa (atividade_id, participacao_aluno_id, numero) VALUES (?, ?, 1) RETURNING id
            """, Long.class, simulado, participacao);
        var linha = banco.queryForMap("SELECT estado, tempo_acumulado_segundos, iniciada_em FROM tentativa WHERE id = ?", id);
        assertEquals("EM_ANDAMENTO", linha.get("estado"));
        assertEquals(0, linha.get("tempo_acumulado_segundos"));
        assertNotNull(linha.get("iniciada_em"));
    }

    @Test
    void segundaTentativaEmAndamentoNoMesmoSimuladoEBarrada() {
        tentativa(1, "EM_ANDAMENTO");
        assertBarrado("uq_tentativa_em_andamento", () -> tentativa(2, "EM_ANDAMENTO"));
    }

    @Test
    void depoisDeConcluidaPodeComecarOutraTentativa() {
        tentativa(1, "CONCLUIDA");
        tentativa(2, "EM_ANDAMENTO");
        assertEquals(2, banco.queryForObject("SELECT count(*) FROM tentativa WHERE atividade_id = ?", Integer.class, simulado));
    }

    @Test
    void numeroDaTentativaNaoSeRepete() {
        tentativa(1, "CONCLUIDA");
        assertBarrado("uq_tentativa_numero", () -> tentativa(1, "EM_ANDAMENTO"));
    }

    @Test
    void numeroComecaEmUm() {
        assertBarrado("tentativa_numero_check", () -> tentativa(0, "EM_ANDAMENTO"));
    }

    @Test
    void estadoForaDoDicionarioEBarrado() {
        assertBarrado("tentativa_estado_check", () -> tentativa(1, "PAUSADA"));
    }

    @Test
    void tempoAcumuladoNaoFicaNegativo() {
        assertBarrado("tentativa_tempo_acumulado_segundos_check", () -> banco.update("""
            INSERT INTO tentativa (atividade_id, participacao_aluno_id, numero, tempo_acumulado_segundos) VALUES (?, ?, 1, -1)
            """, simulado, participacao));
    }

    @Test
    void conclusaoTemDataSomenteQuandoConcluida() {
        assertBarrado("ck_tentativa_conclusao", () -> banco.update("""
            INSERT INTO tentativa (atividade_id, participacao_aluno_id, numero, estado) VALUES (?, ?, 1, 'CONCLUIDA')
            """, simulado, participacao));
    }

    @Test
    void andamentoNaoTemDataDeConclusao() {
        assertBarrado("ck_tentativa_conclusao", () -> banco.update("""
            INSERT INTO tentativa (atividade_id, participacao_aluno_id, numero, concluida_em) VALUES (?, ?, 1, CURRENT_TIMESTAMP)
            """, simulado, participacao));
    }

    @Test
    void cancelamentoTemDataSomenteQuandoCancelada() {
        assertBarrado("ck_tentativa_cancelamento", () -> banco.update("""
            INSERT INTO tentativa (atividade_id, participacao_aluno_id, numero, estado) VALUES (?, ?, 1, 'CANCELADA')
            """, simulado, participacao));
    }

    @Test
    void respostaUnicaPorQuestaoDaTentativa() {
        long id = tentativa(1, "EM_ANDAMENTO");
        responder(id, primeira, "A");
        responder(id, segunda, "A");
        assertBarrado("uq_resposta_questao", () -> responder(id, primeira, "B"));
    }

    @Test
    void respostaTemIndicePelaQuestaoDoSimulado() {
        assertEquals(1, banco.queryForObject("""
            SELECT count(*) FROM pg_indexes
            WHERE tablename = 'resposta' AND indexname = 'ix_resposta_atividade_questao'
            """, Integer.class));
    }

    @Test
    void alternativaForaDeAaEEBarrada() {
        long id = tentativa(1, "EM_ANDAMENTO");
        assertBarrado("resposta_alternativa_check", () -> responder(id, primeira, "F"));
    }

    @Test
    void respostasDeTentativasDiferentesNaoSeMisturam() {
        long concluida = tentativa(1, "CONCLUIDA");
        long atual = tentativa(2, "EM_ANDAMENTO");
        responder(concluida, primeira, "A");
        responder(atual, primeira, "E");
        assertEquals(List.of("A", "E"), banco.queryForList("""
            SELECT alternativa FROM resposta WHERE atividade_questao_id = ? ORDER BY tentativa_id
            """, String.class, primeira));
    }
}
