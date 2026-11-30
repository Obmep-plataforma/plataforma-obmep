package io.github.obmepplataforma.material;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
class MateriaisWebTests {
    static final String GESTAO = "/gestao/materiais";
    static final String ESTUDO = "/estudo/materiais";
    static final String LINK = "https://example.org/aula?tema=geo&nivel=3";

    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    MockMvc mvc;
    String loginMonitor = "monitor-material-" + UUID.randomUUID();
    String loginProfessor = "professor-material-" + UUID.randomUUID();
    String loginAluno = "aluno-material-" + UUID.randomUUID();
    long monitorId;
    long alunoId;
    long geometria;
    long algebra;
    long inativo;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        monitorId = conta(loginMonitor, "MONITOR");
        conta(loginProfessor, "PROFESSOR");
        alunoId = conta(loginAluno, "ALUNO");
        geometria = tema("Geometria", true);
        algebra = tema("Álgebra", true);
        inativo = tema("Tema inativo", false);
    }

    private long conta(String login, String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (login, nome, perfil, senha_hash, deve_trocar_senha)
            VALUES (?, 'Conta de teste', ?, 'hash-teste', false) RETURNING id
            """, Long.class, login, perfil);
    }

    private long tema(String nome, boolean ativo) {
        return banco.queryForObject("""
            INSERT INTO tema (nome, ativo, criado_por_id, atualizado_por_id)
            VALUES (?, ?, ?, ?) RETURNING id
            """, Long.class, nome, ativo, monitorId, monitorId);
    }

    private RequestPostProcessor aluno() { return user(loginAluno).roles("ALUNO"); }
    private RequestPostProcessor monitor() { return user(loginMonitor).roles("MONITOR"); }

    private MockHttpServletRequestBuilder publicacao(String titulo, String url, long... temas) {
        var pedido = post(GESTAO).param("titulo", titulo).param("formato", "LINK").param("url", url).with(csrf());
        for (long tema : temas) pedido.param("temas", Long.toString(tema));
        return pedido;
    }

    @Test
    void publicaLinkComMaisDeUmTemaEFiltraParaOAluno() throws Exception {
        mvc.perform(get(GESTAO + "/novo").with(monitor()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Geometria")))
            .andExpect(content().string(not(containsString("Tema inativo"))));
        mvc.perform(publicacao("Aula <triângulos>", LINK, geometria, algebra, algebra).with(monitor()))
            .andExpect(redirectedUrl(GESTAO)).andExpect(flash().attribute("aviso", "Material publicado."));
        mvc.perform(publicacao("Só álgebra", "https://example.org/algebra", algebra)
                .with(user(loginProfessor).roles("PROFESSOR")))
            .andExpect(redirectedUrl(GESTAO));

        assertEquals(2L, banco.queryForObject("""
            SELECT count(*) FROM material_tema mt JOIN material m ON m.id = mt.material_id
            WHERE m.titulo = 'Aula <triângulos>' AND m.criado_por_id = ?
            """, Long.class, monitorId));
        mvc.perform(get(ESTUDO).with(aluno())).andExpect(status().isOk())
            .andExpect(content().string(containsString("Só álgebra")))
            .andExpect(content().string(containsString("Aula &lt;triângulos&gt;")))
            .andExpect(content().string(containsString("href=\"https://example.org/aula?tema=geo&amp;nivel=3\"")));
        mvc.perform(get(ESTUDO).param("tema", Long.toString(geometria)).with(aluno()))
            .andExpect(content().string(containsString("Aula &lt;triângulos&gt;")))
            .andExpect(content().string(not(containsString("Só álgebra"))))
            .andExpect(content().string(containsString("Limpar filtro")));
    }

    @Test
    void inativaEReativaSemPerderVinculos() throws Exception {
        mvc.perform(publicacao("Apostila web", LINK, geometria).with(monitor())).andExpect(redirectedUrl(GESTAO));
        long id = banco.queryForObject("SELECT id FROM material WHERE criado_por_id = ?", Long.class, monitorId);
        String situacao = GESTAO + "/" + id + "/situacao";
        mvc.perform(post(situacao).param("ativo", "false").with(csrf()).with(monitor())).andExpect(redirectedUrl(GESTAO));
        mvc.perform(get(GESTAO).with(monitor()))
            .andExpect(content().string(containsString("Reativar Apostila web")));
        mvc.perform(get(ESTUDO).with(aluno()))
            .andExpect(content().string(not(containsString("Apostila web"))));

        mvc.perform(post(situacao).param("ativo", "true").with(csrf()).with(monitor())).andExpect(redirectedUrl(GESTAO));
        mvc.perform(get(ESTUDO).param("tema", Long.toString(geometria)).with(aluno()))
            .andExpect(content().string(containsString("Apostila web")));
    }

    @Test
    void marcaMaterialNoCatalogoMantendoFiltroEIsolamento() throws Exception {
        String marcacao = publicarApostilaParaMarcacao();
        String tema = Long.toString(geometria);
        String rotulo = "Marcar Apostila web como estudado";
        String estado = ">Estudado</span>";
        String loginOutroAluno = "outro-material-" + UUID.randomUUID();
        conta(loginOutroAluno, "ALUNO");

        mvc.perform(get(ESTUDO).param("tema", tema).with(aluno()))
            .andExpect(content().string(containsString(rotulo)))
            .andExpect(content().string(containsString("name=\"tema\" value=\"" + tema + "\"")));
        mvc.perform(post(marcacao).param("tema", tema).with(aluno()).with(csrf()))
            .andExpect(redirectedUrl(ESTUDO + "?tema=" + tema))
            .andExpect(flash().attribute("aviso", "Material marcado como estudado."));
        mvc.perform(get(ESTUDO).param("tema", tema).with(aluno()))
            .andExpect(content().string(containsString(estado)))
            .andExpect(content().string(not(containsString(rotulo))));
        mvc.perform(get(ESTUDO).param("tema", tema).with(user(loginOutroAluno).roles("ALUNO")))
            .andExpect(content().string(containsString(rotulo)))
            .andExpect(content().string(not(containsString(estado))));
        mvc.perform(get(GESTAO).with(monitor()))
            .andExpect(content().string(not(containsString(rotulo))))
            .andExpect(content().string(not(containsString(estado))));
    }

    @Test
    void desfazMarcacaoMantendoFiltroEEstadoDaOutraConta() throws Exception {
        String marcacao = publicarApostilaParaMarcacao();
        String tema = Long.toString(geometria);
        String estado = ">Estudado</span>";
        String loginOutroAluno = "outro-material-" + UUID.randomUUID();
        conta(loginOutroAluno, "ALUNO");
        var outroAluno = user(loginOutroAluno).roles("ALUNO");

        mvc.perform(post(marcacao).param("estudado", "true").with(aluno()).with(csrf()))
            .andExpect(redirectedUrl(ESTUDO));
        mvc.perform(post(marcacao).param("estudado", "true").with(outroAluno).with(csrf()))
            .andExpect(redirectedUrl(ESTUDO));
        mvc.perform(get(ESTUDO).param("tema", tema).with(aluno()))
            .andExpect(content().string(containsString("Desmarcar Apostila web como estudado")))
            .andExpect(content().string(containsString("name=\"estudado\" value=\"false\"")));
        mvc.perform(post(marcacao).param("estudado", "false").param("tema", tema).with(aluno()).with(csrf()))
            .andExpect(redirectedUrl(ESTUDO + "?tema=" + tema))
            .andExpect(flash().attribute("aviso", "Marcação desfeita."));
        mvc.perform(get(ESTUDO).param("tema", tema).with(aluno()))
            .andExpect(content().string(containsString("Marcar Apostila web como estudado")))
            .andExpect(content().string(containsString("name=\"estudado\" value=\"true\"")))
            .andExpect(content().string(not(containsString(estado))));
        mvc.perform(get(ESTUDO).with(outroAluno)).andExpect(content().string(containsString(estado)));
        mvc.perform(post(marcacao).param("estudado", "true").with(aluno()).with(csrf()))
            .andExpect(redirectedUrl(ESTUDO));
        mvc.perform(get(ESTUDO).with(aluno())).andExpect(content().string(containsString(estado)));
    }

    @Test
    void mantemMarcacaoQuandoAlunoEntraEmOutraEdicao() throws Exception {
        String marcacao = publicarApostilaParaMarcacao();
        banco.update("""
            INSERT INTO edicao (ano, data_inicio, ativo) VALUES
                (2073, CURRENT_DATE, true), (2074, CURRENT_DATE, false)
            """);
        matricularEm(2073);
        mvc.perform(post(marcacao).with(aluno()).with(csrf())).andExpect(redirectedUrl(ESTUDO));

        banco.update("UPDATE edicao SET ativo = (ano = 2074) WHERE ano IN (2073, 2074)");
        matricularEm(2074);
        mvc.perform(get(ESTUDO).with(aluno()))
            .andExpect(content().string(containsString(">Estudado</span>")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", "false"})
    void protegeMarcacaoContraPerfisIndevidosEPostSemCsrf(String estudado) throws Exception {
        String marcacao = publicarApostilaParaMarcacao();
        mvc.perform(post(marcacao).param("estudado", estudado).with(csrf())).andExpect(status().is3xxRedirection());
        mvc.perform(post(marcacao).param("estudado", estudado).with(aluno())).andExpect(status().isForbidden());
        mvc.perform(post(marcacao).param("estudado", estudado).with(monitor()).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(post(marcacao).param("estudado", estudado).with(user(loginProfessor).roles("PROFESSOR")).with(csrf()))
            .andExpect(status().isForbidden());
        mvc.perform(post(ESTUDO + "/-1/estudado").param("estudado", estudado).with(aluno()).with(csrf()))
            .andExpect(status().isNotFound());
        banco.update("UPDATE material SET ativo = false WHERE criado_por_id = ?", monitorId);
        mvc.perform(post(marcacao).param("estudado", estudado).with(aluno()).with(csrf())).andExpect(status().isNotFound());
        assertEquals(0, banco.queryForObject("SELECT count(*) FROM material_estudado WHERE usuario_id = ?", Integer.class, alunoId));
    }

    private String publicarApostilaParaMarcacao() throws Exception {
        mvc.perform(publicacao("Apostila web", LINK, geometria).with(monitor())).andExpect(redirectedUrl(GESTAO));
        long id = banco.queryForObject("SELECT id FROM material WHERE criado_por_id = ?", Long.class, monitorId);
        return ESTUDO + "/" + id + "/estudado";
    }

    private void matricularEm(int ano) {
        banco.update("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada)
            SELECT ?, id, CURRENT_DATE FROM edicao WHERE ano = ?
            """, alunoId, ano);
    }

    @ParameterizedTest
    @ValueSource(strings = {"javascript:alert(1)", "//example.org", "https://example.org@outro.example", "https:sem-host", "ftp://example.org"})
    void recusaEnderecosInvalidosEMantemOsCampos(String url) throws Exception {
        mvc.perform(publicacao("Aula de geometria", url, geometria).with(monitor()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Informe um endereço completo")))
            .andExpect(content().string(containsString("Aula de geometria")))
            .andExpect(content().string(containsString("checked=\"checked\"")));
        assertEquals(0, banco.queryForObject("SELECT count(*) FROM material WHERE criado_por_id = ?", Integer.class, monitorId));
    }

    @Test
    void exigeTemaAtivo() throws Exception {
        mvc.perform(publicacao("Sem tema", LINK).with(monitor()))
            .andExpect(content().string(containsString("Escolha pelo menos um tema ativo")));
        mvc.perform(publicacao("Tema indisponível", LINK, geometria, inativo).with(monitor()))
            .andExpect(content().string(containsString("Escolha somente temas ativos")));
        assertEquals(0, banco.queryForObject("SELECT count(*) FROM material WHERE criado_por_id = ?", Integer.class, monitorId));
    }

    @Test
    void menuAbreMateriaisNaAreaDoPerfil() throws Exception {
        mvc.perform(get("/estudo/plano-semanal").with(aluno())).andExpect(status().isOk())
            .andExpect(content().string(containsString("href=\"" + ESTUDO + "\"")))
            .andExpect(content().string(not(containsString("href=\"" + GESTAO + "\""))));
        for (var equipe : new RequestPostProcessor[] {monitor(), user(loginProfessor).roles("PROFESSOR")}) {
            mvc.perform(get("/").with(equipe)).andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"" + GESTAO + "\"")))
                .andExpect(content().string(not(containsString("href=\"" + ESTUDO + "\""))));
        }
    }

    @Test
    void protegeAsRotasDeGestaoEConsulta() throws Exception {
        mvc.perform(get(ESTUDO)).andExpect(status().is3xxRedirection());
        mvc.perform(get(ESTUDO).with(monitor())).andExpect(status().isForbidden());
        mvc.perform(get(GESTAO).with(aluno())).andExpect(status().isForbidden());
        mvc.perform(publicacao("Sem permissão", LINK, geometria).with(aluno())).andExpect(status().isForbidden());
        mvc.perform(post(GESTAO).with(monitor())).andExpect(status().isForbidden());
        banco.update("UPDATE usuario SET ativo = false WHERE id = ?", monitorId);
        mvc.perform(publicacao("Conta inativa", LINK, geometria).with(monitor())).andExpect(status().isForbidden());
    }
}
