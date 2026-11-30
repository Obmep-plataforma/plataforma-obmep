package io.github.obmepplataforma.simulado;

import static io.github.obmepplataforma.questao.Dificuldade.FACIL;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@Transactional
@Import(GeracaoSimuladoTests.Tempo.class)
class SimuladosWebTests {
    static final String ROTA = "/simulados";
    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    @Autowired GeracaoSimulado geracao;
    MockMvc mvc;
    String login = "web-simulado-" + UUID.randomUUID();
    long aluno;
    long monitor;
    long edicao;
    long participacao;
    long algebra;
    String nomeAlgebra = "Álgebra " + UUID.randomUUID();
    String nomeInativo = "Tema antigo " + UUID.randomUUID();

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        aluno = conta(login, "ALUNO");
        monitor = conta("web-monitor-" + UUID.randomUUID(), "MONITOR");
        edicao = banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-03-01') RETURNING id",
            Long.class, ThreadLocalRandom.current().nextInt(22000, 23000));
        participacao = matricular(aluno);
        algebra = tema(nomeAlgebra, true);
        tema(nomeInativo, false);
        // Anos 2019–2022 e números 32001–32004 identificam a origem de cada questão na tela.
        for (int i = 0; i < 4; i++) {
            long arquivo = banco.queryForObject("""
                INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
                VALUES (?, 'questao.png', 'image/png', 1) RETURNING id
                """, Long.class, "questoes/t08-web-" + UUID.randomUUID() + ".png");
            long questao = banco.queryForObject("""
                INSERT INTO questao (ano, fase, numero_original, arquivo_id, gabarito, dificuldade, criado_por_id, atualizado_por_id)
                VALUES (?, 1, ?, ?, 'E', 'FACIL', ?, ?) RETURNING id
                """, Long.class, 2019 + i, 32001 + i, arquivo, monitor, monitor);
            banco.update("INSERT INTO questao_tema (questao_id, tema_id) VALUES (?, ?)", questao, algebra);
        }
    }

    long conta(String conta, String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Conta web do T08', ?, ?, 'hash-teste', false) RETURNING id
            """, Long.class, conta, perfil);
    }

    long matricular(long usuario) {
        return banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) VALUES (?, ?, '2026-03-01') RETURNING id
            """, Long.class, usuario, edicao);
    }

    long tema(String nome, boolean ativo) {
        return banco.queryForObject("""
            INSERT INTO tema (nome, ativo, criado_por_id, atualizado_por_id) VALUES (?, ?, ?, ?) RETURNING id
            """, Long.class, nome, ativo, monitor, monitor);
    }

    RequestPostProcessor aluno() { return user(login).roles("ALUNO"); }

    MockHttpServletRequestBuilder pedido(String quantidade) {
        return post(ROTA).param("temas", String.valueOf(algebra)).param("dificuldade", "FACIL").param("quantidade", quantidade);
    }

    int simulados() {
        return banco.queryForObject("SELECT count(*) FROM atividade WHERE participacao_destinataria_id = ?",
            Integer.class, participacao);
    }

    @Test
    void alunoVeFormularioComTemasAtivosEDificuldades() throws Exception {
        tema("<b>Negrito</b> " + UUID.randomUUID(), true);
        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(status().isOk()).andExpect(view().name("simulado/simulados"))
            .andExpect(content().string(containsString(nomeAlgebra)))
            .andExpect(content().string(not(containsString(nomeInativo))))
            .andExpect(content().string(containsString("Moderada")))
            .andExpect(content().string(containsString("class=\"campos campos-gerar-simulado\"")))
            .andExpect(content().string(containsString("<details class=\"seletor-temas\">")))
            .andExpect(content().string(containsString("<select name=\"dificuldade\" required>")))
            .andExpect(content().string(not(containsString("type=\"radio\""))))
            .andExpect(content().string(containsString("min=\"1\" max=\"20\" value=\"10\"")))
            .andExpect(content().string(containsString("Você ainda não gerou simulados.")))
            .andExpect(content().string(containsString("&lt;b&gt;Negrito")))
            .andExpect(content().string(not(containsString("<b>Negrito</b>"))))
            .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    void geraPeloFormularioEAbreOSimuladoNaOrdemGravada() throws Exception {
        String destino = mvc.perform(pedido("4").with(aluno()).with(csrf()))
            .andExpect(status().is3xxRedirection())
            .andExpect(flash().attribute("aviso", "Simulado gerado."))
            .andReturn().getResponse().getRedirectedUrl();
        long id = banco.queryForObject("SELECT id FROM atividade WHERE participacao_destinataria_id = ?", Long.class, participacao);
        assertEquals(ROTA + "/" + id, destino);
        List<String> origensNaOrdem = banco.queryForList("""
            SELECT 'Origem: questão ' || q.numero_original || ' da OBMEP' || chr(160) || q.ano
            FROM atividade_questao aq JOIN questao q ON q.id = aq.questao_id
            WHERE aq.atividade_id = ? ORDER BY aq.ordem
            """, String.class, id);

        mvc.perform(get(destino).with(aluno()))
            .andExpect(status().isOk()).andExpect(view().name("simulado/simulado"))
            .andExpect(content().string(containsString("Simulado de " + nomeAlgebra)))
            .andExpect(content().string(containsString("Dificuldade: Fácil.")))
            .andExpect(content().string(containsString("4 questões · gerado em 29/11/2026 10:00")))
            .andExpect(content().string(stringContainsInOrder(origensNaOrdem)))
            .andExpect(content().string(containsString("Questão 4")))
            .andExpect(content().string(containsString("1ª\u00A0fase · Nível\u00A03")))
            .andExpect(content().string(not(containsString("Questão 5"))))
            .andExpect(content().string(not(containsString("abarito"))));

        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(content().string(containsString("href=\"/simulados/" + id + "\"")))
            .andExpect(content().string(containsString("4 questões · gerado em 29/11/2026 10:00")))
            .andExpect(content().string(not(containsString("Você ainda não gerou simulados."))));

        mvc.perform(get("/estudo/plano-semanal").with(aluno())).andExpect(status().isOk())
            .andExpect(content().string(containsString("href=\"" + destino + "\"")))
            .andExpect(content().string(containsString("Gerado em 29/11/2026 10:00")))
            .andExpect(content().string(not(containsString("Você ainda não gerou simulados nesta edição"))));
    }

    @Test
    void acervoInsuficienteMostraAMensagemEMantemAsEscolhas() throws Exception {
        mvc.perform(pedido("5").with(aluno()).with(csrf()))
            .andExpect(status().isOk()).andExpect(view().name("simulado/simulados"))
            .andExpect(content().string(containsString(
                "O acervo tem só 4 questões para esses temas e essa dificuldade. Escolha até 4 ou mude os filtros.")))
            .andExpect(content().string(containsString("value=\"" + algebra + "\" aria-label=\"" + nomeAlgebra
                + "\" checked=\"checked\"")))
            .andExpect(content().string(containsString("value=\"FACIL\" selected=\"selected\"")))
            .andExpect(content().string(containsString("value=\"5\"")));
        assertEquals(0, simulados());
    }

    @Test
    void pedidoSemTemaMostraOErro() throws Exception {
        mvc.perform(post(ROTA).with(aluno()).with(csrf()).param("dificuldade", "FACIL").param("quantidade", "2"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Escolha pelo menos um tema.")));
        assertEquals(0, simulados());
    }

    @Test
    void outroAlunoNaoEncontraOSimulado() throws Exception {
        long id = geracao.gerar(login, new GeracaoSimulado.Pedido(List.of(algebra), FACIL, 2));
        String outro = "outro-simulado-" + UUID.randomUUID();
        matricular(conta(outro, "ALUNO"));
        mvc.perform(get(ROTA + "/{id}", id).with(user(outro).roles("ALUNO"))).andExpect(status().isNotFound());
        mvc.perform(get(ROTA).with(user(outro).roles("ALUNO")))
            .andExpect(status().isOk())
            .andExpect(content().string(not(containsString("/simulados/" + id))));
        mvc.perform(get(ROTA + "/{id}", id).with(aluno())).andExpect(status().isOk());
        mvc.perform(get(ROTA + "/{id}", Long.MAX_VALUE).with(aluno())).andExpect(status().isNotFound());
    }

    @Test
    void protegeRotasPorPerfilPrimeiroAcessoECsrf() throws Exception {
        mvc.perform(get(ROTA)).andExpect(status().is3xxRedirection());
        mvc.perform(get(ROTA).with(user("monitor").roles("MONITOR"))).andExpect(status().isForbidden());
        mvc.perform(get(ROTA).with(user("professor").roles("PROFESSOR"))).andExpect(status().isForbidden());
        mvc.perform(get(ROTA + "/1").with(user("professor").roles("PROFESSOR"))).andExpect(status().isForbidden());
        mvc.perform(get(ROTA).with(user(login).authorities(new SimpleGrantedAuthority("TROCAR_SENHA"))))
            .andExpect(redirectedUrl("/trocar-senha"));
        mvc.perform(pedido("2").with(aluno())).andExpect(status().isForbidden());
        mvc.perform(pedido("2").with(user("monitor").roles("MONITOR")).with(csrf())).andExpect(status().isForbidden());
        assertEquals(0, simulados());
    }

    @Test
    void semMatriculaAtivaMostraAvisoERecusaAGeracao() throws Exception {
        banco.update("UPDATE participacao_aluno SET ativo = false WHERE id = ?", participacao);
        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Você ainda não tem uma matrícula ativa")))
            .andExpect(content().string(not(containsString("Gerar simulado</button>"))));
        mvc.perform(pedido("2").with(aluno()).with(csrf())).andExpect(status().isForbidden());
        assertEquals(0, simulados());
    }

    @Test
    void inicioOfereceAtalhoSomenteAoAluno() throws Exception {
        mvc.perform(get("/estudo/plano-semanal").with(aluno()))
            .andExpect(content().string(containsString("href=\"/simulados\"")))
            .andExpect(content().string(not(containsString("Simulados recentes"))));
        mvc.perform(get("/").with(user("monitor").roles("MONITOR")))
            .andExpect(content().string(not(containsString("href=\"/simulados\""))));
    }

    @Test
    void planoListaOsTresSimuladosDisponiveisMaisRecentesDaMesmaMatricula() throws Exception {
        var pedido = new GeracaoSimulado.Pedido(List.of(algebra), FACIL, 2);
        long anterior = geracao.gerar(login, pedido);
        long edicaoAtual = banco.queryForObject("""
            INSERT INTO edicao (ano, data_inicio)
            SELECT ano + 1, '2026-11-29'::date FROM edicao WHERE id = ? RETURNING id
            """, Long.class, edicao);
        banco.update("INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) VALUES (?, ?, '2026-11-29')",
            aluno, edicaoAtual);
        String outroLogin = "outro-painel-simulado-" + UUID.randomUUID();
        banco.update("INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) VALUES (?, ?, '2026-11-29')",
            conta(outroLogin, "ALUNO"), edicaoAtual);

        long maisAntigo = geracao.gerar(login, pedido);
        long segundo = geracao.gerar(login, pedido);
        long terceiro = geracao.gerar(login, pedido);
        long quarto = geracao.gerar(login, pedido);
        long inativo = geracao.gerar(login, pedido);
        long deOutraConta = geracao.gerar(outroLogin, pedido);
        banco.update("UPDATE atividade SET estado = 'INATIVA' WHERE id = ?", inativo);
        banco.update("UPDATE atividade SET criado_em = criado_em + interval '1 minute' WHERE id = ?", segundo);

        mvc.perform(get("/estudo/plano-semanal").with(aluno()).param("login", outroLogin)).andExpect(status().isOk())
            .andExpect(content().string(stringContainsInOrder(linkSimulado(segundo), linkSimulado(quarto), linkSimulado(terceiro))))
            .andExpect(content().string(not(containsString(linkSimulado(maisAntigo)))))
            .andExpect(content().string(not(containsString(linkSimulado(anterior)))))
            .andExpect(content().string(not(containsString(linkSimulado(inativo)))))
            .andExpect(content().string(not(containsString(linkSimulado(deOutraConta)))));

        banco.update("UPDATE participacao_aluno SET ativo = false WHERE usuario_id = ?", aluno);
        mvc.perform(get("/estudo/plano-semanal").with(aluno())).andExpect(status().isOk())
            .andExpect(content().string(not(containsString("Simulados recentes"))))
            .andExpect(content().string(not(containsString(ROTA + "/"))));
    }

    private String linkSimulado(long id) {
        return "href=\"" + ROTA + "/" + id + "\"";
    }
}
