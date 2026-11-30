package io.github.obmepplataforma.questao;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class TemasWebTests {
    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    MockMvc mvc;
    String login = "t05-web-" + UUID.randomUUID();
    String nome = "Geometria " + UUID.randomUUID();

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        banco.update("insert into usuario (login, nome, perfil, senha_hash, deve_trocar_senha) "
                + "values (?, 'Teste', 'MONITOR', 'teste', false)", login);
    }

    @AfterEach
    void limpar() {
        banco.update("delete from tema where criado_por_id = (select id from usuario where login = ?)", login);
        banco.update("delete from usuario where login = ?", login);
    }

    @Test
    void monitorMantemTemaPelasTelas() throws Exception {
        var monitor = user(login).roles("MONITOR");
        mvc.perform(get("/").with(monitor)).andExpect(content().string(containsString("href=\"/temas\"")));
        mvc.perform(get("/temas/novo").with(monitor))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
        mvc.perform(post("/temas").with(monitor).with(csrf()).param("nome", nome))
                .andExpect(redirectedUrl("/temas"));
        long id = banco.queryForObject("select id from tema where nome = ?", Long.class, nome);
        mvc.perform(get("/temas/{id}/editar", id).with(monitor))
                .andExpect(content().string(containsString("value=\"" + nome + "\"")));
        mvc.perform(post("/temas/{id}", id).with(monitor).with(csrf())
                .param("nome", nome).param("descricao", "Figuras planas"))
                .andExpect(redirectedUrl("/temas"));
        mvc.perform(post("/temas/{id}/situacao", id).with(monitor).with(csrf()).param("ativo", "false"))
                .andExpect(redirectedUrl("/temas"));
        mvc.perform(get("/temas").with(monitor))
                .andExpect(content().string(containsString("Reativar " + nome)));
        mvc.perform(post("/temas/{id}/situacao", id).with(monitor).with(csrf()).param("ativo", "true"))
                .andExpect(redirectedUrl("/temas"));
        assertEquals("Figuras planas", banco.queryForObject(
                "select descricao from tema where id = ? and ativo", String.class, id));
    }

    @Test
    void professorRecebeErroDeDuplicidadeSemAlterarOCadastro() throws Exception {
        banco.update("update usuario set perfil = 'PROFESSOR' where login = ?", login);
        var professor = user(login).roles("PROFESSOR");
        mvc.perform(post("/temas").with(professor).with(csrf()).param("nome", nome))
                .andExpect(redirectedUrl("/temas"));
        mvc.perform(post("/temas").with(professor).with(csrf()).param("nome", nome.toUpperCase(Locale.ROOT)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Já existe um tema com esse nome.")));
        String segundo = "Segundo " + UUID.randomUUID();
        mvc.perform(post("/temas").with(professor).with(csrf()).param("nome", segundo))
                .andExpect(redirectedUrl("/temas"));
        long id = banco.queryForObject("select id from tema where nome = ?", Long.class, segundo);
        mvc.perform(post("/temas/{id}", id).with(professor).with(csrf()).param("nome", nome))
                .andExpect(content().string(containsString("Já existe um tema com esse nome.")));
        assertEquals(segundo, banco.queryForObject("select nome from tema where id = ?", String.class, id));
        mvc.perform(get("/temas/-1/editar").with(professor)).andExpect(status().isNotFound());
    }

    @Test
    void protegeConsultasEAlteracoesMesmoPorUrlDireta() throws Exception {
        var aluno = user("aluno").roles("ALUNO");
        mvc.perform(get("/estudo/plano-semanal").with(aluno))
            .andExpect(content().string(not(containsString("href=\"/temas\""))));
        mvc.perform(get("/temas")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/temas").with(aluno)).andExpect(status().isForbidden());
        mvc.perform(get("/temas/novo").with(aluno)).andExpect(status().isForbidden());
        mvc.perform(get("/temas/1/editar").with(aluno)).andExpect(status().isForbidden());
        mvc.perform(post("/temas").with(aluno).with(csrf()).param("nome", nome))
                .andExpect(status().isForbidden());
        mvc.perform(post("/temas/1").with(aluno).with(csrf()).param("nome", nome))
                .andExpect(status().isForbidden());
        mvc.perform(post("/temas/1/situacao").with(aluno).with(csrf()).param("ativo", "false"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/temas").with(user(login).roles("MONITOR")).param("nome", nome))
                .andExpect(status().isForbidden());
        mvc.perform(get("/temas").with(user(login).authorities(new SimpleGrantedAuthority("TROCAR_SENHA"))))
                .andExpect(redirectedUrl("/trocar-senha"));
    }
}
