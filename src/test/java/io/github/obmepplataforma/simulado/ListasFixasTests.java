package io.github.obmepplataforma.simulado;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class ListasFixasTests {
    @Autowired JdbcTemplate banco;
    @Autowired EntityManager entidades;
    @Autowired ListasFixas listas;
    CenarioListas cenario;

    @BeforeEach
    void preparar() {
        cenario = new CenarioListas(banco);
    }

    @Test
    void publicaParaEdicaoNaOrdemEscolhidaEPreservaAsVersoes() {
        long id = listas.publicar(cenario.monitor, cenario.pedido(cenario.edicao, cenario.segunda, cenario.primeira));
        entidades.clear();

        var valores = banco.queryForMap("""
            SELECT tipo, estado, edicao_id, participacao_destinataria_id, criado_por_id, atualizado_por_id
            FROM atividade WHERE id = ?
            """, id);
        assertEquals("LISTA", valores.get("tipo"));
        assertEquals("PUBLICADA", valores.get("estado"));
        assertEquals(cenario.edicao, valores.get("edicao_id"));
        assertNull(valores.get("participacao_destinataria_id"));
        assertEquals(cenario.monitorId, valores.get("criado_por_id"));
        assertEquals(cenario.monitorId, valores.get("atualizado_por_id"));
        assertEquals(List.of(cenario.segunda, cenario.primeira), banco.queryForList("""
            SELECT questao_id FROM atividade_questao WHERE atividade_id = ? ORDER BY ordem
            """, Long.class, id));
        assertEquals(2, banco.queryForObject("""
            SELECT count(*) FROM questao WHERE id IN (?, ?) AND primeiro_uso_em IS NOT NULL
            """, Integer.class, cenario.primeira, cenario.segunda));

        banco.update("UPDATE questao SET ativo = false WHERE id = ?", cenario.segunda);
        var detalhe = listas.detalhe(cenario.monitor, id).orElseThrow();
        assertEquals("Lista de treino", detalhe.resumo().titulo());
        assertEquals("Revisão de álgebra", detalhe.descricao());
        assertEquals(List.of(cenario.segunda, cenario.primeira), detalhe.itens().stream().map(ListasFixas.Item::id).toList());
        assertEquals(102, detalhe.itens().getFirst().origem().numero());
    }

    @Test
    void monitorConsultaSomenteSuaEdicaoEProfessorConsultaAsDuas() {
        long propria = listas.publicar(cenario.monitor, cenario.pedido(cenario.edicao, cenario.primeira));
        long outra = listas.publicar(cenario.professor, cenario.pedido(cenario.outraEdicao, cenario.primeira));

        assertEquals(List.of(propria), listas.painel(cenario.monitor).listas().stream().map(ListasFixas.Resumo::id).toList());
        assertTrue(listas.detalhe(cenario.monitor, outra).isEmpty());
        assertTrue(listas.detalhe(cenario.professor, outra).isPresent());
        assertEquals(2, listas.painel(cenario.professor).listas().size());
        assertEquals(List.of(cenario.edicao), listas.formulario(cenario.monitor).edicoes().stream()
            .map(VinculosLista.Edicao::id).toList());
    }

    @Test
    void recusaPublicacaoForaDoVinculoDoMonitor() {
        assertThrows(AccessDeniedException.class, () ->
            listas.publicar(cenario.monitor, cenario.pedido(cenario.outraEdicao, cenario.primeira)));
        assertEquals(0, cenario.publicadas());
    }

    @Test
    void encerraDisponibilidadeDaEdicaoSemPerderListasPublicadas() {
        long id = listas.publicar(cenario.monitor, cenario.pedido(cenario.edicao, cenario.primeira));
        banco.update("UPDATE edicao SET data_fim = data_inicio WHERE id = ?", cenario.edicao);
        assertTrue(listas.formulario(cenario.monitor).edicoes().isEmpty());
        assertTrue(listas.detalhe(cenario.monitor, id).isPresent());
        assertThrows(IllegalArgumentException.class, () ->
            listas.publicar(cenario.monitor, cenario.pedido(cenario.edicao, cenario.primeira)));
    }

    @Test
    void recusaListaVaziaOuRepetida() {
        assertThrows(IllegalArgumentException.class, () ->
            listas.publicar(cenario.monitor, cenario.pedido(cenario.edicao)));
        assertThrows(IllegalArgumentException.class, () ->
            listas.publicar(cenario.monitor, cenario.pedido(cenario.edicao, cenario.primeira, cenario.primeira)));
        assertEquals(0, cenario.publicadas());
    }

    @Test
    void retiroEntreSelecaoEEnvioImpedePublicacaoParcial() {
        assertEquals(List.of(cenario.primeira, cenario.segunda),
            listas.formulario(cenario.monitor).acervo().stream().map(VinculosLista.Questao::id).toList());
        banco.update("UPDATE questao SET ativo = false WHERE id = ?", cenario.segunda);
        assertThrows(IllegalArgumentException.class, () ->
            listas.publicar(cenario.monitor, cenario.pedido(cenario.edicao, cenario.primeira, cenario.segunda)));
        assertEquals(0, cenario.publicadas());
    }

    @Test
    void segundaFaseFicaForaDoAcervoEEnvioDiretoERecusado() {
        assertFalse(listas.formulario(cenario.monitor).acervo().stream().anyMatch(q -> q.id() == cenario.segundaFase));
        assertThrows(IllegalArgumentException.class, () ->
            listas.publicar(cenario.monitor, cenario.pedido(cenario.edicao, cenario.segundaFase)));
        assertEquals(0, cenario.publicadas());
    }
}

class CenarioListas {
    private final JdbcTemplate banco;
    private final LocalDate hoje = LocalDate.now(CalendarioSimulado.FUSO);
    final String monitor = "monitor-t18-" + UUID.randomUUID();
    final String professor = "professor-t18-" + UUID.randomUUID();
    final long monitorId;
    final long edicao;
    final long outraEdicao;
    final long primeira;
    final long segunda;
    final long segundaFase;

    CenarioListas(JdbcTemplate banco) {
        this.banco = banco;
        monitorId = conta(monitor, "MONITOR");
        conta(professor, "PROFESSOR");
        edicao = edicao(28018);
        outraEdicao = edicao(28019);
        banco.update("INSERT INTO vinculo_monitor (usuario_id, edicao_id, data_inicio) VALUES (?, ?, ?)",
            monitorId, edicao, hoje);  // O início é inclusivo.
        primeira = questao(1, 101);
        segunda = questao(1, 102);
        segundaFase = questao(2, 103);
    }

    long conta(String login, String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Conta web do T18', ?, ?, 'hash-teste', false) RETURNING id
            """, Long.class, login, perfil);
    }

    private long edicao(int ano) {
        return banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, ?) RETURNING id",
            Long.class, ano, hoje.minusDays(2));
    }

    private long questao(int fase, int numero) {
        long arquivo = banco.queryForObject("""
            INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
            VALUES (?, 'questao.png', 'image/png', 1) RETURNING id
            """, Long.class, "questoes/t18-" + UUID.randomUUID() + ".png");
        return banco.queryForObject("""
            INSERT INTO questao (ano, fase, numero_original, arquivo_id, gabarito, dificuldade, criado_por_id, atualizado_por_id)
            VALUES (2024, ?, ?, ?, 'E', ?, ?, ?) RETURNING id
            """, Long.class, fase, numero, arquivo, fase == 1 ? "FACIL" : "DIFICIL", monitorId, monitorId);
    }

    ListasFixas.Pedido pedido(long edicao, Long... questoes) {
        return new ListasFixas.Pedido(edicao, " Lista de treino ", " Revisão de álgebra ", List.of(questoes));
    }

    int publicadas() {
        return banco.queryForObject("SELECT count(*) FROM atividade WHERE tipo = 'LISTA' AND edicao_id IN (?, ?)",
            Integer.class, edicao, outraEdicao);
    }
}
