package io.github.obmepplataforma.acompanhamento;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@Transactional
class RelatorioAcompanhamentoWebTests {
    private static final String PAINEL = "/gestao/acompanhamento";
    private static final String EXPORTAR = PAINEL + "/exportar";
    private static final String RELATORIO = PAINEL + "/relatorio";
    private static final int ANO = 18022;

    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    MockMvc mvc;
    String monitor = login("monitor");
    String professor = login("professor");
    String aluno = login("aluno");
    long edicao;
    long outraEdicao;
    long edicaoVazia;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        edicao = edicao(ANO);
        outraEdicao = edicao(ANO + 1);
        edicaoVazia = edicao(ANO + 2);
        long monitorId = conta(monitor, "Monitor", "MONITOR");
        conta(professor, "Professor", "PROFESSOR");
        banco.update("INSERT INTO vinculo_monitor (usuario_id, edicao_id, data_inicio) VALUES (?, ?, '2025-03-01')",
            monitorId, edicao);

        long alvaro = matricular(conta(aluno, "Álvaro Souza", "ALUNO"), edicao);
        matricular(conta(login("beatriz"), "Beatriz Lima", "ALUNO"), edicao);
        matricular(conta(login("caio"), "Caio Outra Edição", "ALUNO"), outraEdicao);
        long plano = banco.queryForObject("""
            INSERT INTO plano_semanal (participacao_aluno_id, inicio_semana)
            VALUES (?, '2026-11-23') RETURNING id
            """, Long.class, alvaro);
        banco.update("""
            INSERT INTO item_plano (plano_semanal_id, descricao, data_planejada, concluido_em)
            VALUES (?, 'Estudo 1', '2026-11-25', CURRENT_TIMESTAMP), (?, 'Estudo 2', '2026-11-25', NULL)
            """, plano, plano);
        long atividade = banco.queryForObject("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id,
                                   participacao_destinataria_id, titulo, estado)
            SELECT 'SIMULADO', edicao_id, usuario_id, usuario_id, id, 'Simulado de ensaio', 'PUBLICADA'
            FROM participacao_aluno WHERE id = ? RETURNING id
            """, Long.class, alvaro);
        banco.update("""
            INSERT INTO tentativa (atividade_id, participacao_aluno_id, numero, estado, concluida_em)
            SELECT ?, ?, numero, 'CONCLUIDA', CURRENT_TIMESTAMP FROM generate_series(1, 2) AS numero
            """, atividade, alvaro);
    }

    @Test
    void baixaOAnexoUtf8ComAsMesmasLinhasDoPainelFiltrado() throws Exception {
        String semana = "2026-11-25";
        mvc.perform(get(PAINEL).param("edicao", Long.toString(edicao)).param("semana", semana).with(comoMonitor()))
            .andExpect(status().isOk())
            .andExpect(content().string(matchesPattern("(?s).*Álvaro Souza.*?1 de 2 itens · 50%</span>.*?"
                + "Atividades</span>\\s*<span>1</span>.*Beatriz Lima.*?Sem planejamento</span>.*?"
                + "Atividades</span>\\s*<span>0</span>.*")))
            .andExpect(content().string(not(containsString("Caio Outra Edição"))));

        var resposta = mvc.perform(get(EXPORTAR).param("edicao", Long.toString(edicao)).param("semana", semana).with(comoMonitor()))
            .andExpect(status().isOk())
            .andExpect(content().contentType("text/csv;charset=UTF-8"))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
            .andReturn().getResponse();
        var anexo = ContentDisposition.parse(resposta.getHeader(HttpHeaders.CONTENT_DISPOSITION));
        assertTrue(anexo.isAttachment());
        assertEquals("acompanhamento-" + ANO + "-semana-2026-11-23.csv", anexo.getFilename());
        String csv = resposta.getContentAsString(StandardCharsets.UTF_8);
        assertEquals(3, csv.lines().count());
        assertTrue(csv.contains(ANO + ";2026-11-23;2026-11-29;\"Álvaro Souza\";Ativa;2;1;50%;1"));
        assertTrue(csv.contains(ANO + ";2026-11-23;2026-11-29;\"Beatriz Lima\";Ativa;0;0;Sem planejamento;0"));
    }

    @Test
    void contaAsAtividadesDaEdicaoMesmoQuandoMudaASemanaDoPlano() throws Exception {
        mvc.perform(get(EXPORTAR).param("edicao", Long.toString(edicao))
                .param("semana", "2026-11-19").with(comoMonitor()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("2026-11-16;2026-11-22;\"Álvaro Souza\";Ativa;0;0;Sem planejamento;1")));
    }

    @Test
    void professorExportaOutraEdicaoESomenteSeusAlunos() throws Exception {
        mvc.perform(get(EXPORTAR).param("edicao", Long.toString(outraEdicao)).with(comoProfessor()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Caio Outra Edição")))
            .andExpect(content().string(not(containsString("Álvaro Souza"))));
    }

    @Test
    void edicaoVaziaBaixaUmCsvQueTemApenasOCabecalho() throws Exception {
        String csv = mvc.perform(get(EXPORTAR).param("edicao", Long.toString(edicaoVazia)).with(comoProfessor()))
            .andExpect(status().isOk())
            .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("acompanhamento-" + (ANO + 2))))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertEquals(1, csv.lines().count());
        assertTrue(csv.startsWith("\uFEFFEdição;"));
    }

    @Test
    void bloqueiaOutraEdicaoEContaSemVinculo() throws Exception {
        mvc.perform(get(EXPORTAR).param("edicao", Long.toString(outraEdicao)).with(comoMonitor()))
            .andExpect(status().isForbidden())
            .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION));
        String semVinculo = login("sem-vinculo");
        conta(semVinculo, "Monitor sem vínculo", "MONITOR");
        mvc.perform(get(EXPORTAR).with(user(semVinculo).roles("MONITOR")))
            .andExpect(status().isForbidden())
            .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION));
    }

    @Test
    void downloadDiretoExigeSessaoDeMonitorOuProfessor() throws Exception {
        mvc.perform(get(EXPORTAR).with(user(aluno).roles("ALUNO")))
            .andExpect(status().isForbidden())
            .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION));
        mvc.perform(get(EXPORTAR))
            .andExpect(status().is3xxRedirection())
            .andExpect(redirectedUrl("/login"));
    }

    @Test
    void contaDaEquipeAbreOFormularioComOsFiltrosEAsDuasAcoes() throws Exception {
        for (var perfil : new RequestPostProcessor[]{comoMonitor(), comoProfessor()}) {
            mvc.perform(get("/gestao/alunos").with(perfil))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"" + RELATORIO + "\"")));
        }
        mvc.perform(get(RELATORIO).param("semana", "2026-11-25").with(comoMonitor()))
            .andExpect(status().isOk())
            .andExpect(view().name("acompanhamento/relatorio"))
            .andExpect(content().string(containsString("action=\"" + EXPORTAR + "\"")))
            .andExpect(content().string(containsString("formaction=\"" + PAINEL + "\"")))
            .andExpect(content().string(containsString("name=\"semana\" value=\"2026-11-25\"")))
            .andExpect(content().string(containsString(ANO + " · Ativa")))
            .andExpect(content().string(not(containsString((ANO + 1) + " · Ativa"))));
        mvc.perform(get(RELATORIO).param("edicao", Long.toString(outraEdicao)).with(comoProfessor()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString((ANO + 1) + " · Ativa")));
    }

    @Test
    void formularioRespeitaOAlcanceDaContaEInformaAReferenciaAusente() throws Exception {
        mvc.perform(get(RELATORIO).param("edicao", Long.toString(outraEdicao)).with(comoMonitor()))
            .andExpect(status().isForbidden());
        mvc.perform(get(RELATORIO).with(user(aluno).roles("ALUNO"))).andExpect(status().isForbidden());
        String semVinculo = login("sem-vinculo");
        conta(semVinculo, "Monitor sem vínculo", "MONITOR");
        mvc.perform(get(RELATORIO).with(user(semVinculo).roles("MONITOR")))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Nenhuma edição disponível para a sua conta.")))
            .andExpect(content().string(not(containsString("Baixar CSV"))));
    }

    private long edicao(int ano) {
        return banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, '2025-03-01') RETURNING id",
            Long.class, ano);
    }

    private long conta(String login, String nome, String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES (?, ?, ?, 'hash-teste', false) RETURNING id
            """, Long.class, nome, login, perfil);
    }

    private long matricular(long usuario, long edicao) {
        return banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada)
            VALUES (?, ?, '2025-03-01') RETURNING id
            """, Long.class, usuario, edicao);
    }

    private RequestPostProcessor comoMonitor() { return user(monitor).roles("MONITOR"); }

    private RequestPostProcessor comoProfessor() { return user(professor).roles("PROFESSOR"); }

    private static String login(String nome) { return nome + "-t22-" + UUID.randomUUID(); }
}
