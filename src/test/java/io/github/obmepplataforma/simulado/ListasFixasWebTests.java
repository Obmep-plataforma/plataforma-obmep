package io.github.obmepplataforma.simulado;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@Transactional
class ListasFixasWebTests {
    private static final String ROTA = "/gestao/listas";

    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    @Autowired ListasFixas listas;
    MockMvc mvc;
    CenarioListas cenario;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        cenario = new CenarioListas(banco);
    }

    @Test
    void publicaPeloAcervoEReabreOResultadoNaOrdemEnviada() throws Exception {
        mvc.perform(get("/questoes").with(monitor()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("href=\"" + ROTA + "\"")));
        mvc.perform(get(ROTA).with(monitor()))
            .andExpect(content().string(containsString("Nenhuma lista foi publicada")))
            .andExpect(content().string(containsString("href=\"" + ROTA + "/nova\"")));
        mvc.perform(get(ROTA + "/nova").with(monitor()))
            .andExpect(status().isOk()).andExpect(view().name("lista/formulario"))
            .andExpect(content().string(containsString("name=\"_csrf\"")))
            .andExpect(content().string(containsString("data-detalhe=\"/questoes/" + cenario.primeira + "\"")))
            .andExpect(content().string(containsString("data-rotulo=\"Questão 101 · OBMEP 2024")))
            .andExpect(content().string(not(containsString("Questão 103"))));

        var publicacao = mvc.perform(pedido(cenario.edicao).with(monitor()).with(csrf()))
            .andExpect(status().is3xxRedirection())
            .andExpect(flash().attribute("sucesso", "Lista publicada."))
            .andReturn();
        String destino = publicacao.getResponse().getRedirectedUrl();
        mvc.perform(get(destino).with(monitor()).flashAttrs(publicacao.getFlashMap()))
            .andExpect(status().isOk()).andExpect(view().name("lista/lista"))
            .andExpect(content().string(containsString("Lista publicada.")))
            .andExpect(content().string(containsString("Preparação semanal")))
            .andExpect(content().string(stringContainsInOrder(List.of("Questão 102", "Questão 101"))));
        mvc.perform(get(ROTA).with(monitor()))
            .andExpect(content().string(containsString("href=\"" + destino + "\"")))
            .andExpect(content().string(containsString("2 questões")));
        assertEquals(1, cenario.publicadas());
    }

    @Test
    void impedeAcessoDeAlunoEPostSemCsrf() throws Exception {
        String login = "aluno-t18-" + UUID.randomUUID();
        cenario.conta(login, "ALUNO");
        var aluno = user(login).roles("ALUNO");

        mvc.perform(get(ROTA).with(aluno)).andExpect(status().isForbidden());
        mvc.perform(pedido(cenario.edicao).with(aluno).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(pedido(cenario.edicao).with(monitor())).andExpect(status().isForbidden());
        assertEquals(0, cenario.publicadas());
    }

    @Test
    void monitorNaoVeNemPublicaListasEmOutraEdicao() throws Exception {
        long id = listas.publicar(cenario.professor, new ListasFixas.Pedido(
            cenario.outraEdicao, "Lista de outra edição", "", List.of(cenario.primeira)));
        mvc.perform(get(ROTA).with(monitor()))
            .andExpect(content().string(not(containsString("Lista de outra edição"))));
        mvc.perform(get(ROTA + "/" + id).with(monitor())).andExpect(status().isNotFound());
        mvc.perform(get(ROTA + "/" + id).with(user(cenario.professor).roles("PROFESSOR")))
            .andExpect(status().isOk());
        mvc.perform(pedido(cenario.outraEdicao).with(monitor()).with(csrf())).andExpect(status().isForbidden());
        assertEquals(1, cenario.publicadas());
    }

    @Test
    void mantemTituloEDescricaoSeQuestaoForRetiradaAntesDePublicar() throws Exception {
        banco.update("UPDATE questao SET ativo = false WHERE id = ?", cenario.segunda);

        mvc.perform(pedido(cenario.edicao).with(monitor()).with(csrf()))
            .andExpect(status().isBadRequest()).andExpect(view().name("lista/formulario"))
            .andExpect(content().string(containsString("saiu do acervo")))
            .andExpect(content().string(containsString("Preparação semanal")))
            .andExpect(content().string(containsString("Treino de revisão")))
            .andExpect(content().string(containsString("Questão 101")))
            .andExpect(content().string(not(containsString("Questão 102"))));
        assertEquals(0, cenario.publicadas());
    }

    private RequestPostProcessor monitor() {
        return user(cenario.monitor).roles("MONITOR");
    }

    private MockHttpServletRequestBuilder pedido(long edicao) {
        return post(ROTA).param("edicao", String.valueOf(edicao))
            .param("titulo", "Preparação semanal").param("descricao", "Treino de revisão")
            .param("questoes", String.valueOf(cenario.segunda), String.valueOf(cenario.primeira));
    }
}
