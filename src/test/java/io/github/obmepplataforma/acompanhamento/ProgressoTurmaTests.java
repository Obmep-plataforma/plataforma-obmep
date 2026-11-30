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
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class ProgressoTurmaTests {
    /** Segunda-feira da semana usada nos testes, de 23/11/2026 a 29/11/2026. */
    static final LocalDate SEMANA = LocalDate.parse("2026-11-23");

    @Autowired ProgressoTurma progresso;
    @Autowired VinculosAcompanhamento vinculos;
    @Autowired JdbcTemplate banco;
    long edicao;
    long outraEdicao;

    @BeforeEach
    void preparar() {
        edicao = edicao(ThreadLocalRandom.current().nextInt(14000, 14500));
        outraEdicao = edicao(ThreadLocalRandom.current().nextInt(14500, 15000));
    }

    long conta(String nome) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES (?, ?, 'ALUNO', 'hash-teste', false) RETURNING id
            """, Long.class, nome, "t14-" + UUID.randomUUID());
    }

    long edicao(int ano) {
        return banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-03-01') RETURNING id",
            Long.class, ano);
    }

    /** Matricula a conta na edição e devolve a participação. */
    long matricular(long usuario, long edicao) {
        return banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada)
            VALUES (?, ?, '2026-03-01') RETURNING id
            """, Long.class, usuario, edicao);
    }

    /** Cria um aluno matriculado na edição e devolve a participação. */
    long aluno(String nome, long edicao) {
        return matricular(conta(nome), edicao);
    }

    long plano(long participacao, LocalDate semana) {
        return banco.queryForObject("""
            INSERT INTO plano_semanal (participacao_aluno_id, inicio_semana) VALUES (?, ?) RETURNING id
            """, Long.class, participacao, semana);
    }

    void itens(long plano, LocalDate dia, int pendentes, int concluidos) {
        for (int i = 0; i < pendentes + concluidos; i++) {
            banco.update("""
                INSERT INTO item_plano (plano_semanal_id, descricao, data_planejada, concluido_em)
                VALUES (?, 'Estudo do T14', ?, CASE WHEN ? THEN CURRENT_TIMESTAMP END)
                """, plano, dia, i >= pendentes);
        }
    }

    /** Simulado pessoal gerado pelo aluno da participação, na edição dela. */
    long simulado(long participacao) {
        return banco.queryForObject("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id,
                                   participacao_destinataria_id, titulo, estado)
            SELECT 'SIMULADO', edicao_id, usuario_id, usuario_id, id, 'Simulado do T14', 'PUBLICADA'
            FROM participacao_aluno WHERE id = ? RETURNING id
            """, Long.class, participacao);
    }

    void tentativa(long atividade, long participacao, int numero, String estado) {
        banco.update("""
            INSERT INTO tentativa (atividade_id, participacao_aluno_id, numero, estado, concluida_em, cancelada_em)
            VALUES (?, ?, ?, ?, CASE WHEN ? = 'CONCLUIDA' THEN CURRENT_TIMESTAMP END,
                    CASE WHEN ? = 'CANCELADA' THEN CURRENT_TIMESTAMP END)
            """, atividade, participacao, numero, estado, estado, estado);
    }

    static ProgressoTurma.Aluno linha(ProgressoTurma.Turma turma, long participacao) {
        return turma.alunos().stream().filter(aluno -> aluno.participacao() == participacao).findFirst().orElseThrow();
    }

    static List<Long> participacoes(ProgressoTurma.Turma turma) {
        return turma.alunos().stream().map(ProgressoTurma.Aluno::participacao).toList();
    }

    static void assertPlano(ProgressoTurma.Aluno aluno, int itens, int concluidos, int percentual) {
        assertFalse(aluno.semPlanejamento());
        assertEquals(itens, aluno.itensPlano());
        assertEquals(concluidos, aluno.itensConcluidos());
        assertEquals(percentual, aluno.percentualPlano());
    }

    @Test
    void calculaOPercentualDoPlanoComNenhumAlgunsOuTodosOsItensConcluidos() {
        long nenhum = aluno("Ana", edicao);
        long alguns = aluno("Bruno", edicao);
        long arredonda = aluno("Carla", edicao);
        long todos = aluno("Davi", edicao);
        itens(plano(nenhum, SEMANA), SEMANA, 3, 0);
        itens(plano(alguns, SEMANA), SEMANA.plusDays(2), 2, 2);
        itens(plano(arredonda, SEMANA), SEMANA.plusDays(4), 1, 2);
        // O domingo ainda pertence à semana que começou na segunda-feira.
        itens(plano(todos, SEMANA), SEMANA.plusDays(6), 0, 2);

        var turma = progresso.consultar(edicao, SEMANA);

        assertEquals(SEMANA, turma.inicioSemana());
        assertEquals(LocalDate.parse("2026-11-29"), turma.fimSemana());
        assertPlano(linha(turma, nenhum), 3, 0, 0);
        assertPlano(linha(turma, alguns), 4, 2, 50);
        assertPlano(linha(turma, arredonda), 3, 2, 67);
        assertPlano(linha(turma, todos), 2, 2, 100);
        assertTrue(linha(turma, todos).contaAtiva());
    }

    @Test
    void semItensNaSemanaMostraSemPlanejamentoEmVezDeZeroPorCento() {
        long semPlano = aluno("Eva", edicao);
        long planoVazio = aluno("Fábio", edicao);
        long nadaFeito = aluno("Gabi", edicao);
        // O aluno criou o plano e depois apagou os itens.
        plano(planoVazio, SEMANA);
        itens(plano(nadaFeito, SEMANA), SEMANA, 2, 0);

        var turma = progresso.consultar(edicao, SEMANA);

        assertTrue(linha(turma, semPlano).semPlanejamento());
        assertTrue(linha(turma, planoVazio).semPlanejamento());
        assertEquals(0, linha(turma, planoVazio).itensPlano());
        // Zero de dois itens concluídos continua diferente de uma semana sem plano.
        assertPlano(linha(turma, nadaFeito), 2, 0, 0);
    }

    @Test
    void contaAtividadesDistintasComTentativaConcluidaSemContarRepeticoes() {
        long refez = aluno("Hugo", edicao);
        long duas = aluno("Iara", edicao);
        long nenhuma = aluno("João", edicao);
        long simulado = simulado(refez);
        tentativa(simulado, refez, 1, "CONCLUIDA");
        tentativa(simulado, refez, 2, "CONCLUIDA");
        tentativa(simulado(duas), duas, 1, "CONCLUIDA");
        tentativa(simulado(duas), duas, 1, "CONCLUIDA");

        var turma = progresso.consultar(edicao, SEMANA);

        assertEquals(1, linha(turma, refez).atividadesRealizadas());
        assertEquals(2, linha(turma, duas).atividadesRealizadas());
        assertEquals(0, linha(turma, nenhuma).atividadesRealizadas());
    }

    @Test
    void tentativaEmAndamentoOuCanceladaNaoContaComoAtividadeRealizada() {
        long comecou = aluno("Kátia", edicao);
        long refazendo = aluno("Leo", edicao);
        tentativa(simulado(comecou), comecou, 1, "EM_ANDAMENTO");
        tentativa(simulado(comecou), comecou, 1, "CANCELADA");
        long simulado = simulado(refazendo);
        tentativa(simulado, refazendo, 1, "CONCLUIDA");
        tentativa(simulado, refazendo, 2, "EM_ANDAMENTO");

        var turma = progresso.consultar(edicao, SEMANA);

        assertEquals(0, linha(turma, comecou).atividadesRealizadas());
        assertEquals(1, linha(turma, refazendo).atividadesRealizadas());
    }

    @Test
    void naoMisturaAlunosPlanosNemTentativasDeOutraEdicao() {
        long conta = conta("Mia");
        long atual = matricular(conta, edicao);
        long anterior = matricular(conta, outraEdicao);
        long colega = aluno("Nina", outraEdicao);
        itens(plano(atual, SEMANA), SEMANA, 1, 1);
        itens(plano(anterior, SEMANA), SEMANA, 0, 5);
        tentativa(simulado(anterior), anterior, 1, "CONCLUIDA");
        tentativa(simulado(anterior), anterior, 1, "CONCLUIDA");
        tentativa(simulado(atual), atual, 1, "CONCLUIDA");

        var turma = progresso.consultar(edicao, SEMANA);

        assertEquals(List.of(atual), participacoes(turma));
        assertPlano(linha(turma, atual), 2, 1, 50);
        assertEquals(1, linha(turma, atual).atividadesRealizadas());

        var outra = progresso.consultar(outraEdicao, SEMANA);
        assertEquals(List.of(anterior, colega), participacoes(outra));
        assertPlano(linha(outra, anterior), 5, 5, 100);
        assertEquals(2, linha(outra, anterior).atividadesRealizadas());
    }

    @Test
    void consideraSoOPlanoDaSemanaPedida() {
        long aluno = aluno("Otávio", edicao);
        itens(plano(aluno, SEMANA.minusWeeks(1)), SEMANA.minusDays(1), 0, 4);
        itens(plano(aluno, SEMANA), SEMANA.plusDays(3), 1, 1);
        itens(plano(aluno, SEMANA.plusWeeks(1)), SEMANA.plusWeeks(1), 3, 0);

        // Uma quarta-feira leva à semana que começou na segunda-feira anterior.
        var turma = progresso.consultar(edicao, SEMANA.plusDays(2));

        assertEquals(SEMANA, turma.inicioSemana());
        assertPlano(linha(turma, aluno), 2, 1, 50);
        assertPlano(linha(progresso.consultar(edicao, SEMANA.minusWeeks(1)), aluno), 4, 4, 100);
        assertPlano(linha(progresso.consultar(edicao, SEMANA.plusWeeks(1)), aluno), 3, 0, 0);
    }

    @Test
    void semanaAtualViraNaSegundaFeiraNoFusoDeSaoPaulo() {
        long aluno = aluno("Paula", edicao);
        itens(plano(aluno, SEMANA), SEMANA, 0, 1);
        itens(plano(aluno, SEMANA.plusWeeks(1)), SEMANA.plusWeeks(1), 2, 0);
        // Em UTC já é segunda-feira, 30/11, às 2h30. Em São Paulo ainda é domingo, 29/11, às 23h30.
        var domingo = new ProgressoTurma(vinculos, Clock.fixed(Instant.parse("2026-11-30T02:30:00Z"), ZoneOffset.UTC));
        var segunda = new ProgressoTurma(vinculos, Clock.fixed(Instant.parse("2026-11-30T03:00:00Z"), ZoneOffset.UTC));

        var turmaDomingo = domingo.consultar(edicao, null);
        assertEquals(SEMANA, turmaDomingo.inicioSemana());
        assertPlano(linha(turmaDomingo, aluno), 1, 1, 100);

        var turmaSegunda = segunda.consultar(edicao, null);
        assertEquals(SEMANA.plusWeeks(1), turmaSegunda.inicioSemana());
        assertPlano(linha(turmaSegunda, aluno), 2, 0, 0);
    }

    @Test
    void contaInativaContinuaNaListaComOsDadosEMatriculaEncerradaSai() {
        long inativa = aluno("Rafa", edicao);
        long saiu = aluno("Sara", edicao);
        itens(plano(inativa, SEMANA), SEMANA, 1, 1);
        tentativa(simulado(inativa), inativa, 1, "CONCLUIDA");
        banco.update("""
            UPDATE usuario SET ativo = false, inativado_em = CURRENT_TIMESTAMP
            WHERE id = (SELECT usuario_id FROM participacao_aluno WHERE id = ?)
            """, inativa);
        banco.update("UPDATE participacao_aluno SET ativo = false, data_saida = '2026-06-01' WHERE id = ?", saiu);

        var turma = progresso.consultar(edicao, SEMANA);

        assertEquals(List.of(inativa), participacoes(turma));
        var rafa = linha(turma, inativa);
        assertFalse(rafa.contaAtiva());
        assertPlano(rafa, 2, 1, 50);
        assertEquals(1, rafa.atividadesRealizadas());
    }

    @Test
    void listaOsAlunosEmOrdemAlfabeticaDoPortugues() {
        long zeca = aluno("Zeca", edicao);
        long alvaro = aluno("Álvaro", edicao);
        long bruno = aluno("Bruno", edicao);
        long agata = aluno("Ágata", edicao);

        assertEquals(List.of(agata, alvaro, bruno, zeca), participacoes(progresso.consultar(edicao, SEMANA)));
    }
}
