package io.github.obmepplataforma.diagnostico;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import io.github.obmepplataforma.armazenamento.ImagensQuestoes;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@Transactional
@Import(AvaliacaoDiagnosticaTests.Tempo.class)
class DiagnosticoWebTests {
    static final String ROTA = "/estudo/diagnostico";
    static final String GESTAO = "/gestao/diagnostico";

    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    @Autowired AvaliacaoDiagnostica avaliacao;
    @Autowired ImagensQuestoes imagens;
    MockMvc mvc;
    String login = "web-diagnostico-" + UUID.randomUUID();
    String loginMonitor = "web-autor-diagnostico-" + UUID.randomUUID();
    long aluno;
    long monitor;
    long edicao;
    long participacao;
    final List<Long> temas = new ArrayList<>();
    final List<Long> questoes = new ArrayList<>();
    final List<String> imagensCriadas = new ArrayList<>();

    @BeforeEach
    void preparar() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        aluno = conta(login, "ALUNO");
        monitor = conta(loginMonitor, "MONITOR");
        edicao = banco.queryForObject("""
            INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-03-01') RETURNING id
            """, Long.class, ThreadLocalRandom.current().nextInt(29000, 30000));
        participacao = matricular(aluno);
        temaComAmostra("Álgebra");
        temaComAmostra("Combinatória");
        temaComAmostra("Geometria & medidas");
    }

    @AfterEach
    void removerImagens() throws Exception {
        for (String chave : imagensCriadas) imagens.remover(chave);
    }

    long conta(String conta, String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Conta web do diagnóstico', ?, ?, 'hash-teste', false) RETURNING id
            """, Long.class, conta, perfil);
    }

    long matricular(long usuario) {
        return banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada)
            VALUES (?, ?, '2026-03-01') RETURNING id
            """, Long.class, usuario, edicao);
    }

    void temaComAmostra(String nome) throws Exception {
        long tema = banco.queryForObject("""
            INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?) RETURNING id
            """, Long.class, nome + " " + UUID.randomUUID(), monitor, monitor);
        byte[] pixels;
        try (var saida = new ByteArrayOutputStream()) {
            assertTrue(ImageIO.write(new BufferedImage(80, 50, BufferedImage.TYPE_INT_RGB), "png", saida));
            pixels = saida.toByteArray();
        }
        var imagem = imagens.gravar(new ByteArrayInputStream(pixels), pixels.length);
        imagensCriadas.add(imagem.chave());
        long arquivo = banco.queryForObject("""
            INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
            VALUES (?, 'amostra.png', ?, ?) RETURNING id
            """, Long.class, imagem.chave(), imagem.tipoMime(), imagem.tamanhoBytes());
        long questao = banco.queryForObject("""
            INSERT INTO questao
              (ano, fase, numero_original, arquivo_id, gabarito, dificuldade, criado_por_id, atualizado_por_id)
            VALUES (2025, 1, ?, ?, 'B', 'MEDIA', ?, ?) RETURNING id
            """, Long.class, ThreadLocalRandom.current().nextInt(1, 32000), arquivo, monitor, monitor);
        banco.update("INSERT INTO questao_tema (questao_id, tema_id) VALUES (?, ?)", questao, tema);
        banco.update("UPDATE tema SET questao_amostra_id = ? WHERE id = ?", questao, tema);
        temas.add(tema);
        questoes.add(questao);
    }

    RequestPostProcessor aluno() { return user(login).roles("ALUNO"); }

    @Test
    void cadastraEVinculaAmostraPelaGestaoELiberaDiagnosticoParaOAluno() throws Exception {
        banco.update("UPDATE tema SET questao_amostra_id = NULL WHERE id IN (?, ?, ?)",
            temas.get(0), temas.get(1), temas.get(2));
        long tema = temas.getFirst();
        String vinculo = GESTAO + "/temas/" + tema + "/amostra";
        var equipe = user(loginMonitor).roles("MONITOR");
        mvc.perform(get("/").with(aluno())).andExpect(redirectedUrl("/estudo/plano-semanal"));
        mvc.perform(get(GESTAO).with(aluno())).andExpect(status().isForbidden());
        mvc.perform(post(vinculo).with(aluno()).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(get("/").with(equipe)).andExpect(content().string(containsString("href=\"" + GESTAO + "\">Diagnóstico")));
        mvc.perform(get(GESTAO).with(user("professor").roles("PROFESSOR")))
            .andExpect(status().isOk()).andExpect(content().string(containsString("Temas com amostra disponível: 0 de 3.")));

        mvc.perform(get("/questoes/nova").param("temaDiagnostico", String.valueOf(tema)).with(equipe))
            .andExpect(status().isOk())
            .andExpect(content().string(matchesPattern("(?s).*<input(?=[^>]*name=\"temas\")(?=[^>]*value=\""
                + tema + "\")(?=[^>]*checked)[^>]*>.*")));
        byte[] png;
        try (var saida = new ByteArrayOutputStream()) {
            assertTrue(ImageIO.write(new BufferedImage(80, 50, BufferedImage.TYPE_INT_RGB), "png", saida));
            png = saida.toByteArray();
        }
        mvc.perform(multipart("/questoes/para-diagnostico/{tema}", tema)
                .file(new MockMultipartFile("imagem", "nova-amostra.png", "image/png", png))
                .param("temas", String.valueOf(tema)).param("ano", "2034").param("fase", "1")
                .param("nivel", "3").param("numero", "18").param("dificuldade", "MEDIA").param("gabarito", "A")
                .with(equipe).with(csrf()))
            .andExpect(redirectedUrl(GESTAO));
        long questao = banco.queryForObject("SELECT id FROM questao WHERE ano = 2034 AND criado_por_id = ?",
            Long.class, monitor);
        mvc.perform(get(GESTAO).with(equipe)).andExpect(status().isOk())
            .andExpect(content().string(containsString("<option value=\"" + questao + "\"")));
        mvc.perform(post(vinculo).param("questaoAmostraId", String.valueOf(questao)).with(equipe).with(csrf()))
            .andExpect(redirectedUrl(GESTAO)).andExpect(flash().attributeExists("sucesso"));
        mvc.perform(get(GESTAO).with(equipe))
            .andExpect(content().string(containsString("Temas com amostra disponível: 1 de 3.")));

        mvc.perform(get("/").with(aluno())).andExpect(redirectedUrl(ROTA));
        mvc.perform(get(ROTA).with(aluno())).andExpect(status().isOk())
            .andExpect(content().string(containsString(ROTA + "/questoes/" + questao + "/imagem")));
        mvc.perform(get(ROTA + "/questoes/{id}/imagem", questao).with(aluno()))
            .andExpect(status().isOk()).andExpect(content().bytes(png));
        assertTrue(banco.queryForObject("SELECT primeiro_uso_em IS NOT NULL FROM questao WHERE id = ?",
            Boolean.class, questao));
    }

    @Test
    void primeiroAcessoDirecionaParaDiagnosticoERenderizaAsTresRespostas() throws Exception {
        mvc.perform(get("/").with(aluno())).andExpect(redirectedUrl(ROTA));
        mvc.perform(get("/estudo/plano-semanal").with(aluno()))
            .andExpect(status().isOk()).andExpect(view().name("estudo/plano-semanal"))
            .andExpect(content().string(containsString("Começar diagnóstico")));

        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(status().isOk()).andExpect(view().name("diagnostico/avaliacao"))
            .andExpect(model().attribute("diagnostico", instanceOf(AvaliacaoDiagnostica.Visao.class)))
            .andExpect(content().string(containsString("Domino este tema")))
            .andExpect(content().string(containsString("Preciso revisar")))
            .andExpect(content().string(containsString("Ainda não estudei")))
            .andExpect(content().string(containsString("Pular por enquanto")))
            .andExpect(content().string(containsString("href=\"/estudo/plano-semanal\"")))
            .andExpect(content().string(containsString("name=\"_csrf\"")))
            .andExpect(content().string(containsString(
                "/estudo/diagnostico/questoes/" + questoes.getFirst() + "/imagem")));
    }

    @Test
    void pularNaoGravaRespostaEFormularioSemEscolhaExplicaOErro() throws Exception {
        var atual = avaliacao.abrir(login, null).atual();
        mvc.perform(post(ROTA + "/itens/{id}/pular", atual.id()).with(aluno()).with(csrf()))
            .andExpect(status().is3xxRedirection())
            .andExpect(flash().attribute("aviso", "Tema mantido como pendente."));
        assertNull(banco.queryForObject(
            "SELECT resposta FROM item_diagnostico WHERE id = ?", String.class, atual.id()));

        mvc.perform(post(ROTA + "/itens/{id}/resposta", atual.id()).with(aluno()).with(csrf())
                .param("tema", String.valueOf(atual.temaId())))
            .andExpect(redirectedUrl(ROTA + "?tema=" + atual.temaId()))
            .andExpect(flash().attribute("erro", "Escolha uma resposta para este tema."));
        assertEquals(3, avaliacao.resumo(login).pendentes());
    }

    @Test
    void salvaRespostasConcluiEMostraRecomendacoesNoResultadoEPainel() throws Exception {
        var itens = avaliacao.abrir(login, null).itens();
        var respostas = List.of("DOMINADO", "EM_ESTUDO", "NAO_ESTUDADO");
        for (int i = 0; i < 2; i++) {
            var item = itens.get(i);
            mvc.perform(post(ROTA + "/itens/{id}/resposta", item.id()).with(aluno()).with(csrf())
                    .param("tema", String.valueOf(item.temaId())).param("resposta", respostas.get(i)))
                .andExpect(status().is3xxRedirection());
        }
        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(content().string(containsString("Responda o tema pendente antes de concluir.")))
            .andExpect(content().string(not(containsString("os 1 tema"))));
        var ultimo = itens.getLast();
        mvc.perform(post(ROTA + "/itens/{id}/resposta", ultimo.id()).with(aluno()).with(csrf())
                .param("tema", String.valueOf(ultimo.temaId())).param("resposta", respostas.getLast()))
            .andExpect(status().is3xxRedirection());

        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(content().string(containsString("Tudo respondido")))
            .andExpect(content().string(containsString("Concluir diagnóstico")));
        mvc.perform(post(ROTA + "/concluir").with(aluno()).with(csrf()))
            .andExpect(redirectedUrl(ROTA + "/resultado"));
        mvc.perform(get(ROTA + "/resultado").with(aluno()))
            .andExpect(status().isOk()).andExpect(view().name("diagnostico/resultado"))
            .andExpect(content().string(containsString("Seu mapa de estudos")))
            .andExpect(content().string(containsString("Tema dominado")))
            .andExpect(content().string(containsString("Tema para revisão")))
            .andExpect(content().string(containsString("Tema ainda não estudado")))
            .andExpect(content().string(containsString("Fácil ou moderada")));
        mvc.perform(get("/").with(aluno())).andExpect(redirectedUrl("/estudo/plano-semanal"));
        mvc.perform(get("/estudo/plano-semanal").with(aluno()))
            .andExpect(status().isOk()).andExpect(view().name("estudo/plano-semanal"))
            .andExpect(content().string(containsString("Ver resultado")))
            .andExpect(content().string(containsString("nível Fácil")));
    }

    @Test
    void refazDaTelaDeResultadoEExibeRecomendacoesVigentesAteConcluir() throws Exception {
        long anterior = concluirPrimeiroDiagnostico();
        String reaplicar = ROTA + "/resultado/" + anterior + "/refazer";
        mvc.perform(get(ROTA + "/resultado").with(aluno()))
            .andExpect(content().string(containsString("Refazer diagnóstico")))
            .andExpect(content().string(containsString("action=\"" + reaplicar + "\"")));
        mvc.perform(post(reaplicar).with(aluno()).with(csrf())).andExpect(redirectedUrl(ROTA));
        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(content().string(containsString("0 de 3 temas respondidos")))
            .andExpect(content().string(containsString("Continuar depois")));

        mvc.perform(get("/").with(aluno())).andExpect(redirectedUrl("/estudo/plano-semanal"));
        mvc.perform(get("/estudo/plano-semanal").with(aluno()))
            .andExpect(status().isOk()).andExpect(view().name("estudo/plano-semanal"))
            .andExpect(content().string(containsString("Ver resultado")))
            .andExpect(content().string(containsString("Tema dominado")));
        mvc.perform(get(ROTA + "/resultado").with(aluno()))
            .andExpect(content().string(containsString("Continuar diagnóstico")))
            .andExpect(content().string(containsString("Tema dominado")));

        var nova = avaliacao.abrir(login, null);
        nova.itens().forEach(item -> avaliacao.responder(login, item.id(), RespostaDiagnostico.NAO_ESTUDADO));
        mvc.perform(post(ROTA + "/concluir").with(aluno()).with(csrf()))
            .andExpect(redirectedUrl(ROTA + "/resultado"));
        mvc.perform(get(ROTA + "/resultado").with(aluno()))
            .andExpect(content().string(containsString("Tema ainda não estudado")))
            .andExpect(content().string(not(containsString("Tema dominado"))))
            .andExpect(content().string(containsString(ROTA + "/resultado/" + nova.diagnosticoId() + "/refazer")));
    }

    @Test
    void reaplicacaoExigeCsrfPerfilDeAlunoEResultadoProprio() throws Exception {
        String reaplicar = ROTA + "/resultado/" + concluirPrimeiroDiagnostico() + "/refazer";
        String outro = "web-outro-diagnostico-" + UUID.randomUUID();
        long outraParticipacao = matricular(conta(outro, "ALUNO"));

        mvc.perform(post(reaplicar).with(aluno())).andExpect(status().isForbidden());
        mvc.perform(post(reaplicar).with(user("monitor").roles("MONITOR")).with(csrf()))
            .andExpect(status().isForbidden());
        mvc.perform(post(reaplicar).with(user(outro).roles("ALUNO")).with(csrf()))
            .andExpect(status().isNotFound());
        assertEquals(0, banco.queryForObject("""
            SELECT count(*) FROM diagnostico
            WHERE estado = 'EM_ANDAMENTO' AND participacao_aluno_id IN (?, ?)
            """, Integer.class, participacao, outraParticipacao));
    }

    @Test
    void reaplicacaoSemAmostrasExplicaIndisponibilidadeNoResultado() throws Exception {
        long anterior = concluirPrimeiroDiagnostico();
        banco.update("UPDATE tema SET questao_amostra_id = NULL WHERE id IN (?, ?, ?)",
            temas.get(0), temas.get(1), temas.get(2));
        var tentativa = mvc.perform(post(ROTA + "/resultado/{diagnostico}/refazer", anterior).with(aluno()).with(csrf()))
            .andExpect(redirectedUrl(ROTA + "/resultado"))
            .andExpect(flash().attribute("erro", "Ainda não há questões de amostra para um novo diagnóstico."))
            .andReturn();
        mvc.perform(get(ROTA + "/resultado").with(aluno()).flashAttrs(tentativa.getFlashMap()))
            .andExpect(content().string(containsString("role=\"alert\"")))
            .andExpect(content().string(containsString("Ainda não há questões de amostra para um novo diagnóstico.")))
            .andExpect(content().string(containsString("Tema dominado")));
    }

    private long concluirPrimeiroDiagnostico() {
        var primeira = avaliacao.abrir(login, null);
        primeira.itens().forEach(item -> avaliacao.responder(login, item.id(), RespostaDiagnostico.DOMINADO));
        avaliacao.concluir(login);
        return primeira.diagnosticoId();
    }

    @Test
    void imagemDaAmostraFicaRestritaAoDiagnosticoDoAluno() throws Exception {
        avaliacao.abrir(login, null);
        mvc.perform(get(ROTA + "/questoes/{id}/imagem", questoes.getFirst()).with(aluno()))
            .andExpect(status().isOk()).andExpect(content().contentType("image/png"));

        String outro = "outro-web-diagnostico-" + UUID.randomUUID();
        matricular(conta(outro, "ALUNO"));
        mvc.perform(get(ROTA + "/questoes/{id}/imagem", questoes.getFirst())
                .with(user(outro).roles("ALUNO")))
            .andExpect(status().isNotFound());
        mvc.perform(get(ROTA + "/questoes/{id}/imagem", questoes.getFirst())
                .with(user("monitor").roles("MONITOR")))
            .andExpect(status().isForbidden());
    }

    @Test
    void protegePerfilPrimeiroAcessoECsrf() throws Exception {
        var atual = avaliacao.abrir(login, null).atual();
        mvc.perform(get(ROTA)).andExpect(status().is3xxRedirection());
        mvc.perform(get(ROTA).with(user("monitor").roles("MONITOR"))).andExpect(status().isForbidden());
        mvc.perform(get(ROTA).with(user("professor").roles("PROFESSOR"))).andExpect(status().isForbidden());
        mvc.perform(get(ROTA).with(user(login).authorities(new SimpleGrantedAuthority("TROCAR_SENHA"))))
            .andExpect(redirectedUrl("/trocar-senha"));
        mvc.perform(post(ROTA + "/itens/{id}/pular", atual.id()).with(aluno()))
            .andExpect(status().isForbidden());
        mvc.perform(post(ROTA + "/concluir").with(user("monitor").roles("MONITOR")).with(csrf()))
            .andExpect(status().isForbidden());
    }

    @Test
    void semMatriculaOuSemAmostraMostraEstadoAdequado() throws Exception {
        banco.update("UPDATE participacao_aluno SET ativo = false WHERE id = ?", participacao);
        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Matrícula necessária")));
        banco.update("UPDATE participacao_aluno SET ativo = true WHERE id = ?", participacao);
        banco.update("UPDATE tema SET questao_amostra_id = NULL WHERE id IN (?, ?, ?)",
            temas.get(0), temas.get(1), temas.get(2));
        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Diagnóstico em preparação")));
    }

    @Test
    void escapaNomeDoTemaNaTela() throws Exception {
        String perigoso = "<script>alert('tema')</script>";
        banco.update("UPDATE tema SET nome = ? WHERE id = ?", perigoso, temas.getFirst());
        mvc.perform(get(ROTA).with(aluno()))
            .andExpect(content().string(containsString("&lt;script&gt;alert(&#39;tema&#39;)&lt;/script&gt;")))
            .andExpect(content().string(not(containsString(perigoso))));
    }
}
