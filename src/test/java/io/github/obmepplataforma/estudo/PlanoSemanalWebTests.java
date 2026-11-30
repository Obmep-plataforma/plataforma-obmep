package io.github.obmepplataforma.estudo;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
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

    long adicionarItem(LocalDate dia, String descricao, Long temaId) {
        LocalDate semana = Semana.de(dia).inicio();
        planejamento.adicionar(login, semana, dia, descricao, temaId);
        return planejamento.consultar(login, semana).dias().stream().flatMap(d -> d.itens().stream())
            .filter(item -> item.descricao().equals(descricao)).findFirst().orElseThrow().id();
    }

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
    void defineMetaEmSemanaVaziaEAcompanhaConclusoesERedefinicao() throws Exception {
        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(content().string(containsString("Nenhuma meta definida para esta semana.")));
        mvc.perform(post(ROTA + "/meta").with(aluno()).with(csrf())
                .param("semana", SEMANA).param("quantidade", "2"))
            .andExpect(redirectedUrl(ROTA + "?semana=" + SEMANA))
            .andExpect(flash().attribute("aviso", "Meta semanal salva."));
        jpa.flush(); jpa.clear();
        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(content().string(containsString("0 de 2 itens da meta concluídos")));

        long item = adicionarItem(LocalDate.parse(SEMANA).plusDays(6), "Resolver questões", tema);
        mvc.perform(post(ROTA + "/itens/{id}/conclusao", item).with(aluno()).with(csrf())
                .param("semana", SEMANA).param("concluido", "true"))
            .andExpect(redirectedUrl(ROTA + "?semana=" + SEMANA));
        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(content().string(containsString("1 de 2 itens da meta concluídos")))
            .andExpect(content().string(not(containsString("Meta atingida!"))));

        mvc.perform(post(ROTA + "/meta").with(aluno()).with(csrf())
                .param("semana", SEMANA).param("quantidade", "1"))
            .andExpect(redirectedUrl(ROTA + "?semana=" + SEMANA));
        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(content().string(containsString("1 de 1 item da meta concluído")))
            .andExpect(content().string(containsString("Meta atingida!")));

        mvc.perform(post(ROTA + "/itens/{id}/conclusao", item).with(aluno()).with(csrf())
                .param("semana", SEMANA).param("concluido", "false"))
            .andExpect(redirectedUrl(ROTA + "?semana=" + SEMANA));
        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(content().string(containsString("0 de 1 item da meta concluído")))
            .andExpect(content().string(not(containsString("Meta atingida!"))));
    }

    @Test
    void metaPertenceAosDiasDaSemanaExibidaEPreservaHistorico() throws Exception {
        String anterior = "2026-11-16";
        String proxima = "2026-11-30";
        banco.update("INSERT INTO plano_semanal (participacao_aluno_id, inicio_semana, meta_itens) VALUES (?, ?, 4)",
            participacao, LocalDate.parse(anterior));
        planejamento.definirMeta(login, LocalDate.parse(SEMANA), 2);
        mvc.perform(get(ROTA).with(aluno()).param("semana", "2026-11-29"))
            .andExpect(content().string(containsString("0 de 2 itens da meta concluídos")));
        mvc.perform(get(ROTA).with(aluno()).param("semana", proxima))
            .andExpect(content().string(containsString("Nenhuma meta definida para esta semana.")));
        mvc.perform(post(ROTA + "/meta").with(aluno()).with(csrf())
                .param("semana", proxima).param("quantidade", "3"))
            .andExpect(redirectedUrl(ROTA + "?semana=" + proxima));
        mvc.perform(get(ROTA).with(aluno()).param("semana", proxima))
            .andExpect(content().string(containsString("0 de 3 itens da meta concluídos")));
        mvc.perform(post(ROTA + "/meta").with(aluno()).with(csrf())
                .param("semana", anterior).param("quantidade", "1"))
            .andExpect(content().string(containsString("Semanas passadas ficam disponíveis somente para consulta.")))
            .andExpect(content().string(containsString("0 de 4 itens da meta concluídos")))
            .andExpect(content().string(not(containsString("Salvar meta"))));
    }

    @Test
    void protegeAMetaDeValoresInvalidosEAcessosSemPermissao() throws Exception {
        for (String quantidade : List.of("", "0", "-1")) {
            mvc.perform(post(ROTA + "/meta").with(aluno()).with(csrf())
                    .param("semana", SEMANA).param("quantidade", quantidade))
                .andExpect(model().attribute("erro", "Informe uma meta de pelo menos 1 item."));
        }
        mvc.perform(post(ROTA + "/meta").with(aluno()).param("semana", SEMANA).param("quantidade", "2"))
            .andExpect(status().isForbidden());
        mvc.perform(post(ROTA + "/meta").with(user("monitor").roles("MONITOR")).with(csrf())
                .param("semana", SEMANA).param("quantidade", "2"))
            .andExpect(status().isForbidden());
        banco.update("UPDATE participacao_aluno SET ativo = false WHERE id = ?", participacao);
        mvc.perform(post(ROTA + "/meta").with(aluno()).with(csrf())
                .param("semana", SEMANA).param("quantidade", "2"))
            .andExpect(status().isForbidden());
        assertEquals(0L, banco.queryForObject(
            "SELECT count(*) FROM plano_semanal WHERE participacao_aluno_id = ?", Long.class, participacao));
    }

    @Test
    void inicioDoAlunoAbreOPlanoSemanalEAceitaOLinkAntigo() throws Exception {
        mvc.perform(get("/").with(aluno())).andExpect(redirectedUrl(ROTA));
        mvc.perform(get("/estudo/painel").with(aluno())).andExpect(redirectedUrl(ROTA));
        mvc.perform(get(ROTA).with(aluno())).andExpect(status().isOk())
            .andExpect(view().name("estudo/plano-semanal"))
            .andExpect(content().string(containsString("href=\"" + ROTA + "\"")))
            .andExpect(content().string(not(containsString("Meu painel"))));
        for (String perfil : new String[] {"MONITOR", "PROFESSOR"}) {
            mvc.perform(get("/").with(user(login).roles(perfil))).andExpect(status().isOk())
                .andExpect(view().name("usuario/inicio"))
                .andExpect(content().string(not(containsString("href=\"" + ROTA + "\""))));
        }
    }

    @Test
    void planoDistingueSemanaVaziaDeMatriculaInativa() throws Exception {
        mvc.perform(get(ROTA).with(aluno())).andExpect(status().isOk())
            .andExpect(content().string(containsString("23/11/2026 a 29/11/2026")))
            .andExpect(content().string(containsString("Sem planejamento para esta semana")))
            .andExpect(content().string(containsString("Conclua um item do plano, um simulado ou uma lista para começar.")))
            .andExpect(content().string(not(containsString("não tem uma matrícula ativa"))));
        assertEquals(0L, banco.queryForObject(
            "SELECT count(*) FROM plano_semanal WHERE participacao_aluno_id = ?", Long.class, participacao));

        banco.update("""
            INSERT INTO diagnostico (participacao_aluno_id, estado, iniciado_em, concluido_em)
            VALUES (?, 'CONCLUIDO', '2026-11-28 10:00-03', '2026-11-28 10:30-03')
            """, participacao);
        assertEquals(0, sequenciaDoPlano().diasConsecutivos());

        banco.update("UPDATE participacao_aluno SET ativo = false WHERE id = ?", participacao);
        mvc.perform(get(ROTA).with(aluno())).andExpect(status().isOk())
            .andExpect(content().string(containsString("não tem uma matrícula ativa")))
            .andExpect(content().string(not(containsString("Sequência de estudos"))))
            .andExpect(content().string(not(containsString("Sem planejamento para esta semana"))));
    }

    @Test
    void sequenciaContaADataLocalDeConclusaoUmaVezEParaNaLacuna() throws Exception {
        LocalDate diaPlanejado = LocalDate.parse(SEMANA).plusWeeks(1);
        long hoje = adicionarItem(diaPlanejado, "Estudo adiantado", null);
        long anteontem = adicionarItem(diaPlanejado, "Um estudo mais antigo", null);
        long antesDaLacuna = adicionarItem(diaPlanejado, "Um estudo antes da lacuna", null);
        registrarConclusao(hoje, "2026-11-28T03:00:00Z");
        registrarConclusao(anteontem, "2026-11-26T19:00:00Z");
        registrarConclusao(antesDaLacuna, "2026-11-24T19:00:00Z");
        long atividade = atividadeDaParticipacao();
        banco.update("""
            INSERT INTO tentativa (atividade_id, participacao_aluno_id, numero, estado, concluida_em)
            VALUES (?, ?, 1, 'CONCLUIDA', ?), (?, ?, 2, 'CONCLUIDA', ?),
                   (?, ?, 3, 'CONCLUIDA', ?), (?, ?, 4, 'EM_ANDAMENTO', NULL)
            """, atividade, participacao, OffsetDateTime.parse("2026-11-28T02:59:59Z"),
            atividade, participacao, OffsetDateTime.parse("2026-11-28T03:00:00Z"),
            atividade, participacao, OffsetDateTime.parse("2026-11-29T03:00:00Z"),
            atividade, participacao);

        var sequencia = sequenciaDoPlano();
        assertEquals(3, sequencia.diasConsecutivos());
        assertTrue(sequencia.estudouHoje());
        assertEquals(7, sequencia.ultimosDias().size());
        assertEquals(List.of(24, 26, 27, 28), sequencia.ultimosDias().stream()
            .filter(SequenciaEstudo.Dia::estudado).map(dia -> dia.data().getDayOfMonth()).toList());
    }

    @Test
    void sequenciaMantemOntemERecalculaAoDesmarcarOuExcluir() throws Exception {
        LocalDate inicio = LocalDate.parse(SEMANA);
        long ontem = adicionarItem(inicio, "Estudo de ontem", null);
        long hoje = adicionarItem(inicio, "Estudo de hoje", null);
        long anteontem = adicionarItem(inicio, "Estudo de anteontem", null);
        registrarConclusao(anteontem, "2026-11-26T20:00:00Z");
        registrarConclusao(ontem, "2026-11-28T02:59:59Z");
        assertEquals(2, sequenciaDoPlano().diasConsecutivos());
        mvc.perform(get(ROTA).with(aluno())).andExpect(content().string(containsString("para manter a sequência.")));

        mvc.perform(post(ROTA + "/itens/{id}/conclusao", hoje).with(aluno()).with(csrf())
                .param("semana", SEMANA).param("concluido", "true"))
            .andExpect(status().is3xxRedirection());
        assertEquals(3, sequenciaDoPlano().diasConsecutivos());
        mvc.perform(get(ROTA).with(aluno())).andExpect(content().string(containsString("Seu estudo de hoje já conta")));

        mvc.perform(post(ROTA + "/itens/{id}/conclusao", hoje).with(aluno()).with(csrf())
                .param("semana", SEMANA).param("concluido", "false"))
            .andExpect(status().is3xxRedirection());
        assertEquals(2, sequenciaDoPlano().diasConsecutivos());

        mvc.perform(post(ROTA + "/itens/{id}/excluir", ontem).with(aluno()).with(csrf()).param("semana", SEMANA))
            .andExpect(status().is3xxRedirection());
        assertEquals(0, sequenciaDoPlano().diasConsecutivos());
    }

    @Test
    void sequenciaMantemDiasAnterioresAosSeteExibidos() throws Exception {
        LocalDate hoje = PlanejamentoTests.AGORA.toLocalDate();
        for (int dias = 0; dias < 9; dias++) {
            long item = adicionarItem(hoje, "Estudo " + dias, null);
            registrarConclusao(item, PlanejamentoTests.AGORA.minusDays(dias).toString());
        }
        var sequencia = sequenciaDoPlano();
        assertEquals(9, sequencia.diasConsecutivos());
        assertEquals(7, sequencia.ultimosDias().size());
        mvc.perform(get(ROTA).with(aluno()).param("semana", hoje.minusWeeks(1).toString()))
            .andExpect(status().isOk())
            .andExpect(content().string(not(containsString("Sequência de estudos"))));
    }

    private void registrarConclusao(long item, String instante) {
        jpa.flush();
        banco.update("UPDATE item_plano SET concluido_em = ? WHERE id = ?", OffsetDateTime.parse(instante), item);
        jpa.clear();
    }

    private long atividadeDaParticipacao() {
        return banco.queryForObject("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id, participacao_destinataria_id, titulo)
            SELECT 'SIMULADO', edicao_id, usuario_id, usuario_id, id, 'Simulado de estudo'
            FROM participacao_aluno WHERE id = ? RETURNING id
            """, Long.class, participacao);
    }

    private SequenciaEstudo.Resumo sequenciaDoPlano() throws Exception {
        jpa.flush();
        jpa.clear();
        var resultado = mvc.perform(get(ROTA).with(aluno())).andExpect(status().isOk()).andReturn();
        return (SequenciaEstudo.Resumo) resultado.getModelAndView().getModel().get("sequencia");
    }

    @Test
    void planoMostraPendenciasDaSemanaAtualEAtualizaAoConcluir() throws Exception {
        LocalDate segunda = LocalDate.parse(SEMANA);
        LocalDate domingo = segunda.plusDays(6);
        long concluido = adicionarItem(segunda, "Estudo já feito", null);
        long pendente = adicionarItem(domingo, "Revisar <triângulos>", tema);
        adicionarItem(segunda.plusWeeks(1), "Estudo da próxima semana", null);
        planejamento.definirConclusao(login, segunda, concluido, true);
        jpa.flush(); jpa.clear();

        mvc.perform(get(ROTA).with(aluno())).andExpect(status().isOk())
            .andExpect(content().string(containsString("1 de 2 itens concluídos · 1 pendente")))
            .andExpect(content().string(containsString("domingo, 29/11")))
            .andExpect(content().string(containsString("Revisar &lt;triângulos&gt;")))
            .andExpect(content().string(containsString("id=\"item-" + pendente + "\"")))
            .andExpect(content().string(containsString("Estudo já feito")))
            .andExpect(content().string(not(containsString("Estudo da próxima semana"))));

        mvc.perform(post(ROTA + "/itens/{id}/conclusao", pendente).with(aluno()).with(csrf())
                .param("semana", SEMANA).param("concluido", "true"))
            .andExpect(redirectedUrl(ROTA + "?semana=" + SEMANA));
        mvc.perform(get(ROTA).with(aluno())).andExpect(status().isOk())
            .andExpect(content().string(containsString("(2 de 2)")))
            .andExpect(content().string(containsString("Você concluiu todos os itens desta semana")))
            .andExpect(content().string(not(containsString("0 pendentes"))));
    }

    @Test
    void planoIsolaEstudosPorContaEEdicaoVigente() throws Exception {
        LocalDate segunda = LocalDate.parse(SEMANA);
        long anterior = adicionarItem(segunda, "Estudo da matrícula anterior", null);
        registrarConclusao(anterior, PlanejamentoTests.AGORA.toString());
        long edicaoAnterior = banco.queryForObject("SELECT edicao_id FROM participacao_aluno WHERE id = ?",
            Long.class, participacao);
        String outroLogin = "outro-painel-" + UUID.randomUUID();
        long outroAluno = banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Outro aluno', ?, 'ALUNO', 'hash-teste', false) RETURNING id
            """, Long.class, outroLogin);
        banco.update("INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) VALUES (?, ?, '2026-03-01')",
            outroAluno, edicaoAnterior);
        planejamento.adicionar(outroLogin, segunda, segunda, "Estudo de outra conta", null);
        long itemOutro = planejamento.consultar(outroLogin, segunda).dias().getFirst().itens().getFirst().id();
        registrarConclusao(itemOutro, PlanejamentoTests.AGORA.toString());
        long edicaoNova = banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (8000, '2026-11-23') RETURNING id",
            Long.class);
        banco.update("INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) VALUES (?, ?, '2026-11-23')",
            usuario, edicaoNova);
        adicionarItem(segunda, "Estudo da matrícula vigente", null);

        mvc.perform(get(ROTA).with(aluno()).param("login", outroLogin)).andExpect(status().isOk())
            .andExpect(content().string(containsString("Estudo da matrícula vigente")))
            .andExpect(content().string(not(containsString("Estudo da matrícula anterior"))))
            .andExpect(content().string(not(containsString("Estudo de outra conta"))));
        assertEquals(0, sequenciaDoPlano().diasConsecutivos());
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
            .andExpect(content().string(containsString("Você concluiu todos os itens desta semana (1 de 1).")))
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
    void lapisTrocaDesvinculaEVinculaTemaPreservandoDiaEConclusao() throws Exception {
        LocalDate domingo = LocalDate.parse("2026-11-29");
        long item = adicionarItem(domingo, "Revisar figuras", tema);
        long novoTema = banco.queryForObject("""
            INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?) RETURNING id
            """, Long.class, "Álgebra " + UUID.randomUUID(), usuario, usuario);
        planejamento.definirConclusao(login, LocalDate.parse(SEMANA), item, true);
        jpa.flush(); jpa.clear();

        String rotaTema = ROTA + "/itens/" + item + "/tema";
        mvc.perform(get(ROTA).with(aluno()).param("semana", SEMANA))
            .andExpect(content().string(containsString("Editar tema de Revisar figuras")))
            .andExpect(content().string(containsString("semana=" + SEMANA + "&amp;editar=" + item + "#item-" + item)))
            .andExpect(content().string(not(containsString(rotaTema))));
        mvc.perform(get(ROTA).with(aluno()).param("semana", SEMANA).param("editar", String.valueOf(item)))
            .andExpect(content().string(containsString(rotaTema)))
            .andExpect(content().string(containsString("Salvar tema")));

        for (String selecao : new String[] {String.valueOf(novoTema), "", String.valueOf(tema)}) {
            mvc.perform(post(rotaTema).with(aluno()).with(csrf()).param("semana", SEMANA).param("temaId", selecao))
                .andExpect(redirectedUrl(ROTA + "?semana=" + SEMANA))
                .andExpect(flash().attribute("aviso", "Tema do item atualizado."));
            jpa.flush(); jpa.clear();
            var atualizado = planejamento.consultar(login, domingo).dias().getLast().itens().getFirst();
            assertEquals(item, atualizado.id());
            assertEquals(selecao.isEmpty() ? null : Long.valueOf(selecao), atualizado.temaId());
            assertEquals("Revisar figuras", atualizado.descricao());
            assertEquals(PlanejamentoTests.AGORA.toInstant(), atualizado.concluidoEm().toInstant());
        }
    }

    @Test
    void edicaoExibeTemaAtualInativoERejeitaOutroTemaInativo() throws Exception {
        LocalDate segunda = LocalDate.parse(SEMANA);
        long item = adicionarItem(segunda, "Revisão", tema);
        String nomeInativo = "Tema desativado " + UUID.randomUUID();
        long outroTema = banco.queryForObject("""
            INSERT INTO tema (nome, ativo, criado_por_id, atualizado_por_id) VALUES (?, false, ?, ?) RETURNING id
            """, Long.class, nomeInativo, usuario, usuario);
        banco.update("UPDATE tema SET ativo = false WHERE id = ?", tema);
        String nomeAtual = banco.queryForObject("SELECT nome FROM tema WHERE id = ?", String.class, tema);

        mvc.perform(get(ROTA).with(aluno()).param("semana", SEMANA).param("editar", String.valueOf(item)))
            .andExpect(content().string(containsString(nomeAtual + " (inativo)")))
            .andExpect(content().string(not(containsString(nomeInativo))));
        mvc.perform(post(ROTA + "/itens/{id}/tema", item).with(aluno()).with(csrf())
                .param("semana", SEMANA).param("temaId", String.valueOf(tema)))
            .andExpect(redirectedUrl(ROTA + "?semana=" + SEMANA));
        mvc.perform(post(ROTA + "/itens/{id}/tema", item).with(aluno()).with(csrf())
                .param("semana", SEMANA).param("temaId", String.valueOf(outroTema)))
            .andExpect(status().isOk()).andExpect(model().attributeExists("erro"))
            .andExpect(content().string(containsString("Salvar tema")));
        assertEquals(tema, banco.queryForObject("SELECT tema_id FROM item_plano WHERE id = ?", Long.class, item));
    }

    @Test
    void lixeiraPedeConfirmacaoEExcluiSomenteOItemEscolhido() throws Exception {
        LocalDate segunda = LocalDate.parse(SEMANA).plusWeeks(1);
        long item = adicionarItem(segunda, "Estudo cancelado", tema);
        adicionarItem(segunda, "Estudo mantido", tema);
        planejamento.definirConclusao(login, segunda, item, true);
        jpa.flush(); jpa.clear();

        String rotaExclusao = ROTA + "/itens/" + item + "/excluir";
        mvc.perform(get(ROTA).with(aluno()).param("semana", segunda.toString()))
            .andExpect(content().string(containsString("Excluir item Estudo cancelado")))
            .andExpect(content().string(containsString("semana=" + segunda + "&amp;excluir=" + item + "#item-" + item)))
            .andExpect(content().string(not(containsString(rotaExclusao))));
        mvc.perform(get(ROTA).with(aluno()).param("semana", segunda.toString()).param("excluir", String.valueOf(item)))
            .andExpect(content().string(containsString(rotaExclusao)))
            .andExpect(content().string(containsString("Excluir este estudo do dia?")))
            .andExpect(content().string(containsString("Cancelar")));
        assertEquals(2, planejamento.consultar(login, segunda).total());

        mvc.perform(post(rotaExclusao).with(aluno()).with(csrf()).param("semana", segunda.toString()))
            .andExpect(redirectedUrl(ROTA + "?semana=" + segunda))
            .andExpect(flash().attribute("aviso", "Item excluído do seu plano."));
        jpa.flush(); jpa.clear();
        mvc.perform(get(ROTA).with(aluno()).param("semana", segunda.toString()))
            .andExpect(content().string(containsString("0 de 1 itens concluídos")))
            .andExpect(content().string(containsString("Estudo mantido")))
            .andExpect(content().string(not(containsString("Estudo cancelado"))));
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
        for (String acao : new String[] {"tema", "excluir"}) {
            String rotaItem = ROTA + "/itens/{id}/" + acao;
            mvc.perform(post(rotaItem, id).with(user(outro).roles("ALUNO")).with(csrf())
                    .param("semana", SEMANA).param("temaId", String.valueOf(tema)))
                .andExpect(status().isForbidden());
            mvc.perform(post(rotaItem, id).with(aluno()).param("semana", SEMANA))
                .andExpect(status().isForbidden());
            mvc.perform(post(rotaItem, id).with(aluno()).with(csrf()).param("semana", "2026-11-30"))
                .andExpect(status().isForbidden());
        }
        assertNull(banco.queryForObject("SELECT concluido_em FROM item_plano WHERE id = ?", Object.class, id));
        assertNull(banco.queryForObject("SELECT tema_id FROM item_plano WHERE id = ?", Long.class, id));
    }

    @Test
    void semanaPassadaOcultaFormulariosERecusaPostDireto() throws Exception {
        String passado = "2026-11-16";
        long plano = banco.queryForObject("INSERT INTO plano_semanal (participacao_aluno_id, inicio_semana) VALUES (?, ?) RETURNING id",
            Long.class, participacao, LocalDate.parse(passado));
        long item = banco.queryForObject("INSERT INTO item_plano (plano_semanal_id, descricao, data_planejada) VALUES (?, 'Histórico', ?) RETURNING id",
            Long.class, plano, LocalDate.parse(passado));
        mvc.perform(get(ROTA).with(aluno()).param("semana", passado).param("editar", String.valueOf(item)))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("somente para consulta")))
            .andExpect(content().string(containsString("Histórico")))
            .andExpect(content().string(not(containsString("Adicionar ao plano"))))
            .andExpect(content().string(not(containsString("Editar tema"))))
            .andExpect(content().string(not(containsString("Excluir item"))));
        mvc.perform(post(ROTA + "/itens").with(aluno()).with(csrf())
                .param("semana", passado).param("dia", passado).param("descricao", "Passado"))
            .andExpect(model().attributeExists("erro"));
        for (String acao : new String[] {"tema", "excluir"}) {
            mvc.perform(post(ROTA + "/itens/{id}/" + acao, item).with(aluno()).with(csrf())
                    .param("semana", passado).param("temaId", String.valueOf(tema)))
                .andExpect(model().attributeExists("erro"));
        }
        assertNull(banco.queryForObject("SELECT tema_id FROM item_plano WHERE id = ?", Long.class, item));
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
