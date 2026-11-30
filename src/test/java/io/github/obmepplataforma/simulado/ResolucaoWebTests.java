package io.github.obmepplataforma.simulado;

import static io.github.obmepplataforma.questao.Dificuldade.FACIL;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.persistence.EntityManager;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@Transactional
@Import(GeracaoSimuladoTests.Tempo.class)
class ResolucaoWebTests {
    @TempDir static Path raiz;
    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    @Autowired GeracaoSimulado geracao;
    @Autowired EntityManager jpa;
    MockMvc mvc;
    String login = "web-resolve-" + UUID.randomUUID();
    long monitor;
    long edicao;
    long simulado;
    String rota;

    @DynamicPropertySource
    static void configurarRaiz(DynamicPropertyRegistry propriedades) {
        propriedades.add("obmep.armazenamento.raiz", () -> raiz.toString());
    }

    @BeforeEach
    void preparar() throws IOException {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        long aluno = conta(login, "ALUNO");
        monitor = conta("web-monitor-" + UUID.randomUUID(), "MONITOR");
        edicao = banco.queryForObject("INSERT INTO edicao (ano, data_inicio) VALUES (?, '2026-03-01') RETURNING id",
            Long.class, ThreadLocalRandom.current().nextInt(27000, 28000));
        matricular(aluno);
        long tema = banco.queryForObject("""
            INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?) RETURNING id
            """, Long.class, "Geometria " + UUID.randomUUID(), monitor, monitor);
        Files.createDirectories(raiz.resolve("questoes"));
        // Anos 2019–2021 e números 31001–31003, com o gabarito E em todas as questões.
        for (int i = 0; i < 3; i++) {
            String nome = UUID.randomUUID() + ".png";
            ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", raiz.resolve("questoes").resolve(nome).toFile());
            long arquivo = banco.queryForObject("""
                INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
                VALUES (?, 'questao.png', 'image/png', 1) RETURNING id
                """, Long.class, "questoes/" + nome);
            long questao = banco.queryForObject("""
                INSERT INTO questao (ano, fase, numero_original, arquivo_id, gabarito, dificuldade, criado_por_id, atualizado_por_id)
                VALUES (?, 1, ?, ?, 'E', 'FACIL', ?, ?) RETURNING id
                """, Long.class, 2019 + i, 31001 + i, arquivo, monitor, monitor);
            banco.update("INSERT INTO questao_tema (questao_id, tema_id) VALUES (?, ?)", questao, tema);
        }
        simulado = geracao.gerar(login, new GeracaoSimulado.Pedido(List.of(tema), FACIL, 3));
        rota = "/simulados/" + simulado;
    }

    long conta(String conta, String perfil) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Conta web do T09', ?, ?, 'hash-teste', false) RETURNING id
            """, Long.class, conta, perfil);
    }

    long matricular(long usuario) {
        return banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) VALUES (?, ?, '2026-03-01') RETURNING id
            """, Long.class, usuario, edicao);
    }

    String outroAluno() {
        String outro = "outro-web-" + UUID.randomUUID();
        matricular(conta(outro, "ALUNO"));
        return outro;
    }

    RequestPostProcessor aluno() { return user(login).roles("ALUNO"); }

    void comecar() throws Exception {
        mvc.perform(post(rota + "/tentativa").with(aluno()).with(csrf())).andExpect(redirectedUrl(rota + "/resolver"));
    }

    @Test
    void salvaPausaERetomaATentativaDoPlanoSemSomarOTempoFora() throws Exception {
        comecar();
        jpa.flush();
        String id = banco.queryForObject("SELECT id FROM tentativa WHERE atividade_id = ?", Long.class, simulado).toString();
        banco.update("UPDATE tentativa SET cronometro_em = cronometro_em - interval '12 seconds' WHERE id = ?::bigint", id);
        jpa.clear();

        mvc.perform(post(rota + "/pausar").with(aluno()).with(csrf())
                .param("tentativa", id).param("questao", "1").param("alternativa", "C"))
            .andExpect(redirectedUrl(rota));
        mvc.perform(post(rota + "/tempo").with(aluno()).with(csrf()).param("tentativa", id))
            .andExpect(status().isConflict());
        mvc.perform(get("/estudo/plano-semanal").with(aluno()))
            .andExpect(content().string(containsString("open=\"open\"")))
            .andExpect(content().string(containsString("Continuar simulado")))
            .andExpect(content().string(containsString(rota + "/tentativa")));
        mvc.perform(post(rota + "/tentativa").with(aluno()).with(csrf()).param("tentativa", id))
            .andExpect(redirectedUrl(rota + "/resolver"));
        mvc.perform(get(rota + "/resolver").with(aluno()).param("questao", "1"))
            .andExpect(content().string(containsString("00:00:12")))
            .andExpect(content().string(containsString("value=\"C\" checked=\"checked\"")));

        jpa.flush();
        banco.update("UPDATE tentativa SET cronometro_em = cronometro_em - interval '2 hours' WHERE id = ?::bigint", id);
        jpa.clear();
        mvc.perform(post(rota + "/tempo").with(aluno()).with(csrf()).param("tentativa", id))
            .andExpect(status().isOk()).andExpect(content().string("12"));

        for (int ordem : List.of(2, 3)) {
            mvc.perform(post(rota + "/respostas").with(aluno()).with(csrf())
                    .param("questao", String.valueOf(ordem)).param("alternativa", "A"))
                .andExpect(status().is3xxRedirection());
        }
        mvc.perform(post(rota + "/finalizar").with(aluno()).with(csrf()).param("tentativa", id))
            .andExpect(redirectedUrl(rota + "/resultado"));
        mvc.perform(post(rota + "/tentativa").with(aluno()).with(csrf()).param("tentativa", id))
            .andExpect(redirectedUrl(rota));
        mvc.perform(post(rota + "/tempo").with(aluno()).with(csrf()).param("tentativa", id))
            .andExpect(status().isConflict());
        jpa.flush();
        assertEquals(1, banco.queryForObject("SELECT count(*) FROM tentativa WHERE atividade_id = ?", Integer.class, simulado));
        assertEquals(12, banco.queryForObject(
            "SELECT tempo_acumulado_segundos FROM tentativa WHERE atividade_id = ?", Integer.class, simulado));
    }

    void salvar(int questao, String alternativa) throws Exception {
        mvc.perform(post(rota + "/respostas").with(aluno()).with(csrf())
                .param("questao", String.valueOf(questao)).param("alternativa", alternativa))
            .andExpect(status().is3xxRedirection());
    }

    int tentativas() {
        return banco.queryForObject("SELECT count(*) FROM tentativa WHERE atividade_id = ?", Integer.class, simulado);
    }

    List<String> respostas() {
        jpa.flush();
        return banco.queryForList("""
            SELECT aq.ordem || '=' || r.alternativa FROM resposta r
            JOIN tentativa t ON t.id = r.tentativa_id
            JOIN atividade_questao aq ON aq.id = r.atividade_questao_id
            WHERE t.atividade_id = ? ORDER BY aq.ordem
            """, String.class, simulado);
    }

    @Test
    void detalheOfereceResolverEDepoisContinuar() throws Exception {
        mvc.perform(get(rota).with(aluno()))
            .andExpect(content().string(containsString("action=\"" + rota + "/tentativa\"")))
            .andExpect(content().string(containsString("Resolver simulado")));
        comecar();
        mvc.perform(get(rota).with(aluno()))
            .andExpect(content().string(containsString("Continuar simulado")))
            .andExpect(content().string(not(containsString("Ver respostas"))));
        assertEquals(1, tentativas());
    }

    @Test
    void resolverMostraImagemAlternativasEMapaSemGabarito() throws Exception {
        comecar();
        mvc.perform(get(rota + "/resolver").with(aluno()))
            .andExpect(status().isOk()).andExpect(view().name("simulado/resolver"))
            .andExpect(content().string(containsString("Questão 1 de 3")))
            .andExpect(content().string(containsString("0 de 3 questões respondidas")))
            .andExpect(content().string(containsString("Origem: questão 3100")))
            .andExpect(content().string(containsString("src=\"" + rota + "/questoes/1/imagem\"")))
            .andExpect(content().string(containsString("Ampliar imagem")))
            .andExpect(content().string(containsString("value=\"A\"")))
            .andExpect(content().string(containsString("value=\"E\"")))
            .andExpect(content().string(containsString("Salvar resposta")))
            .andExpect(content().string(stringContainsInOrder(
                List.of("Mapa do simulado", "Finalizar simulado", "Questão 1 de 3", "Salvar resposta"))))
            .andExpect(content().string(containsString("aria-current=\"step\"")))
            .andExpect(content().string(not(containsString("checked"))))
            .andExpect(content().string(not(containsString("abarito"))));
    }

    @Test
    void salvarGravaAvancaEPermiteTrocarAAlternativa() throws Exception {
        comecar();
        mvc.perform(post(rota + "/respostas").with(aluno()).with(csrf()).param("questao", "1").param("alternativa", "C"))
            .andExpect(redirectedUrl(rota + "/resolver?questao=2"))
            .andExpect(flash().attribute("aviso", "Resposta da questão 1 salva."));
        mvc.perform(get(rota + "/resolver").with(aluno()).param("questao", "1"))
            .andExpect(content().string(containsString("value=\"C\" checked=\"checked\"")))
            .andExpect(content().string(containsString("1 de 3 questões respondidas")))
            .andExpect(content().string(containsString("1 ✓")));
        salvar(1, "E");
        mvc.perform(get(rota + "/resolver").with(aluno()).param("questao", "1"))
            .andExpect(content().string(containsString("value=\"E\" checked=\"checked\"")))
            .andExpect(content().string(not(containsString("value=\"C\" checked"))));
        assertEquals(List.of("1=E"), respostas());
    }

    @Test
    void ultimaQuestaoFicaNaPropriaPagina() throws Exception {
        comecar();
        mvc.perform(post(rota + "/respostas").with(aluno()).with(csrf()).param("questao", "3").param("alternativa", "A"))
            .andExpect(redirectedUrl(rota + "/resolver?questao=4"));
        mvc.perform(get(rota + "/resolver").with(aluno()).param("questao", "4"))
            .andExpect(content().string(containsString("Questão 3 de 3")))
            .andExpect(content().string(not(containsString("Próxima →"))));
    }

    @Test
    void voltarAoSimuladoAbreAPrimeiraPendenteComAsRespostasSalvas() throws Exception {
        comecar();
        salvar(1, "B");
        salvar(2, "D");
        mvc.perform(get(rota + "/resolver").with(aluno()))
            .andExpect(content().string(containsString("Questão 3 de 3")))
            .andExpect(content().string(containsString("2 de 3 questões respondidas")))
            .andExpect(content().string(containsString("1 ✓")))
            .andExpect(content().string(containsString("2 ✓")));
        comecar();
        assertEquals(1, tentativas());
        assertEquals(List.of("1=B", "2=D"), respostas());
    }

    @Test
    void semAlternativaMostraOErroNaMesmaQuestao() throws Exception {
        comecar();
        mvc.perform(post(rota + "/respostas").with(aluno()).with(csrf()).param("questao", "2"))
            .andExpect(status().isOk()).andExpect(view().name("simulado/resolver"))
            .andExpect(content().string(containsString("Escolha uma alternativa de A a E.")))
            .andExpect(content().string(containsString("Questão 2 de 3")));
        assertEquals(List.of(), respostas());
    }

    @Test
    void imagemVaiSoParaODonoDepoisDeComecar() throws Exception {
        mvc.perform(get(rota + "/questoes/1/imagem").with(aluno())).andExpect(status().isNotFound());
        comecar();
        mvc.perform(get(rota + "/questoes/1/imagem").with(aluno()))
            .andExpect(status().isOk()).andExpect(content().contentType("image/png"))
            .andExpect(header().string("Cache-Control", containsString("private")));
        mvc.perform(get(rota + "/questoes/9/imagem").with(aluno())).andExpect(status().isNotFound());
        mvc.perform(get(rota + "/questoes/1/imagem").with(user(outroAluno()).roles("ALUNO"))).andExpect(status().isNotFound());
        mvc.perform(get(rota + "/questoes/1/imagem").with(user("monitor").roles("MONITOR"))).andExpect(status().isForbidden());
    }

    @Test
    void outroAlunoNaoComecaNaoVeNemSalva() throws Exception {
        comecar();
        String outro = outroAluno();
        mvc.perform(post(rota + "/tentativa").with(user(outro).roles("ALUNO")).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(get(rota + "/resolver").with(user(outro).roles("ALUNO"))).andExpect(redirectedUrl(rota));
        mvc.perform(post(rota + "/respostas").with(user(outro).roles("ALUNO")).with(csrf())
                .param("questao", "1").param("alternativa", "A"))
            .andExpect(status().isForbidden());
        assertEquals(List.of(), respostas());
    }

    @Test
    void edicaoEncerradaMostraAsRespostasSoParaConsulta() throws Exception {
        comecar();
        salvar(1, "B");
        banco.update("UPDATE edicao SET data_fim = '2026-11-28' WHERE id = ?", edicao);
        mvc.perform(get(rota + "/resolver").with(aluno()).param("questao", "1"))
            .andExpect(content().string(containsString("disponível só para consulta")))
            .andExpect(content().string(containsString("Resposta marcada: B")))
            .andExpect(content().string(not(containsString("Salvar resposta"))));
        mvc.perform(get(rota).with(aluno()))
            .andExpect(content().string(containsString("Ver respostas")))
            .andExpect(content().string(not(containsString("Continuar simulado"))));
        mvc.perform(post(rota + "/respostas").with(aluno()).with(csrf()).param("questao", "1").param("alternativa", "C"))
            .andExpect(status().isForbidden());
        assertEquals(List.of("1=B"), respostas());
    }

    @Test
    void simuladoNaoPublicadoFicaSoParaConsulta() throws Exception {
        comecar();
        salvar(1, "B");
        jpa.flush();
        banco.update("UPDATE atividade SET estado = 'INATIVA' WHERE id = ?", simulado);
        jpa.clear();
        mvc.perform(get(rota).with(aluno()))
            .andExpect(content().string(containsString("Ver respostas")))
            .andExpect(content().string(not(containsString("Continuar simulado"))));
        mvc.perform(get(rota + "/resolver").with(aluno()).param("questao", "1"))
            .andExpect(content().string(containsString("disponível só para consulta")))
            .andExpect(content().string(not(containsString("Salvar resposta"))));
        mvc.perform(post(rota + "/respostas").with(aluno()).with(csrf()).param("questao", "1").param("alternativa", "C"))
            .andExpect(status().isForbidden());
        assertEquals(List.of("1=B"), respostas());
    }

    @Test
    void salvarSemTentativaVoltaAoDetalheComOAviso() throws Exception {
        mvc.perform(post(rota + "/respostas").with(aluno()).with(csrf()).param("questao", "1").param("alternativa", "A"))
            .andExpect(redirectedUrl(rota))
            .andExpect(flash().attribute("erro", "Comece o simulado para responder."));
        mvc.perform(get(rota).with(aluno()).flashAttr("erro", "Comece o simulado para responder."))
            .andExpect(content().string(containsString("Comece o simulado para responder.")))
            .andExpect(content().string(containsString("Resolver simulado")));
        assertEquals(List.of(), respostas());
    }

    @Test
    void protegeRotasPorPerfilECsrf() throws Exception {
        mvc.perform(post(rota + "/tentativa").with(aluno())).andExpect(status().isForbidden());
        mvc.perform(get(rota + "/resolver")).andExpect(status().is3xxRedirection());
        mvc.perform(get(rota + "/resolver").with(user("professor").roles("PROFESSOR"))).andExpect(status().isForbidden());
        mvc.perform(post(rota + "/tentativa").with(user("monitor").roles("MONITOR")).with(csrf())).andExpect(status().isForbidden());
        assertEquals(0, tentativas());
    }
}
