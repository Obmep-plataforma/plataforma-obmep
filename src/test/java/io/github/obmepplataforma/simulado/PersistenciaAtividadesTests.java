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

/** Confere a V08 e o mapeamento JPA de atividade e atividade_questao conforme o dicionário de dados. */
@SpringBootTest
@Transactional
class PersistenciaAtividadesTests {
    static final OffsetDateTime AGORA = OffsetDateTime.parse("2026-11-29T10:15:30-03:00");
    @Autowired JdbcTemplate banco;
    @Autowired Atividades atividades;
    @Autowired EntityManager jpa;
    long aluno;
    long monitor;
    long edicao;
    long participacao;
    long questao;
    long outraQuestao;

    @BeforeEach
    void preparar() {
        aluno = conta("ALUNO");
        monitor = conta("MONITOR");
        edicao = banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-03-01') RETURNING id",
            Long.class, ThreadLocalRandom.current().nextInt(20000, 21000));
        participacao = banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada)
            VALUES (?, ?, '2026-03-01') RETURNING id
            """, Long.class, aluno, edicao);
        questao = questao();
        outraQuestao = questao();
    }

    long conta(String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Conta da V08', ?, ?, 'hash-teste', false) RETURNING id
            """, Long.class, "v08-" + UUID.randomUUID(), perfil);
    }

    long questao() {
        long arquivo = banco.queryForObject("""
            INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
            VALUES (?, 'questao.png', 'image/png', 1) RETURNING id
            """, Long.class, "questoes/" + UUID.randomUUID() + ".png");
        return banco.queryForObject("""
            INSERT INTO questao (ano, fase, numero_original, arquivo_id, gabarito, dificuldade, criado_por_id, atualizado_por_id)
            VALUES (?, 1, ?, ?, 'A', 'FACIL', ?, ?) RETURNING id
            """, Long.class, ThreadLocalRandom.current().nextInt(1000, 10000),
            ThreadLocalRandom.current().nextInt(1, 32768), arquivo, monitor, monitor);
    }

    long simulado() {
        return banco.queryForObject("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id, participacao_destinataria_id, titulo)
            VALUES ('SIMULADO', ?, ?, ?, ?, 'Simulado de teste') RETURNING id
            """, Long.class, edicao, aluno, aluno, participacao);
    }

    void incluir(long atividade, long questaoId, int ordem) {
        banco.update("INSERT INTO atividade_questao (atividade_id, questao_id, ordem) VALUES (?, ?, ?)",
            atividade, questaoId, ordem);
    }

    void assertBarrado(String restricao, Executable insercao) {
        var erro = assertThrows(DataIntegrityViolationException.class, insercao);
        String mensagem = erro.getMostSpecificCause().getMessage();
        assertTrue(mensagem.contains(restricao), mensagem);
    }

    @Test
    void simuladoPessoalPersisteComQuestoesNaOrdemRecebida() {
        long id = atividades.saveAndFlush(Atividade.simuladoPessoal(edicao, participacao, aluno,
            "Simulado de teste", null, List.of(outraQuestao, questao), AGORA)).id();
        jpa.clear();
        Atividade salvo = atividades.findById(id).orElseThrow();
        assertEquals(Atividade.Tipo.SIMULADO, salvo.tipo());
        assertEquals(Atividade.Estado.PUBLICADA, salvo.estado());
        assertEquals(edicao, salvo.edicaoId());
        assertEquals(participacao, salvo.participacaoDestinatariaId());
        assertEquals(aluno, salvo.criadoPorId());
        assertEquals(AGORA.toInstant(), salvo.criadoEm().toInstant());
        assertEquals(List.of(outraQuestao, questao), salvo.questoes().stream().map(AtividadeQuestao::questaoId).toList());
        assertEquals(List.of((short) 1, (short) 2), salvo.questoes().stream().map(AtividadeQuestao::ordem).toList());
        assertNull(banco.queryForObject("SELECT obrigatoria FROM atividade WHERE id = ?", Boolean.class, id));
    }

    @Test
    void simuladoPessoalExigeQuestoesSemRepeticao() {
        assertThrows(IllegalArgumentException.class, () -> Atividade.simuladoPessoal(edicao, participacao, aluno,
            "Sem questões", null, List.of(), AGORA));
        assertThrows(IllegalArgumentException.class, () -> Atividade.simuladoPessoal(edicao, participacao, aluno,
            "Questão repetida", null, List.of(questao, questao), AGORA));
    }

    @Test
    void insercaoDiretaSegueOsPadroesDoDicionario() {
        long simulado = simulado();
        incluir(simulado, outraQuestao, 1);
        incluir(simulado, questao, 2);
        assertEquals(List.of(outraQuestao, questao), banco.queryForList(
            "SELECT questao_id FROM atividade_questao WHERE atividade_id = ? ORDER BY ordem", Long.class, simulado));
        var linha = banco.queryForMap(
            "SELECT estado, obrigatoria, participacao_destinataria_id FROM atividade WHERE id = ?", simulado);
        assertEquals("RASCUNHO", linha.get("estado"));
        assertNull(linha.get("obrigatoria"));
        assertEquals(participacao, ((Number) linha.get("participacao_destinataria_id")).longValue());
    }

    @Test
    void mesmaQuestaoPodeEstarEmSimuladosDiferentes() {
        incluir(simulado(), questao, 1);
        incluir(simulado(), questao, 1);
        assertEquals(2, banco.queryForObject(
            "SELECT count(*) FROM atividade_questao WHERE questao_id = ?", Integer.class, questao));
    }

    @Test
    void listaDaEdicaoNaoTemAlunoDestinatario() {
        banco.update("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id, titulo, obrigatoria, prazo_em)
            VALUES ('LISTA', ?, ?, ?, 'Lista da semana', true, '2026-12-01T23:59:00-03:00')
            """, edicao, monitor, monitor);
        assertEquals(1, banco.queryForObject(
            "SELECT count(*) FROM atividade WHERE edicao_id = ? AND tipo = 'LISTA'", Integer.class, edicao));
    }

    @Test
    void simuladoSemAlunoDestinatarioEBarrado() {
        assertBarrado("ck_atividade_destinataria", () -> banco.update("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id, titulo)
            VALUES ('SIMULADO', ?, ?, ?, 'Sem aluno')
            """, edicao, aluno, aluno));
    }

    @Test
    void listaComAlunoDestinatarioEBarrada() {
        assertBarrado("ck_atividade_destinataria", () -> banco.update("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id, participacao_destinataria_id, titulo)
            VALUES ('LISTA', ?, ?, ?, ?, 'Lista individual')
            """, edicao, monitor, monitor, participacao));
    }

    @Test
    void simuladoNaoRecebeObrigatoriedadeDeLista() {
        assertBarrado("ck_atividade_obrigatoria", () -> banco.update("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id, participacao_destinataria_id, titulo, obrigatoria)
            VALUES ('SIMULADO', ?, ?, ?, ?, 'Simulado', false)
            """, edicao, aluno, aluno, participacao));
    }

    @Test
    void tipoForaDoDicionarioEBarrado() {
        assertBarrado("atividade_tipo_check", () -> banco.update("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id, participacao_destinataria_id, titulo)
            VALUES ('PROVA', ?, ?, ?, ?, 'Tipo inválido')
            """, edicao, aluno, aluno, participacao));
    }

    @Test
    void estadoForaDoDicionarioEBarrado() {
        assertBarrado("atividade_estado_check", () -> banco.update("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id, participacao_destinataria_id, titulo, estado)
            VALUES ('SIMULADO', ?, ?, ?, ?, 'Estado inválido', 'ABERTA')
            """, edicao, aluno, aluno, participacao));
    }

    @Test
    void tituloEmBrancoEBarrado() {
        assertBarrado("atividade_titulo_check", () -> banco.update("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id, participacao_destinataria_id, titulo)
            VALUES ('SIMULADO', ?, ?, ?, ?, '   ')
            """, edicao, aluno, aluno, participacao));
    }

    @Test
    void questaoNaoSeRepeteNoMesmoSimulado() {
        long simulado = simulado();
        incluir(simulado, questao, 1);
        assertBarrado("uq_atividade_questao_questao", () -> incluir(simulado, questao, 2));
    }

    @Test
    void posicaoNaoSeRepeteNoMesmoSimulado() {
        long simulado = simulado();
        incluir(simulado, questao, 1);
        assertBarrado("uq_atividade_questao_ordem", () -> incluir(simulado, outraQuestao, 1));
    }

    @Test
    void ordemComecaEmUm() {
        long simulado = simulado();
        assertBarrado("atividade_questao_ordem_check", () -> incluir(simulado, questao, 0));
    }
}
