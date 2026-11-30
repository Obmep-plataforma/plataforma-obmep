package io.github.obmepplataforma.usuario;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
            .andExpect(model().attributeExists("credencial"))
            .andExpect(content().string(containsString("aria-label=\"Copiar senha temporária\"")));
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
    void professorEditaMonitorInativoSemLiberarSenha() throws Exception {
        long idMonitor = id(monitor);
        String detalhe = "/gestao/monitores/" + idMonitor;
        String redefinir = detalhe + "/redefinir-senha";
        var docente = como(professor, "PROFESSOR");

        mvc.perform(post(detalhe + "/inativar").with(docente).with(csrf()))
            .andExpect(redirectedUrl("/gestao/monitores"));
        mvc.perform(get("/gestao/monitores").with(docente))
            .andExpect(content().string(containsString("href=\"" + detalhe + "\"")))
            .andExpect(content().string(containsString(detalhe + "/reativar")));
        mvc.perform(get(detalhe).with(docente))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Conta inativa")))
            .andExpect(content().string(not(containsString(redefinir))));
        mvc.perform(post(redefinir).with(docente).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(detalhe).with(docente).param("nome", "Outra pessoa")).andExpect(status().isForbidden());
        mvc.perform(post(detalhe).with(docente).with(csrf()).param("nome", " "))
            .andExpect(model().attributeExists("erro"));
        mvc.perform(post(detalhe).with(docente).with(csrf())
                .param("nome", "Monitor Renomeado").param("telefone", "43 99999-0101"))
            .andExpect(redirectedUrl(detalhe));
        mvc.perform(get(detalhe).with(docente))
            .andExpect(content().string(containsString("Monitor Renomeado")))
            .andExpect(content().string(containsString("43 99999-0101")));
        assertFalse(consulta(Boolean.class, "select ativo from usuario where id = ?", idMonitor));

        mvc.perform(post(detalhe + "/reativar").with(docente).with(csrf()))
            .andExpect(redirectedUrl("/gestao/monitores"));
        assertTrue(consulta(Boolean.class, "select ativo from usuario where id = ?", idMonitor));
        mvc.perform(get(detalhe).with(docente))
            .andExpect(content().string(containsString(redefinir)));
    }

    @Test
    void vinculaMonitorSemSubstituirOuDuplicarEdicoes() throws Exception {
        long idMonitor = id(monitor);
        String detalhe = "/gestao/monitores/" + idMonitor;
        var docente = como(professor, "PROFESSOR");
        long edicaoAnterior = banco.queryForObject(
            "insert into edicao (ano, data_inicio) values (?, current_date) returning id", Long.class, ano - 1);
        banco.update("insert into vinculo_monitor (usuario_id, edicao_id, data_inicio) values (?, ?, current_date)",
            idMonitor, edicaoAnterior);
        mvc.perform(post(detalhe + "/vincular").with(docente).with(csrf()))
            .andExpect(redirectedUrl(detalhe))
            .andExpect(flash().attribute("erro", "Escolha a edição."));
        mvc.perform(post(detalhe + "/vincular").with(docente).with(csrf()).param("edicaoId", String.valueOf(edicao)))
            .andExpect(redirectedUrl(detalhe))
            .andExpect(flash().attribute("aviso", "Monitor vinculado."));
        mvc.perform(post(detalhe + "/vincular").with(docente).with(csrf()).param("edicaoId", String.valueOf(edicao)))
            .andExpect(redirectedUrl(detalhe))
            .andExpect(flash().attribute("aviso", "O monitor já tinha vínculo com essa edição."));
        assertEquals(2, consulta(Integer.class, "select count(*) from vinculo_monitor where usuario_id = ?", idMonitor));
        mvc.perform(get(detalhe).with(docente))
            .andExpect(content().string(containsString(ano + ", " + (ano - 1))));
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
        mvc.perform(get("/gestao/monitores/{id}", id(monitor)).with(como(monitor, "MONITOR"))).andExpect(status().isForbidden());
        mvc.perform(post("/gestao/monitores/{id}", id(monitor)).with(como(monitor, "MONITOR")).with(csrf())
                .param("nome", "Nome indevido")).andExpect(status().isForbidden());
        mvc.perform(post("/gestao/monitores/{id}/vincular", id(monitor)).with(como(monitor, "MONITOR")).with(csrf())
                .param("edicaoId", String.valueOf(edicao))).andExpect(status().isForbidden());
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
            .andExpect(content().string(containsString("Cadastrar edição")))
            .andExpect(view().name("usuario/edicoes"))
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
    void professorEditaEdicaoEValidaAnoEDatas() throws Exception {
        String novoAno = String.valueOf(ano + 1);
        String rotaEdicao = "/gestao/edicoes/" + edicao + "/editar";
        banco.update("insert into edicao (ano, data_inicio) values (?, current_date)", ano + 2);
        var prof = como(professor, "PROFESSOR");
        mvc.perform(get("/gestao/edicoes").with(prof))
            .andExpect(content().string(containsString("href=\"" + rotaEdicao + "\"")))
            .andExpect(content().string(containsString("aria-label=\"Editar edição " + ano + "\"")));
        mvc.perform(get(rotaEdicao).with(prof))
            .andExpect(view().name("usuario/editar-edicao"))
            .andExpect(content().string(containsString("Editar edição " + ano)))
            .andExpect(content().string(not(containsString("Edições cadastradas"))))
            .andExpect(content().string(not(containsString("Cadastrar edição"))))
            .andExpect(content().string(containsString("action=\"" + rotaEdicao + "\"")))
            .andExpect(content().string(containsString("href=\"/gestao/edicoes\">Cancelar</a>")))
            .andExpect(content().string(containsString("value=\"" + ano + "\"")));
        mvc.perform(post(rotaEdicao).with(prof).with(csrf())
                .param("ano", String.valueOf(ano + 2)).param("inicio", "2026-03-01"))
            .andExpect(view().name("usuario/editar-edicao"))
            .andExpect(content().string(containsString("value=\"" + (ano + 2) + "\"")))
            .andExpect(model().attribute("erro", "Já existe uma edição de " + (ano + 2) + "."));
        mvc.perform(post(rotaEdicao).with(prof).with(csrf())
                .param("ano", novoAno).param("inicio", "2026-02-30"))
            .andExpect(view().name("usuario/editar-edicao"))
            .andExpect(content().string(containsString("action=\"" + rotaEdicao + "\"")))
            .andExpect(model().attribute("erro", "Confira as datas informadas."));
        mvc.perform(post(rotaEdicao).with(prof).with(csrf())
                .param("ano", novoAno).param("inicio", "2026-03-01").param("fim", "2026-12-01"))
            .andExpect(redirectedUrl("/gestao/edicoes"));
        assertEquals(novoAno, consulta(String.class, "select ano from edicao where id = ?", edicao));
        assertEquals(LocalDate.of(2026, 12, 1), consulta(LocalDate.class, "select data_fim from edicao where id = ?", edicao));
    }

    @Test
    void excluiEdicaoSemVinculosSomenteDepoisDaConfirmacao() throws Exception {
        var prof = como(professor, "PROFESSOR");
        mvc.perform(get("/gestao/edicoes/{id}/remover", edicao).with(prof))
            .andExpect(content().string(containsString("Excluir edição " + ano)));
        assertEquals(1, consulta(Integer.class, "select count(*) from edicao where id = ?", edicao));
        mvc.perform(post("/gestao/edicoes/{id}/remover", edicao).with(prof).param("excluir", "true"))
            .andExpect(status().isForbidden());
        mvc.perform(post("/gestao/edicoes/{id}/remover", edicao).with(como(monitor, "MONITOR"))
                .with(csrf()).param("excluir", "true"))
            .andExpect(status().isForbidden());
        mvc.perform(post("/gestao/edicoes/{id}/remover", edicao).with(prof).with(csrf()).param("excluir", "true"))
            .andExpect(flash().attribute("aviso", "Edição excluída."));
        assertEquals(0, consulta(Integer.class, "select count(*) from edicao where id = ?", edicao));
    }

    @Test
    void inativaEReativaEdicaoComHistoricoSemRemoverVinculos() throws Exception {
        var prof = como(professor, "PROFESSOR");
        banco.update("insert into participacao_aluno (usuario_id, edicao_id, data_entrada, ativo) values (?, ?, current_date, false)",
            id(aluno), edicao);
        mvc.perform(post("/gestao/edicoes/{id}/remover", edicao).with(prof).with(csrf()).param("excluir", "true"))
            .andExpect(flash().attributeExists("erro"));
        assertTrue(consulta(Boolean.class, "select ativo from edicao where id = ?", edicao));
        mvc.perform(get("/gestao/edicoes/{id}/remover", edicao).with(prof))
            .andExpect(content().string(containsString("Inativar edição " + ano)));
        mvc.perform(post("/gestao/edicoes/{id}/remover", edicao).with(prof).with(csrf()).param("excluir", "false"))
            .andExpect(flash().attribute("aviso", "Edição inativada."));
        assertFalse(consulta(Boolean.class, "select ativo from edicao where id = ?", edicao));
        assertEquals(1, consulta(Integer.class, "select count(*) from participacao_aluno where edicao_id = ?", edicao));
        mvc.perform(get("/gestao/monitores").with(prof))
            .andExpect(content().string(not(containsString("value=\"" + edicao + "\""))));
        mvc.perform(post("/gestao/monitores").with(prof).with(csrf())
                .param("nome", "Monitora Nova").param("login", "nova-" + sufixo).param("edicaoId", String.valueOf(edicao)))
            .andExpect(model().attribute("erro", "A edição está inativa. Escolha outra edição."));
        mvc.perform(get("/gestao/monitores/{id}", id(monitor)).with(prof))
            .andExpect(content().string(not(containsString("value=\"" + edicao + "\""))));
        mvc.perform(post("/gestao/monitores/{id}/vincular", id(monitor)).with(prof).with(csrf())
                .param("edicaoId", String.valueOf(edicao)))
            .andExpect(flash().attribute("erro", "A edição está inativa. Escolha outra edição."));
        mvc.perform(post("/gestao/edicoes/{id}/reativar", edicao).with(prof).with(csrf()))
            .andExpect(flash().attribute("aviso", "Edição reativada."));
        assertTrue(consulta(Boolean.class, "select ativo from edicao where id = ?", edicao));
    }

    @Test
    void informaAParticipacaoAtualDoAluno() {
        assertTrue(matriculas.participacaoAtual(aluno).isEmpty());
        Long participacao = banco.queryForObject(
            "insert into participacao_aluno (usuario_id, edicao_id, data_entrada) values (?, ?, current_date) returning id",
            Long.class, id(aluno), edicao);
        assertEquals(participacao, matriculas.participacaoAtual(aluno).orElseThrow());
    }

    @ParameterizedTest
    @CsvSource(value = {
        "-10, -1, true, true, false, Encerrada",
        "1, 10, true, true, false, Programada",
        "0, 0, true, true, true, Ativa",
        "-10, 0, true, true, true, Ativa",
        "0, 10, true, true, true, Ativa",
        "-10, null, true, true, true, Ativa",
        "-10, 10, false, true, false, Inativa",
        "-10, 10, true, false, false, Ativa"
    }, nullValues = "null")
    void consultaETelaRespeitamPeriodoESituacao(int inicio, Integer fim, boolean edicaoAtiva,
                                               boolean participacaoAtiva, boolean atual, String situacao) throws Exception {
        LocalDate hoje = Edicao.hoje();
        banco.update("update edicao set data_inicio = ?, data_fim = ?, ativo = ? where id = ?",
            hoje.plusDays(inicio), fim == null ? null : hoje.plusDays(fim), edicaoAtiva, edicao);
        long participacao = banco.queryForObject("""
            insert into participacao_aluno (usuario_id, edicao_id, data_entrada, ativo)
            values (?, ?, ?, ?) returning id
            """, Long.class, id(aluno), edicao, hoje, participacaoAtiva);
        assertEquals(atual, matriculas.participacaoAtual(aluno).isPresent());
        if (atual) {
            assertEquals(participacao, matriculas.participacaoAtual(aluno).orElseThrow());
        }
        mvc.perform(get("/gestao/edicoes").with(como(professor, "PROFESSOR")))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString(situacao)));
        assertEquals(edicaoAtiva, consulta(Boolean.class, "select ativo from edicao where id = ?", edicao));
        assertEquals(1, consulta(Integer.class, "select count(*) from participacao_aluno where id = ?", participacao));
    }

    @Test
    void selecionaAVigenteMaisRecentePreservandoHistorico() {
        LocalDate hoje = Edicao.hoje();
        long encerrada = banco.queryForObject("""
            insert into edicao (ano, data_inicio, data_fim) values (?, ?, ?) returning id
            """, Long.class, ano + 1, hoje.minusDays(10), hoje.minusDays(1));
        long futura = banco.queryForObject("""
            insert into edicao (ano, data_inicio) values (?, ?) returning id
            """, Long.class, ano + 2, hoje.plusDays(1));
        banco.update("""
            insert into participacao_aluno (usuario_id, edicao_id, data_entrada)
            select ?, id, ? from edicao where id in (?, ?, ?)
            """, id(aluno), hoje, edicao, encerrada, futura);
        long anterior = consulta(Long.class,
            "select id from participacao_aluno where usuario_id = ? and edicao_id = ?", id(aluno), edicao);
        assertEquals(anterior, matriculas.participacaoAtual(aluno).orElseThrow());

        banco.update("update edicao set data_fim = ? where id = ?", hoje, encerrada);
        long recente = consulta(Long.class,
            "select id from participacao_aluno where usuario_id = ? and edicao_id = ?", id(aluno), encerrada);
        assertEquals(recente, matriculas.participacaoAtual(aluno).orElseThrow());

        banco.update("update edicao set ativo = false where id in (?, ?)", edicao, encerrada);
        assertTrue(matriculas.participacaoAtual(aluno).isEmpty());
        assertEquals(3, consulta(Integer.class,
            "select count(*) from participacao_aluno where usuario_id = ?", id(aluno)));
    }
}
