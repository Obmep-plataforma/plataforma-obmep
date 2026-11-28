package io.github.obmepplataforma.usuario;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.persistence.EntityManager;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** T03. Cada teste roda numa transação desfeita no fim: o banco de desenvolvimento fica como estava. */
@SpringBootTest
@Transactional
class GestaoTests {
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate banco;
    @Autowired EntityManager jpa;
    @Autowired Matriculas matriculas;
    MockMvc mvc;
    String sufixo = UUID.randomUUID().toString().substring(0, 8);
    String professor = "prof-" + sufixo;
    String monitor = "mon-" + sufixo;
    String aluno = "aluno-" + sufixo;
    short ano = (short) ThreadLocalRandom.current().nextInt(9000, 9900);
    long edicao;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        criarConta(professor, "PROFESSOR");
        criarConta(monitor, "MONITOR");
        criarConta(aluno, "ALUNO");
        edicao = banco.queryForObject("insert into edicao (ano, data_inicio) values (?, current_date) returning id", Long.class, ano);
    }

    private void criarConta(String login, String perfil) {
        banco.update("insert into usuario (login, nome, senha_hash, perfil, deve_trocar_senha) values (?, ?, 'x', ?, false)",
            login, "Teste " + login, perfil);
    }

    private long id(String login) {
        jpa.flush();
        return banco.queryForObject("select id from usuario where login = ?", Long.class, login);
    }

    private <T> T consulta(Class<T> tipo, String sql, Object... valores) {
        jpa.flush();
        return banco.queryForObject(sql, tipo, valores);
    }

    private static RequestPostProcessor como(String login, String perfil) {
        return user(login).roles(perfil);
    }

    @Test
    void professorCadastraInativaEReativaMonitor() throws Exception {
        String novo = "novo-mon-" + sufixo;
        mvc.perform(post("/gestao/monitores").with(como(professor, "PROFESSOR")).with(csrf())
                .param("nome", "Monitora Nova").param("login", novo).param("edicaoId", String.valueOf(edicao)))
            .andExpect(status().isOk())
            .andExpect(view().name("usuario/senha-temporaria"))
            .andExpect(model().attributeExists("criada"));
        long idNovo = id(novo);
        assertEquals("MONITOR", consulta(String.class, "select perfil from usuario where id = ?", idNovo));
        assertTrue(consulta(Boolean.class, "select deve_trocar_senha from usuario where id = ?", idNovo));
        assertEquals(id(professor), consulta(Long.class, "select cadastrado_por_id from usuario where id = ?", idNovo));
        assertEquals(1, consulta(Integer.class, "select count(*) from vinculo_monitor where usuario_id = ? and edicao_id = ?", idNovo, edicao));

        mvc.perform(post("/gestao/monitores/{id}/inativar", idNovo).with(como(professor, "PROFESSOR")).with(csrf()))
            .andExpect(redirectedUrl("/gestao/monitores"));
        assertFalse(consulta(Boolean.class, "select ativo from usuario where id = ?", idNovo));

        mvc.perform(post("/gestao/monitores/{id}/reativar", idNovo).with(como(professor, "PROFESSOR")).with(csrf()))
            .andExpect(redirectedUrl("/gestao/monitores"));
        assertTrue(consulta(Boolean.class, "select ativo from usuario where id = ?", idNovo));
        mvc.perform(get("/gestao/monitores").with(como(professor, "PROFESSOR"))).andExpect(status().isOk());
    }

    @Test
    void monitorCadastraEditaMatriculaSemDuplicarEInativaAluno() throws Exception {
        String novo = "novo-aluno-" + sufixo;
        mvc.perform(post("/gestao/alunos").with(como(monitor, "MONITOR")).with(csrf())
                .param("nome", "Aluna Nova").param("login", novo).param("edicaoId", String.valueOf(edicao)))
            .andExpect(view().name("usuario/senha-temporaria"));
        long idAluno = id(novo);
        assertEquals(1, consulta(Integer.class, "select count(*) from participacao_aluno where usuario_id = ?", idAluno));

        mvc.perform(post("/gestao/alunos/{id}/matricular", idAluno).with(como(monitor, "MONITOR")).with(csrf())
                .param("edicaoId", String.valueOf(edicao)))
            .andExpect(redirectedUrl("/gestao/alunos/" + idAluno))
            .andExpect(flash().attribute("aviso", "O aluno já estava matriculado nessa edição."));
        assertEquals(1, consulta(Integer.class, "select count(*) from participacao_aluno where usuario_id = ?", idAluno));

        mvc.perform(post("/gestao/alunos/{id}", idAluno).with(como(monitor, "MONITOR")).with(csrf())
                .param("nome", "Aluna Renomeada").param("telefone", "43 99999-0000"))
            .andExpect(redirectedUrl("/gestao/alunos/" + idAluno));
        assertEquals("Aluna Renomeada", consulta(String.class, "select nome from usuario where id = ?", idAluno));

        mvc.perform(post("/gestao/alunos/{id}/inativar", idAluno).with(como(monitor, "MONITOR")).with(csrf()))
            .andExpect(redirectedUrl("/gestao/alunos"));
        assertFalse(consulta(Boolean.class, "select ativo from usuario where id = ?", idAluno));

        mvc.perform(get("/gestao/alunos").with(como(monitor, "MONITOR"))).andExpect(status().isOk());
        mvc.perform(get("/gestao/alunos/{id}", idAluno).with(como(monitor, "MONITOR"))).andExpect(status().isOk());
    }

    @Test
    void cadastroRecusaLoginRepetido() throws Exception {
        mvc.perform(post("/gestao/alunos").with(como(monitor, "MONITOR")).with(csrf())
                .param("nome", "Outra pessoa").param("login", aluno).param("edicaoId", String.valueOf(edicao)))
            .andExpect(view().name("usuario/alunos"))
            .andExpect(model().attribute("erro", "Já existe uma conta com o login " + aluno + "."));
    }

    @Test
    void alunoNaoAbreGestaoEMonitorNaoMexeEmMonitores() throws Exception {
        mvc.perform(get("/gestao/alunos").with(como(aluno, "ALUNO"))).andExpect(status().isForbidden());
        mvc.perform(get("/gestao/monitores").with(como(monitor, "MONITOR"))).andExpect(status().isForbidden());
        mvc.perform(get("/gestao/edicoes").with(como(monitor, "MONITOR"))).andExpect(status().isForbidden());
        mvc.perform(post("/gestao/monitores/{id}/inativar", id(monitor)).with(como(monitor, "MONITOR")).with(csrf()))
            .andExpect(status().isForbidden());

        // Pela rota de alunos, a conta de um monitor não é encontrada e nada muda.
        mvc.perform(post("/gestao/alunos/{id}/inativar", id(monitor)).with(como(monitor, "MONITOR")).with(csrf()))
            .andExpect(redirectedUrl("/gestao/alunos"))
            .andExpect(flash().attribute("erro", "Conta não encontrada."));
        assertTrue(consulta(Boolean.class, "select ativo from usuario where login = ?", monitor));
    }

    @Test
    void professorCadastraEdicaoSemRepetirAno() throws Exception {
        String novoAno = String.valueOf(ano + 50);
        mvc.perform(post("/gestao/edicoes").with(como(professor, "PROFESSOR")).with(csrf())
                .param("ano", novoAno).param("inicio", "2026-03-01"))
            .andExpect(redirectedUrl("/gestao/edicoes"));
        mvc.perform(post("/gestao/edicoes").with(como(professor, "PROFESSOR")).with(csrf())
                .param("ano", novoAno).param("inicio", "2026-03-01"))
            .andExpect(model().attribute("erro", "Já existe uma edição de " + novoAno + "."));
        mvc.perform(post("/gestao/edicoes").with(como(professor, "PROFESSOR")).with(csrf())
                .param("ano", String.valueOf(ano + 51)).param("inicio", "2026-03-01").param("fim", "2026-02-01"))
            .andExpect(model().attribute("erro", "A data de fim não pode ser anterior à data de início."));
        banco.update("update edicao set data_inicio = '2026-03-01', data_fim = '2026-12-31' where id = ?", edicao);
        jpa.clear();
        mvc.perform(get("/gestao/edicoes").with(como(professor, "PROFESSOR")))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("31/12/2026")))
            .andExpect(content().string(containsString("—")));
    }

    @Test
    void informaAParticipacaoAtualDoAluno() {
        assertTrue(matriculas.participacaoAtual(aluno).isEmpty());
        Long participacao = banco.queryForObject(
            "insert into participacao_aluno (usuario_id, edicao_id, data_entrada) values (?, ?, current_date) returning id",
            Long.class, id(aluno), edicao);
        assertEquals(participacao, matriculas.participacaoAtual(aluno).orElseThrow());
    }
}
