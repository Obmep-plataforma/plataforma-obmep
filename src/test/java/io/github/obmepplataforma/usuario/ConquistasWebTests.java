package io.github.obmepplataforma.usuario;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@Transactional
class ConquistasWebTests {
    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    MockMvc mvc;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
    }

    @Test
    void exibeOrientacaoParaAlunoAindaSemConquistasEExigeAutenticacao() throws Exception {
        mvc.perform(get("/minha-conta")).andExpect(redirectedUrl("/login"));

        String login = criarAluno();
        mvc.perform(get("/minha-conta").with(user(login).roles("ALUNO")))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Você ainda não tem conquistas.")))
            .andExpect(content().string(containsString("href=\"/estudo/diagnostico\"")))
            .andExpect(content().string(containsString("href=\"/simulados\"")));
    }

    @Test
    void exibeConquistaComDataAoRecarregarEApenasParaSeuTitular() throws Exception {
        String login = criarAluno();
        long aluno = banco.queryForObject("SELECT id FROM usuario WHERE login = ?", Long.class, login);
        long edicao = banco.queryForObject("""
            INSERT INTO edicao (ano, data_inicio, data_fim)
            VALUES (2025, DATE '2025-01-01', DATE '2025-12-31') RETURNING id
            """, Long.class);
        long participacao = banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada)
            VALUES (?, ?, DATE '2025-01-01') RETURNING id
            """, Long.class, aluno, edicao);
        banco.update("""
            INSERT INTO diagnostico (participacao_aluno_id, estado, concluido_em)
            VALUES (?, 'CONCLUIDO', TIMESTAMPTZ '2025-11-30 01:30:00+00')
            """, participacao);

        for (int acesso = 0; acesso < 2; acesso++) {
            mvc.perform(get("/minha-conta").with(user(login).roles("ALUNO")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("conquistas", hasSize(1)))
                .andExpect(content().string(containsString("<strong>Primeiro diagnóstico</strong>")))
                .andExpect(content().string(containsString("<time datetime=\"2025-11-29\">29/11/2025</time>")))
                .andExpect(content().string(not(containsString("Você ainda não tem conquistas."))));
        }

        mvc.perform(get("/minha-conta").param("aluno", Long.toString(aluno))
                .with(user(criarAluno()).roles("ALUNO")))
            .andExpect(status().isOk())
            .andExpect(content().string(not(containsString("Primeiro diagnóstico"))))
            .andExpect(content().string(containsString("Você ainda não tem conquistas.")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"MONITOR", "PROFESSOR"})
    void ocultaConquistasNaContaDaEquipe(String perfil) throws Exception {
        mvc.perform(get("/minha-conta").with(user("equipe").roles(perfil)))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Minha conta")))
            .andExpect(content().string(not(containsString("titulo-conquistas"))));
    }

    @Test
    void exigeTrocaDaSenhaTemporariaAntesDeMostrarConquistas() throws Exception {
        mvc.perform(get("/minha-conta").with(user("primeiro-acesso")
                .authorities(new SimpleGrantedAuthority(Contas.PRIMEIRO_ACESSO))))
            .andExpect(redirectedUrl("/trocar-senha"));
    }

    private String criarAluno() {
        String login = "conquistas-web-" + UUID.randomUUID();
        banco.update("""
            INSERT INTO usuario (login, nome, perfil, senha_hash, deve_trocar_senha)
            VALUES (?, 'Aluno de teste', 'ALUNO', 'hash-teste', false)
            """, login);
        return login;
    }
}
