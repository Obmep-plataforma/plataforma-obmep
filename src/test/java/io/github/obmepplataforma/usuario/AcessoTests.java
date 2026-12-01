package io.github.obmepplataforma.usuario;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class AcessoTests {
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate banco;
    @Autowired PasswordEncoder encoder;
    MockMvc mvc;
    String login = "teste-" + UUID.randomUUID();
    String temporaria = UUID.randomUUID().toString();
    String nova = UUID.randomUUID().toString();

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        banco.update("insert into usuario (login,nome,senha_hash,perfil) values (?, ?, ?, 'PROFESSOR')",
                login, "Teste de acesso", encoder.encode(temporaria));
    }

    @AfterEach
    void limpar() {
        banco.update("delete from usuario where login = ?", login);
    }

    private MockHttpSession entrar(String senha, String destino) throws Exception {
        return (MockHttpSession) mvc.perform(post("/login").with(csrf())
                .param("username", login).param("password", senha))
            .andExpect(redirectedUrl(destino)).andReturn().getRequest().getSession(false);
    }

    @Test
    void carregaAparenciaNoLoginSemExibirOControle() throws Exception {
        mvc.perform(get("/login")).andExpect(status().isOk())
            .andExpect(content().string(containsString("<title>Entrar | Plataforma Delta</title>")))
            .andExpect(content().string(containsString("<p class=\"marca\">Plataforma Delta</p>")))
            .andExpect(content().string(not(containsString("data-alternar-aparencia"))))
            .andExpect(content().string(containsString("href=\"/css/aparencia.css\"")))
            .andExpect(content().string(containsString("src=\"/js/aparencia.js\"")));
        mvc.perform(get("/css/aparencia.css")).andExpect(status().isOk());
        mvc.perform(get("/js/aparencia.js")).andExpect(status().isOk());
        mvc.perform(get("/js/acesso.js")).andExpect(status().isOk());
    }

    @Test
    void exigeTrocaAntesDoAcessoEInvalidaASenhaAnterior() throws Exception {
        mvc.perform(get("/")).andExpect(status().is3xxRedirection());
        MockHttpSession sessao = entrar(temporaria, "/trocar-senha");
        mvc.perform(get("/").session(sessao)).andExpect(redirectedUrl("/trocar-senha"));
        mvc.perform(get("/trocar-senha").session(sessao)).andExpect(status().isOk())
            .andExpect(content().string(containsString("<p class=\"marca\">Plataforma Delta</p>")))
            .andExpect(content().string(containsString("data-alternar-aparencia")));
        mvc.perform(post("/trocar-senha").session(sessao)
                .param("atual", temporaria).param("nova", nova).param("confirmacao", nova))
            .andExpect(status().isForbidden());
        mvc.perform(post("/trocar-senha").session(sessao).with(csrf())
                .param("atual", temporaria).param("nova", nova).param("confirmacao", "diferente"))
            .andExpect(model().attributeExists("erro"))
            .andExpect(content().string(not(containsString(temporaria))))
            .andExpect(content().string(not(containsString(nova))));
        mvc.perform(post("/trocar-senha").session(sessao).with(csrf())
                .param("atual", temporaria).param("nova", nova).param("confirmacao", nova))
            .andExpect(redirectedUrl("/login?senha-alterada"));
        assertTrue(sessao.isInvalid());
        String hash = banco.queryForObject("select senha_hash from usuario where login = ?", String.class, login);
        assertTrue(encoder.matches(nova, hash));
        entrar(temporaria, "/login?erro");
        MockHttpSession definitiva = entrar(nova, "/");
        mvc.perform(get("/").session(definitiva)).andExpect(status().isOk())
            .andExpect(model().attribute("login", login))
            .andExpect(content().string(containsString(">Plataforma Delta</a>")))
            .andExpect(content().string(containsString("data-alternar-aparencia")));
        mvc.perform(post("/logout").session(definitiva).with(csrf())).andExpect(redirectedUrl("/login?saiu"));
        assertTrue(definitiva.isInvalid());
    }

    @Test
    void informaSenhaCurtaSemExporLimiteTecnico() throws Exception {
        MockHttpSession sessao = entrar(temporaria, "/trocar-senha");
        mvc.perform(post("/trocar-senha").session(sessao).with(csrf())
                .param("atual", temporaria).param("nova", "curta").param("confirmacao", "curta"))
            .andExpect(status().isOk())
            .andExpect(model().attribute("erro", "Use pelo menos 8 caracteres na nova senha."))
            .andExpect(content().string(not(containsString("72 bytes"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALUNO", "MONITOR"})
    void informaContaInativaComSenhaCorreta(String perfil) throws Exception {
        banco.update("update usuario set ativo = false, perfil = ? where login = ?", perfil, login);
        mvc.perform(post("/login").with(csrf()).param("username", login).param("password", temporaria))
            .andExpect(redirectedUrl("/login?conta-inativa")).andExpect(unauthenticated());
        mvc.perform(get("/login?conta-inativa")).andExpect(status().isOk())
            .andExpect(content().string(containsString("Sua conta foi inativada")));

        entrar(nova, "/login?erro");
        mvc.perform(post("/login").with(csrf()).param("username", "ausente-" + login).param("password", temporaria))
            .andExpect(redirectedUrl("/login?erro"));
    }
}
