package io.github.obmepplataforma.simulado;

import static io.github.obmepplataforma.questao.Dificuldade.FACIL;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@Transactional
@Import(GeracaoSimuladoTests.Tempo.class)
class ConclusaoWebTests {
    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    @Autowired GeracaoSimulado geracao;
    @Autowired EntityManager jpa;
    MockMvc mvc;
    String login = "web-conclui-" + UUID.randomUUID();
    String nomeTema = "Probabilidade " + UUID.randomUUID();
    long monitor;
    long edicao;
    long simulado;
    String rota;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        long aluno = conta(login, "ALUNO");
        monitor = conta("web-monitor-" + UUID.randomUUID(), "MONITOR");
        edicao = banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-03-01') RETURNING id",
            Long.class, ThreadLocalRandom.current().nextInt(30000, 31000));
        matricular(aluno);
        long tema = banco.queryForObject("""
            INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?) RETURNING id
            """, Long.class, nomeTema, monitor, monitor);
        // Três questões com gabarito E. O aluno responde E, A e E: acerta 2 de 3.
        for (int i = 0; i < 3; i++) {
            long arquivo = banco.queryForObject("""
                INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
                VALUES (?, 'questao.png', 'image/png', 1) RETURNING id
                """, Long.class, "questoes/t10-web-" + UUID.randomUUID() + ".png");
            long questao = banco.queryForObject("""
                INSERT INTO questao (ano, fase, numero_original, arquivo_id, gabarito, dificuldade, criado_por_id, atualizado_por_id)
                VALUES (?, 1, ?, ?, 'E', 'FACIL', ?, ?) RETURNING id
                """, Long.class, 2016 + i, 30001 + i, arquivo, monitor, monitor);
            banco.update("INSERT INTO questao_tema (questao_id, tema_id) VALUES (?, ?)", questao, tema);
        }
        simulado = geracao.gerar(login, new GeracaoSimulado.Pedido(List.of(tema), FACIL, 3));
        rota = "/simulados/" + simulado;
    }

    long conta(String conta, String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Conta web do T10', ?, ?, 'hash-teste', false) RETURNING id
            """, Long.class, conta, perfil);
    }

    void matricular(long usuario) {
        banco.update("INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) VALUES (?, ?, '2026-03-01')",
            usuario, edicao);
    }

    String outroAluno() {
        String outro = "outro-web-" + UUID.randomUUID();
        matricular(conta(outro, "ALUNO"));
        return outro;
    }

    RequestPostProcessor aluno() { return user(login).roles("ALUNO"); }

    void comecar() throws Exception {
        mvc.perform(post(rota + "/tentativa").with(aluno()).with(csrf())).andExpect(redirectedUrl(rota + "/resolver"));
    }

    void salvar(int questao, String alternativa) throws Exception {
        mvc.perform(post(rota + "/respostas").with(aluno()).with(csrf())
                .param("questao", String.valueOf(questao)).param("alternativa", alternativa))
            .andExpect(status().is3xxRedirection());
    }

    void responderTodas() throws Exception {
        comecar();
        salvar(1, "E");
        salvar(2, "A");
        salvar(3, "E");
    }

    void finalizar() throws Exception {
        mvc.perform(post(rota + "/finalizar").with(aluno()).with(csrf())).andExpect(redirectedUrl(rota + "/resultado"));
    }

    String estado() {
        jpa.flush();
        return banco.queryForObject("SELECT estado FROM tentativa WHERE atividade_id = ? ORDER BY numero DESC LIMIT 1",
            String.class, simulado);
    }

    int tentativas() {
        jpa.flush();
        return banco.queryForObject("SELECT count(*) FROM tentativa WHERE atividade_id = ?", Integer.class, simulado);
    }

    @Test
    void resolucaoOfereceFinalizarEAConfirmacaoListaAsPendentes() throws Exception {
        comecar();
        salvar(1, "E");
        mvc.perform(get(rota + "/resolver").with(aluno()).param("questao", "1"))
            .andExpect(content().string(containsString("href=\"" + rota + "/finalizar\"")));
        mvc.perform(get(rota + "/finalizar").with(aluno()))
            .andExpect(status().isOk()).andExpect(view().name("simulado/finalizar"))
            .andExpect(content().string(containsString("Você respondeu 1 de 3 questões.")))
            .andExpect(content().string(containsString(rota + "/resolver?questao=2")))
            .andExpect(content().string(containsString(rota + "/resolver?questao=3")))
            .andExpect(content().string(not(containsString("Confirmar finalização"))));
    }

    @Test
    void confirmarFinalizaEMostraOResultadoComOGabarito() throws Exception {
        responderTodas();
        mvc.perform(get(rota + "/finalizar").with(aluno()))
            .andExpect(content().string(containsString("Você respondeu 3 de 3 questões.")))
            .andExpect(content().string(containsString("action=\"" + rota + "/finalizar\"")))
            .andExpect(content().string(containsString("as respostas não podem ser trocadas")));
        mvc.perform(post(rota + "/finalizar").with(aluno()).with(csrf()))
            .andExpect(redirectedUrl(rota + "/resultado"))
            .andExpect(flash().attribute("aviso", "Simulado finalizado."));
        mvc.perform(get(rota + "/resultado").with(aluno()))
            .andExpect(status().isOk()).andExpect(view().name("simulado/resultado"))
            .andExpect(content().string(containsString("Você acertou 2 de 3 questões (67%)")))
            .andExpect(content().string(containsString("Tentativa 1 · finalizada em 29/11/2026 10:00")))
            .andExpect(content().string(containsString(nomeTema)))
            .andExpect(content().string(containsString("2 de 3")))
            .andExpect(content().string(containsString("Gabarito: E")))
            .andExpect(content().string(containsString("Acertou ✓")))
            .andExpect(content().string(containsString("Errou ✗")))
            .andExpect(content().string(containsString("Refazer simulado")));
        assertEquals("CONCLUIDA", estado());
    }

    @Test
    void finalizarIncompletoMostraAsPendentes() throws Exception {
        comecar();
        salvar(1, "E");
        mvc.perform(post(rota + "/finalizar").with(aluno()).with(csrf()))
            .andExpect(status().isOk()).andExpect(view().name("simulado/finalizar"))
            .andExpect(content().string(containsString("Faltam as questões 2 e 3.")));
        assertEquals("EM_ANDAMENTO", estado());
    }

    @Test
    void antesDeFinalizarNaoHaResultadoNemGabarito() throws Exception {
        responderTodas();
        mvc.perform(get(rota + "/resultado").with(aluno())).andExpect(redirectedUrl(rota));
        mvc.perform(get(rota + "/resolver").with(aluno()).param("questao", "1"))
            .andExpect(content().string(not(containsString("abarito"))));
    }

    @Test
    void depoisDeFinalizarARevisaoMostraOGabaritoETravaAsRespostas() throws Exception {
        responderTodas();
        finalizar();
        mvc.perform(get(rota + "/resolver").with(aluno()).param("questao", "2"))
            .andExpect(content().string(containsString("Simulado finalizado.")))
            .andExpect(content().string(containsString("Sua resposta: A · Gabarito: E ·")))
            .andExpect(content().string(containsString("Errou ✗")))
            .andExpect(content().string(not(containsString("Salvar resposta"))))
            .andExpect(content().string(not(containsString("Finalizar simulado"))));
        mvc.perform(post(rota + "/respostas").with(aluno()).with(csrf()).param("questao", "2").param("alternativa", "E"))
            .andExpect(redirectedUrl(rota))
            .andExpect(flash().attribute("erro", "Este simulado já foi finalizado. Para responder de novo, refaça o simulado."));
        mvc.perform(get(rota + "/finalizar").with(aluno())).andExpect(redirectedUrl(rota + "/resultado"));
    }

    @Test
    void detalheDepoisDeFinalizarOfereceResultadoERefazer() throws Exception {
        responderTodas();
        finalizar();
        mvc.perform(get(rota).with(aluno()))
            .andExpect(content().string(containsString("Refazer simulado")))
            .andExpect(content().string(containsString("href=\"" + rota + "/resultado\"")))
            .andExpect(content().string(containsString("Ver resultado")));
        comecar();
        mvc.perform(get(rota).with(aluno()))
            .andExpect(content().string(containsString("Continuar simulado")))
            .andExpect(content().string(containsString("Ver último resultado")));
        mvc.perform(get(rota + "/resultado").with(aluno()))
            .andExpect(content().string(containsString("Tentativa 1 ·")))
            .andExpect(content().string(containsString("Continuar simulado")));
        assertEquals(2, tentativas());
    }

    @Test
    void resultadoMaisRecenteRetomaATentativaPausadaDoMesmoSimulado() throws Exception {
        responderTodas();
        finalizar();
        comecar();
        salvar(1, "E");
        long tentativa = banco.queryForObject("SELECT id FROM tentativa WHERE atividade_id = ? AND numero = 2",
            Long.class, simulado);
        mvc.perform(post(rota + "/pausar").with(aluno()).with(csrf())
                .param("tentativa", String.valueOf(tentativa)).param("questao", "1"))
            .andExpect(redirectedUrl(rota));
        mvc.perform(get(rota + "/resultado").with(aluno()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("name=\"tentativa\" value=\"" + tentativa + "\"")))
            .andExpect(content().string(containsString("Continuar simulado")));
        mvc.perform(post(rota + "/tentativa").with(aluno()).with(csrf()).param("tentativa", String.valueOf(tentativa)))
            .andExpect(redirectedUrl(rota + "/resolver"));
        mvc.perform(get(rota + "/resolver").with(aluno()))
            .andExpect(status().isOk());
        assertEquals(2, tentativas());
    }

    @Test
    void finalizarDeNovoLevaAoMesmoResultado() throws Exception {
        responderTodas();
        finalizar();
        finalizar();
        assertEquals(1, tentativas());
        assertEquals("CONCLUIDA", estado());
    }

    @Test
    void outraContaNaoFinalizaNemVeOResultado() throws Exception {
        responderTodas();
        String outro = outroAluno();
        mvc.perform(post(rota + "/finalizar").with(user(outro).roles("ALUNO")).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(rota + "/finalizar").with(aluno())).andExpect(status().isForbidden());
        finalizar();
        mvc.perform(get(rota + "/resultado").with(user(outro).roles("ALUNO"))).andExpect(redirectedUrl(rota));
        mvc.perform(get(rota + "/resultado").with(user("monitor").roles("MONITOR"))).andExpect(status().isForbidden());
    }

    @Test
    void edicaoEncerradaMantemOResultadoSemRefazer() throws Exception {
        responderTodas();
        finalizar();
        jpa.flush();
        banco.update("UPDATE edicao SET data_fim = '2026-11-28' WHERE id = ?", edicao);
        jpa.clear();
        mvc.perform(get(rota + "/resultado").with(aluno()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Você acertou 2 de 3")))
            .andExpect(content().string(not(containsString("Refazer simulado"))));
        mvc.perform(get(rota).with(aluno()))
            .andExpect(content().string(containsString("Ver resultado")))
            .andExpect(content().string(not(containsString("Refazer simulado"))));
        mvc.perform(get("/simulados").with(aluno()))
            .andExpect(content().string(containsString("href=\"/estudo/plano-semanal\">← Voltar ao plano semanal</a>")))
            .andExpect(content().string(containsString("href=\"/simulados/historico\"")));
        mvc.perform(get("/simulados/historico").with(aluno()))
            .andExpect(content().string(containsString("href=\"" + rota + "/resultado/1\"")));
        mvc.perform(get(rota + "/resultado/1").with(aluno()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Você acertou 2 de 3")));
    }

    @Test
    void historicoAbreOResultadoDaTentativaEscolhida() throws Exception {
        responderTodas();
        finalizar();
        comecar();
        for (int ordem = 1; ordem <= 3; ordem++) salvar(ordem, "E");
        finalizar();
        comecar();

        mvc.perform(get("/simulados/historico").with(aluno()))
            .andExpect(status().isOk())
            .andExpect(view().name("simulado/historico"))
            .andExpect(content().string(matchesPattern("(?s).*/resultado/2\".*/resultado/1\".*")))
            .andExpect(content().string(not(containsString("/resultado/3"))));
        mvc.perform(get(rota + "/resultado/1").with(aluno()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Você acertou 2 de 3 questões (67%)")))
            .andExpect(content().string(containsString("href=\"/simulados/historico\"")));
        mvc.perform(get(rota + "/resultado/2").with(aluno()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Você acertou 3 de 3 questões (100%)")));
        mvc.perform(get(rota + "/resultado/3").with(aluno()))
            .andExpect(status().isNotFound());
    }

    @Test
    void historicoEResultadoSaoPessoais() throws Exception {
        responderTodas();
        finalizar();
        var outraConta = user(outroAluno()).roles("ALUNO");
        mvc.perform(get("/simulados/historico").with(outraConta))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Você ainda não concluiu nenhum simulado.")))
            .andExpect(content().string(not(containsString(rota + "/resultado/1"))));
        mvc.perform(get(rota + "/resultado/1").with(outraConta))
            .andExpect(status().isNotFound());
        mvc.perform(get("/simulados/historico").with(user("monitor").roles("MONITOR")))
            .andExpect(status().isForbidden());
    }
}
