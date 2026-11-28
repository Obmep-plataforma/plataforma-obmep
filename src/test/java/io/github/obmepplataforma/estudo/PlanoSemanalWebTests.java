package io.github.obmepplataforma.estudo;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@Transactional
@Import(PlanejamentoTests.Tempo.class)
class PlanoSemanalWebTests {
    static final String ROTA = "/estudo/plano-semanal";
    static final String SEMANA = "2026-11-23";
    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    @Autowired EntityManager jpa;
    @Autowired Planejamento planejamento;
    MockMvc mvc;
    String login = "web-plano-" + UUID.randomUUID();
    long usuario;
    long participacao;
    long tema;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        usuario = banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Aluno teste web', ?, 'ALUNO', 'hash-teste', false) RETURNING id
            """, Long.class, login);
        long edicao = banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-03-01') RETURNING id",
            Long.class, 3000 + (int) (Math.random() * 2000));
        participacao = banco.queryForObject("INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) VALUES (?, ?, '2026-03-01') RETURNING id",
            Long.class, usuario, edicao);
        tema = banco.queryForObject("INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?) RETURNING id",
            Long.class, "Geometria " + UUID.randomUUID(), usuario, usuario);
    }

    RequestPostProcessor aluno() { return user(login).roles("ALUNO"); }

    @Test
    void renderizaSeteDiasEmPortuguesEEstadoVazio() throws Exception {
        mvc.perform(get(ROTA).with(aluno()).param("semana", "2026-11-29"))
            .andExpect(status().isOk()).andExpect(view().name("estudo/plano-semanal"))
            .andExpect(content().string(containsString("Sem planejamento para esta semana")))
            .andExpect(content().string(containsString("segunda-feira")))
            .andExpect(content().string(containsString("domingo")))
            .andExpect(content().string(containsString("23/11/2026 a 29/11/2026")))
            .andExpect(content().string(containsString("semana=2026-11-16")))
            .andExpect(content().string(containsString("value=\"2026-11-23\"")))
            .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    void inicioOfereceAtalhoSomenteAoAluno() throws Exception {
        mvc.perform(get("/").with(aluno())).andExpect(status().isOk())
            .andExpect(content().string(containsString("href=\"" + ROTA + "\"")));
        mvc.perform(get("/").with(user(login).roles("MONITOR"))).andExpect(status().isOk())
            .andExpect(content().string(not(containsString("href=\"" + ROTA + "\""))));
    }

    @Test
    void formularioCriaItemComTemaMarcaDesmarcaERecarrega() throws Exception {
        mvc.perform(post(ROTA + "/itens").with(aluno()).with(csrf())
                .param("semana", SEMANA).param("dia", "2026-11-29")
                .param("descricao", "Revisar figuras").param("temaId", String.valueOf(tema)))
            .andExpect(redirectedUrl(ROTA + "?semana=" + SEMANA));
        jpa.flush(); jpa.clear();
        long item = banco.queryForObject("SELECT id FROM item_plano WHERE plano_semanal_id IN (SELECT id FROM plano_semanal WHERE participacao_aluno_id = ?)", Long.class, participacao);
        mvc.perform(post(ROTA + "/itens/{id}/conclusao", item).with(aluno()).with(csrf())
                .param("semana", SEMANA).param("concluido", "true"))
            .andExpect(redirectedUrl(ROTA + "?semana=" + SEMANA));
        jpa.flush(); jpa.clear();
        mvc.perform(get(ROTA).with(aluno()).param("semana", SEMANA))
            .andExpect(content().string(containsString("1 de 1 itens concluídos")))
            .andExpect(content().string(containsString("28/11/2026 23:30")))
            .andExpect(content().string(containsString("Revisar figuras")))
            .andExpect(content().string(containsString("Marcar como pendente")));
        mvc.perform(post(ROTA + "/itens/{id}/conclusao", item).with(aluno()).with(csrf())
                .param("semana", SEMANA).param("concluido", "false"))
            .andExpect(status().is3xxRedirection());
        jpa.flush(); jpa.clear();
        mvc.perform(get(ROTA).with(aluno()).param("semana", SEMANA))
            .andExpect(content().string(containsString("0 de 1 itens concluídos")));
    }

    @Test
    void mostraErroMantemFormularioEEscapaTextoDoAluno() throws Exception {
        mvc.perform(post(ROTA + "/itens").with(aluno()).with(csrf())
                .param("semana", SEMANA).param("dia", "2026-12-01").param("descricao", "Preservar texto"))
            .andExpect(status().isOk()).andExpect(model().attributeExists("erro"))
            .andExpect(content().string(containsString("Preservar texto")));
        planejamento.adicionar(login, LocalDate.parse(SEMANA), LocalDate.parse(SEMANA), "<script>alert(1)</script>", null);
        jpa.flush(); jpa.clear();
        mvc.perform(get(ROTA).with(aluno()).param("semana", SEMANA))
            .andExpect(content().string(containsString("&lt;script&gt;")))
            .andExpect(content().string(not(containsString("<script>alert(1)</script>"))));
    }

    @Test
    void protegeRotasPorPerfilPrimeiroAcessoECsrf() throws Exception {
        mvc.perform(get(ROTA)).andExpect(status().is3xxRedirection());
        mvc.perform(get(ROTA).with(user("monitor").roles("MONITOR"))).andExpect(status().isForbidden());
        mvc.perform(get(ROTA).with(user("professor").roles("PROFESSOR"))).andExpect(status().isForbidden());
        mvc.perform(get(ROTA).with(user(login).authorities(new SimpleGrantedAuthority("TROCAR_SENHA"))))
            .andExpect(redirectedUrl("/trocar-senha"));
        mvc.perform(post(ROTA + "/itens").with(aluno()).param("semana", SEMANA)
                .param("dia", SEMANA).param("descricao", "Sem CSRF"))
            .andExpect(status().isForbidden());
        mvc.perform(post(ROTA + "/itens").with(user("monitor").roles("MONITOR")).with(csrf())
                .param("semana", SEMANA).param("dia", SEMANA).param("descricao", "Negado"))
            .andExpect(status().isForbidden());
    }

    @Test
    void naoPermiteAlterarItemAlheioPelaUrl() throws Exception {
        planejamento.adicionar(login, LocalDate.parse(SEMANA), LocalDate.parse(SEMANA), "Privado", null);
        jpa.flush(); jpa.clear();
        long id = banco.queryForObject("SELECT id FROM item_plano WHERE plano_semanal_id IN (SELECT id FROM plano_semanal WHERE participacao_aluno_id = ?)", Long.class, participacao);
        String outro = "outro-web-" + UUID.randomUUID();
        long outroId = banco.queryForObject("INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha) VALUES ('Outro', ?, 'ALUNO', 'hash', false) RETURNING id", Long.class, outro);
        banco.update("INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) SELECT ?, edicao_id, data_entrada FROM participacao_aluno WHERE id = ?", outroId, participacao);
        mvc.perform(post(ROTA + "/itens/{id}/conclusao", id).with(user(outro).roles("ALUNO")).with(csrf())
                .param("semana", SEMANA).param("concluido", "true"))
            .andExpect(status().isForbidden());
        assertNull(banco.queryForObject("SELECT concluido_em FROM item_plano WHERE id = ?", Object.class, id));
    }

    @Test
    void semanaPassadaOcultaFormulariosERecusaPostDireto() throws Exception {
        mvc.perform(get(ROTA).with(aluno()).param("semana", "2026-11-16"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("somente para consulta")))
            .andExpect(content().string(not(containsString("Adicionar ao plano"))));
        mvc.perform(post(ROTA + "/itens").with(aluno()).with(csrf())
                .param("semana", "2026-11-16").param("dia", "2026-11-16").param("descricao", "Passado"))
            .andExpect(model().attributeExists("erro"));
    }

    @Test
    void matriculaOuContaInativaBloqueiaEscritaMesmoComSessaoExistente() throws Exception {
        banco.update("UPDATE participacao_aluno SET ativo = false WHERE id = ?", participacao);
        mvc.perform(get(ROTA).with(aluno())).andExpect(status().isOk())
            .andExpect(content().string(containsString("Você ainda não tem uma matrícula ativa")));
        mvc.perform(post(ROTA + "/itens").with(aluno()).with(csrf())
                .param("semana", SEMANA).param("dia", SEMANA).param("descricao", "Negado"))
            .andExpect(status().isForbidden());
        banco.update("UPDATE participacao_aluno SET ativo = true WHERE id = ?", participacao);
        banco.update("UPDATE usuario SET ativo = false WHERE id = ?", usuario);
        mvc.perform(post(ROTA + "/itens").with(aluno()).with(csrf())
                .param("semana", SEMANA).param("dia", SEMANA).param("descricao", "Negado"))
            .andExpect(status().isForbidden());
    }
}
