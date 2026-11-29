package io.github.obmepplataforma.usuario;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class RedefinicaoWebTests {
    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    @Autowired PasswordEncoder encoder;
    MockMvc mvc;
    final String sufixo = UUID.randomUUID().toString();
    final String professor = "prof-" + sufixo;
    final String monitor = "mon-" + sufixo;
    final String aluno = "alu-" + sufixo;
    final String anterior = UUID.randomUUID().toString();
    long professorId, monitorId, alunoId;
    Long edicao;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        String hash = encoder.encode(anterior);
        professorId = criar(professor, "PROFESSOR", hash);
        monitorId = criar(monitor, "MONITOR", hash);
        alunoId = criar(aluno, "ALUNO", hash);
    }

    long criar(String login, String perfil, String hash) {
        return banco.queryForObject("""
            insert into usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            values (?, ?, ?, ?, false) returning id
            """, Long.class, login, login, perfil, hash);
    }

    @AfterEach
    void limpar() {
        if (edicao != null) {
            banco.update("delete from vinculo_monitor where edicao_id = ?", edicao);
            banco.update("delete from participacao_aluno where edicao_id = ?", edicao);
            banco.update("delete from edicao where id = ?", edicao);
        }
        banco.update("delete from usuario where login in (?, ?, ?)", professor, monitor, aluno);
    }

    MockHttpSession entrar(String login, String senha, String destino) throws Exception {
        return (MockHttpSession) mvc.perform(post("/login").with(csrf()).param("username", login).param("password", senha))
            .andExpect(redirectedUrl(destino)).andReturn().getRequest().getSession(false);
    }

    @Test
    void professorRedefineMonitorQueSaiDasSessoesAnterioresETrocaATemporaria() throws Exception {
        var gestao = entrar(professor, anterior, "/");
        var sessaoAnterior = entrar(monitor, anterior, "/");
        String detalhe = "/gestao/monitores/" + monitorId;
        String rota = detalhe + "/redefinir-senha";
        mvc.perform(get("/gestao/monitores").session(gestao))
            .andExpect(content().string(containsString("href=\"" + detalhe + "\"")))
            .andExpect(content().string(not(containsString(rota))));
        mvc.perform(get(detalhe).session(gestao)).andExpect(content().string(containsString(rota)));
        mvc.perform(post(rota).session(gestao)).andExpect(status().isForbidden());
        var resultado = mvc.perform(post(rota).session(gestao).with(csrf()))
            .andExpect(status().isOk()).andExpect(view().name("usuario/senha-temporaria"))
            .andExpect(content().string(containsString("Senha redefinida")))
            .andExpect(model().attribute("voltar", detalhe))
            .andExpect(header().string("Cache-Control", containsString("no-store"))).andReturn();
        var credencial = (CredencialTemporaria) resultado.getModelAndView().getModel().get("credencial");
        String temporaria = credencial.senhaTemporaria();
        assertTrue(resultado.getResponse().getContentAsString().contains(temporaria));
        assertEquals(monitor, credencial.login());
        String hash = banco.queryForObject("select senha_hash from usuario where id = ? and deve_trocar_senha",
            String.class, monitorId);
        assertTrue(encoder.matches(temporaria, hash));

        mvc.perform(get("/").session(sessaoAnterior)).andExpect(redirectedUrl("/login"));
        assertTrue(sessaoAnterior.isInvalid());
        mvc.perform(get(detalhe).session(gestao)).andExpect(content().string(not(containsString(temporaria))));
        entrar(monitor, anterior, "/login?erro");
        var troca = entrar(monitor, temporaria, "/trocar-senha");
        mvc.perform(get("/gestao/alunos").session(troca)).andExpect(redirectedUrl("/trocar-senha"));
        String definitiva = UUID.randomUUID().toString();
        mvc.perform(post("/trocar-senha").session(troca).with(csrf())
                .param("atual", temporaria).param("nova", definitiva).param("confirmacao", definitiva))
            .andExpect(redirectedUrl("/login?senha-alterada"));
        entrar(monitor, temporaria, "/login?erro");
        var novaSessao = entrar(monitor, definitiva, "/");
        mvc.perform(get("/gestao/alunos").session(novaSessao)).andExpect(status().isOk());
    }

    @Test
    void professorPodeRedefinirAlunoSemEdicaoEMonitorPrecisaDeVinculo() throws Exception {
        String rota = "/gestao/alunos/" + alunoId + "/redefinir-senha";
        var equipe = user(professor).roles("PROFESSOR");
        var bolsista = user(monitor).roles("MONITOR");
        mvc.perform(get("/gestao/alunos/{id}", alunoId).with(bolsista)).andExpect(content().string(not(containsString(rota))));
        mvc.perform(post(rota).with(bolsista).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(get("/gestao/alunos/{id}", alunoId).with(equipe)).andExpect(content().string(containsString(rota)));
        mvc.perform(post(rota).with(equipe).with(csrf())).andExpect(view().name("usuario/senha-temporaria"));
    }

    @Test
    void monitorVeAcaoNoAlunoDaSuaEdicao() throws Exception {
        edicao = banco.queryForObject("insert into edicao (ano, data_inicio) values (?, ?) returning id",
            Long.class, ThreadLocalRandom.current().nextInt(9000, 9900), Edicao.hoje());
        banco.update("insert into participacao_aluno (usuario_id, edicao_id, data_entrada) values (?, ?, ?)", alunoId, edicao, Edicao.hoje());
        banco.update("insert into vinculo_monitor (usuario_id, edicao_id, data_inicio) values (?, ?, ?)", monitorId, edicao, Edicao.hoje());
        String rota = "/gestao/alunos/" + alunoId + "/redefinir-senha";
        var bolsista = user(monitor).roles("MONITOR");
        mvc.perform(get("/gestao/alunos/{id}", alunoId).with(bolsista)).andExpect(content().string(containsString(rota)));
        mvc.perform(post(rota).with(bolsista).with(csrf())).andExpect(view().name("usuario/senha-temporaria"));
    }

    @Test
    void recusaAlunosContasInativasETrocaDePerfilNaRota() throws Exception {
        String rota = "/gestao/alunos/{id}/redefinir-senha";
        var equipe = user(professor).roles("PROFESSOR");
        var bolsista = user(monitor).roles("MONITOR");
        mvc.perform(post(rota, alunoId).with(csrf())).andExpect(status().is3xxRedirection());
        mvc.perform(post(rota, alunoId).with(user(aluno).roles("ALUNO")).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post("/gestao/monitores/{id}/redefinir-senha", monitorId).with(bolsista).with(csrf()))
            .andExpect(status().isForbidden());
        mvc.perform(post(rota, monitorId).with(bolsista).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(rota, professorId).with(equipe).with(csrf())).andExpect(status().isForbidden());
        banco.update("update usuario set ativo = false where id = ?", alunoId);
        mvc.perform(post(rota, alunoId).with(equipe).with(csrf())).andExpect(status().isForbidden());
        assertEquals(3, banco.queryForObject("select count(*) from usuario where id in (?, ?, ?) and not deve_trocar_senha",
            Integer.class, professorId, monitorId, alunoId));
    }
}
