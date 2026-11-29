package io.github.obmepplataforma.questao;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class QuestoesWebTests {
    @TempDir static Path raiz;
    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    private MockMvc mvc;
    private String login;
    private long autor;
    private long primeiroTema;
    private long segundoTema;
    private String nomePrimeiroTema;

    @DynamicPropertySource
    static void configurarRaiz(DynamicPropertyRegistry propriedades) {
        propriedades.add("obmep.armazenamento.raiz", () -> raiz.toString());
    }

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        login = "t06-" + UUID.randomUUID();
        autor = banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            VALUES ('Monitor de teste', ?, 'MONITOR', 'hash-teste', false) RETURNING id
            """, Long.class, login);
        nomePrimeiroTema = "Geometria " + login;
        primeiroTema = tema(nomePrimeiroTema);
        segundoTema = tema("Álgebra " + login);
    }

    @AfterEach
    void limpar() throws IOException {
        var arquivos = banco.queryForList("SELECT arquivo_id FROM questao WHERE criado_por_id = ?", Long.class, autor);
        banco.update("DELETE FROM questao_tema WHERE questao_id IN (SELECT id FROM questao WHERE criado_por_id = ?)", autor);
        banco.update("DELETE FROM questao WHERE criado_por_id = ?", autor);
        for (Long arquivo : arquivos) banco.update("DELETE FROM arquivo WHERE id = ?", arquivo);
        banco.update("DELETE FROM tema WHERE criado_por_id = ?", autor);
        banco.update("DELETE FROM usuario WHERE id = ?", autor);
        Path pasta = raiz.resolve("questoes");
        if (Files.isDirectory(pasta)) {
            try (var itens = Files.list(pasta)) {
                for (Path item : itens.toList()) Files.delete(item);
            }
        }
        Files.deleteIfExists(pasta);
    }

    @Test
    void cadastraComDoisTemasEConsultaImagemEOsDadosDaOrigem() throws Exception {
        mvc.perform(get("/questoes/nova").with(user(login).roles("MONITOR")))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Imagem da questão")))
            .andExpect(content().string(containsString("name=\"_csrf\"")));
        long id = cadastrar(2024, 3, 17, "MEDIA", primeiroTema, segundoTema);
        mvc.perform(get("/questoes/{id}", id).with(user(login).roles("MONITOR")))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Questão 17 da OBMEP 2024")))
            .andExpect(content().string(containsString("1ª fase")))
            .andExpect(content().string(containsString(nomePrimeiroTema)))
            .andExpect(content().string(containsString("Ampliar imagem")));
        var retorno = mvc.perform(get("/questoes/{id}/imagem", id).with(user(login).roles("MONITOR")))
            .andExpect(status().isOk()).andExpect(content().contentType("image/png"))
            .andReturn().getResponse().getContentAsByteArray();
        assertEquals(Color.BLUE.getRGB(), ImageIO.read(new ByteArrayInputStream(retorno)).getRGB(12, 12));
        assertEquals(2, banco.queryForObject("SELECT count(*) FROM questao_tema WHERE questao_id = ?", Integer.class, id));
        String chave = banco.queryForObject("""
            SELECT a.chave_armazenamento FROM arquivo a JOIN questao q ON a.id = q.arquivo_id
            WHERE q.id = ? AND a.tamanho_bytes = ? AND a.nome_original = 'figura.png'
            """, String.class, id, retorno.length);
        assertTrue(chave.startsWith("questoes/"));
        assertTrue(Files.isRegularFile(raiz.resolve(chave)));
    }

    @Test
    void combinaFiltrosDeTemaAnoNivelEDificuldade() throws Exception {
        long desejada = cadastrar(2024, 3, 17, "MEDIA", primeiroTema);
        long outroTema = cadastrar(2024, 3, 18, "MEDIA", segundoTema);
        long outroAno = cadastrar(2023, 3, 19, "MEDIA", primeiroTema);
        long outroNivel = cadastrar(2024, 2, 20, "MEDIA", primeiroTema);
        long outraDificuldade = cadastrar(2024, 3, 21, "FACIL", primeiroTema);
        mvc.perform(get("/questoes").with(user(login).roles("MONITOR"))
                .param("ano", "2024").param("nivel", "3").param("dificuldade", "MEDIA")
                .param("tema", Long.toString(primeiroTema)))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("href=\"/questoes/" + desejada + "\"")))
            .andExpect(content().string(not(containsString("href=\"/questoes/" + outroTema + "\""))))
            .andExpect(content().string(not(containsString("href=\"/questoes/" + outroAno + "\""))))
            .andExpect(content().string(not(containsString("href=\"/questoes/" + outroNivel + "\""))))
            .andExpect(content().string(not(containsString("href=\"/questoes/" + outraDificuldade + "\""))));
    }

    @Test
    void falhaDeGravacaoNaoDeixaRegistroEOutroEnvioPodeProsseguir() throws Exception {
        Files.createFile(raiz.resolve("questoes"));
        long arquivosAntes = contarArquivos();
        mvc.perform(formulario(2024, 3, 17, "MEDIA", imagem(), primeiroTema).with(user(login).roles("MONITOR")).with(csrf()))
            .andExpect(status().isServiceUnavailable())
            .andExpect(content().string(containsString("Não foi possível salvar a imagem")));
        assertEquals(0, contarQuestoes());
        assertEquals(arquivosAntes, contarArquivos());
        Files.delete(raiz.resolve("questoes"));
        assertTrue(cadastrar(2024, 3, 17, "MEDIA", primeiroTema) > 0);
    }

    @Test
    void duplicidadeDesfazMetadadosERemoveAImagemNova() throws Exception {
        long arquivosAntes = contarArquivos();
        cadastrar(2024, 3, 17, "MEDIA", primeiroTema);
        mvc.perform(formulario(2024, 3, 17, "MEDIA", imagem(), primeiroTema).with(user(login).roles("MONITOR")).with(csrf()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Já existe uma questão")));
        assertEquals(1, contarQuestoes());
        assertEquals(arquivosAntes + 1, contarArquivos());
        try (var itens = Files.list(raiz.resolve("questoes"))) { assertEquals(1, itens.count()); }
    }

    @Test
    void rejeitaImagemFalsaETemaInativo() throws Exception {
        var falsa = new MockMultipartFile("imagem", "figura.png", "image/png", new byte[]{1, 2, 3});
        mvc.perform(formulario(2024, 3, 17, "MEDIA", falsa, primeiroTema).with(user(login).roles("MONITOR")).with(csrf()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("PNG ou JPEG válido")));
        banco.update("UPDATE tema SET ativo = false WHERE id = ?", primeiroTema);
        mvc.perform(formulario(2024, 3, 17, "MEDIA", imagem(), primeiroTema).with(user(login).roles("MONITOR")).with(csrf()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Selecione apenas temas ativos")));
        assertEquals(0, contarQuestoes());
    }

    @Test
    void protegeAcervoImagemEGabaritoPorPerfilECsrf() throws Exception {
        long id = cadastrar(2024, 3, 17, "MEDIA", primeiroTema);
        mvc.perform(get("/questoes").with(user("aluno").roles("ALUNO"))).andExpect(status().isForbidden());
        mvc.perform(get("/questoes/{id}", id).with(user("aluno").roles("ALUNO"))).andExpect(status().isForbidden());
        mvc.perform(get("/questoes/{id}/imagem", id).with(user("aluno").roles("ALUNO"))).andExpect(status().isForbidden());
        mvc.perform(get("/questoes/{id}", id).with(user("professor").roles("PROFESSOR"))).andExpect(status().isOk());
        mvc.perform(formulario(2024, 3, 18, "MEDIA", imagem(), primeiroTema).with(user(login).roles("MONITOR")))
            .andExpect(status().isForbidden());
    }

    @Test
    void imagemAusenteTemMensagemEDestinoRetorna404() throws Exception {
        long id = cadastrar(2024, 3, 17, "MEDIA", primeiroTema);
        String chave = banco.queryForObject("""
            SELECT a.chave_armazenamento FROM arquivo a JOIN questao q ON a.id = q.arquivo_id WHERE q.id = ?
            """, String.class, id);
        Files.delete(raiz.resolve(chave));
        mvc.perform(get("/questoes/{id}", id).with(user(login).roles("MONITOR")))
            .andExpect(content().string(containsString("A imagem desta questão está indisponível")));
        mvc.perform(get("/questoes/{id}/imagem", id).with(user(login).roles("MONITOR")))
            .andExpect(status().isNotFound());
    }

    private long tema(String nome) {
        return banco.queryForObject("""
            INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?) RETURNING id
            """, Long.class, nome, autor, autor);
    }

    private int contarQuestoes() {
        return banco.queryForObject("SELECT count(*) FROM questao WHERE criado_por_id = ?", Integer.class, autor);
    }

    private long contarArquivos() {
        return banco.queryForObject("SELECT count(*) FROM arquivo", Long.class);
    }

    private long cadastrar(int ano, int nivel, int numero, String dificuldade, long... temas) throws Exception {
        String destino = mvc.perform(formulario(ano, nivel, numero, dificuldade, imagem(), temas)
                .with(user(login).roles("MONITOR")).with(csrf()))
            .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();
        assertNotNull(destino);
        return Long.parseLong(destino.substring("/questoes/".length()));
    }

    private MockMultipartHttpServletRequestBuilder formulario(int ano, int nivel, int numero,
            String dificuldade, MockMultipartFile imagem, long... temas) {
        var requisicao = multipart("/questoes").file(imagem);
        requisicao.param("ano", Integer.toString(ano)).param("fase", "1").param("nivel", Integer.toString(nivel))
            .param("numero", Integer.toString(numero)).param("dificuldade", dificuldade).param("gabarito", "B");
        for (long tema : temas) requisicao.param("temas", Long.toString(tema));
        return requisicao;
    }

    private MockMultipartFile imagem() throws IOException {
        BufferedImage figura = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        figura.setRGB(12, 12, Color.BLUE.getRGB());
        var saida = new ByteArrayOutputStream();
        ImageIO.write(figura, "png", saida);
        return new MockMultipartFile("imagem", "C:\\fakepath\\figura.png", "image/png", saida.toByteArray());
    }
}
