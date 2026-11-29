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
import java.time.OffsetDateTime;
import java.util.List;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class QuestoesWebTests {
    @TempDir static Path raiz;
    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    @Autowired UsoQuestoes uso;
    @Autowired PlatformTransactionManager transacoes;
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
        mvc.perform(get("/questoes/{id}/editar", id).with(user("aluno").roles("ALUNO"))).andExpect(status().isForbidden());
        mvc.perform(get("/questoes/{id}/retirar", id).with(user("aluno").roles("ALUNO"))).andExpect(status().isForbidden());
        mvc.perform(edicao(id, 17, "C", null, primeiroTema).with(user("aluno").roles("ALUNO")).with(csrf()))
            .andExpect(status().isForbidden());
        mvc.perform(post("/questoes/{id}/retirar", id).param("atualizadoEm", carimbo(id))
                .with(user("aluno").roles("ALUNO")).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(edicao(id, 17, "C", null, primeiroTema).with(user(login).roles("MONITOR")))
            .andExpect(status().isForbidden());
        mvc.perform(post("/questoes/{id}/retirar", id).with(user(login).roles("MONITOR"))).andExpect(status().isForbidden());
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

    @Test
    void editaQuestaoIneditaNoMesmoIdEAtualizaSomenteAImagemTrocada() throws Exception {
        long id = cadastrar(2024, 3, 17, "MEDIA", primeiroTema, segundoTema);
        Path imagemAnterior = imagemSalva(id);
        mvc.perform(get("/questoes").with(user(login).roles("MONITOR")))
            .andExpect(content().string(containsString("href=\"/questoes/" + id + "/editar\"")));
        mvc.perform(get("/questoes/{id}/editar", id).with(user(login).roles("MONITOR")))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("value=\"2024\"")))
            .andExpect(content().string(containsString("value=\"B\" selected=\"selected\"")))
            .andExpect(content().string(containsString("Ver imagem atual")));

        mvc.perform(edicao(id, 18, "C", null, segundoTema).with(user(login).roles("MONITOR")).with(csrf()))
            .andExpect(redirectedUrl("/questoes/" + id));
        assertEquals(imagemAnterior, imagemSalva(id));
        assertEquals(List.of(segundoTema), temasSalvos(id));
        assertEquals(1, contarQuestoes());

        mvc.perform(edicao(id, 18, "C", imagem(Color.RED), segundoTema)
                .with(user(login).roles("PROFESSOR")).with(csrf()))
            .andExpect(redirectedUrl("/questoes/" + id));
        assertFalse(Files.exists(imagemAnterior));
        assertEquals(Color.RED.getRGB(), ImageIO.read(imagemSalva(id).toFile()).getRGB(12, 12));
        assertEquals(1, banco.queryForObject("SELECT versao FROM questao WHERE id = ?", Integer.class, id));
    }

    @Test
    void revisaQuestaoUsadaEmCadeiaComGabaritoTemasEImagensPreservados() throws Exception {
        long original = cadastrar(2024, 3, 17, "FACIL", primeiroTema);
        Path imagemOriginal = imagemSalva(original);
        registrarUso(original);
        mvc.perform(get("/questoes/{id}/editar", original).with(user(login).roles("MONITOR")))
            .andExpect(content().string(containsString("Esta questão já foi usada")));
        mvc.perform(edicao(original, 17, "B", null, primeiroTema)
                .with(user(login).roles("MONITOR")).with(csrf()))
            .andExpect(redirectedUrl("/questoes/" + original));

        long revisao = destinoDaEdicao(original, 17, "D", null, segundoTema);
        assertNotEquals(original, revisao);
        assertNotEquals(imagemOriginal, imagemSalva(revisao));
        assertArrayEquals(Files.readAllBytes(imagemOriginal), Files.readAllBytes(imagemSalva(revisao)));
        assertEquals(original, banco.queryForObject("SELECT questao_anterior_id FROM questao WHERE id = ?", Long.class, revisao));
        assertEquals(2, banco.queryForObject("SELECT versao FROM questao WHERE id = ?", Integer.class, revisao));
        assertEquals("B", banco.queryForObject("SELECT gabarito FROM questao WHERE id = ?", String.class, original));
        assertEquals("D", banco.queryForObject("SELECT gabarito FROM questao WHERE id = ?", String.class, revisao));
        assertEquals(List.of(primeiroTema), temasSalvos(original));
        assertEquals(List.of(segundoTema), temasSalvos(revisao));
        assertFalse(banco.queryForObject("SELECT ativo FROM questao WHERE id = ?", Boolean.class, original));

        registrarUso(revisao);
        long ultima = destinoDaEdicao(revisao, 18, "E", imagem(Color.RED), primeiroTema);
        assertEquals(3, banco.queryForObject("SELECT versao FROM questao WHERE id = ?", Integer.class, ultima));
        assertEquals(revisao, banco.queryForObject("SELECT questao_anterior_id FROM questao WHERE id = ?", Long.class, ultima));
        assertEquals(Color.BLUE.getRGB(), ImageIO.read(imagemSalva(revisao).toFile()).getRGB(12, 12));
        assertEquals(Color.RED.getRGB(), ImageIO.read(imagemSalva(ultima).toFile()).getRGB(12, 12));
        mvc.perform(get("/questoes/{id}", revisao).with(user(login).roles("MONITOR")))
            .andExpect(content().string(containsString("Versão anterior")))
            .andExpect(content().string(containsString("Versão seguinte")))
            .andExpect(content().string(containsString("Substituída")));
        mvc.perform(get("/questoes/{id}/imagem", original).with(user(login).roles("MONITOR"))).andExpect(status().isOk());
        mvc.perform(get("/questoes/{id}/editar", original).with(user(login).roles("MONITOR"))).andExpect(status().isNotFound());
        mvc.perform(get("/questoes").param("tema", String.valueOf(primeiroTema)).with(user(login).roles("MONITOR")))
            .andExpect(content().string(not(containsString("href=\"/questoes/" + original + "\""))))
            .andExpect(content().string(containsString("href=\"/questoes/" + ultima + "\"")));
    }

    @Test
    void retiraQuestaoComConfirmacaoESemApagarDadosDoAcervo() throws Exception {
        long id = cadastrar(2024, 3, 17, "MEDIA", primeiroTema);
        registrarUso(id);
        mvc.perform(get("/questoes/{id}/retirar", id).with(user(login).roles("MONITOR")))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Retirar questão do acervo?")))
            .andExpect(content().string(containsString("Cancelar")));
        assertTrue(banco.queryForObject("SELECT ativo FROM questao WHERE id = ?", Boolean.class, id));

        var carimbo = carimbo(id);
        mvc.perform(post("/questoes/{id}/retirar", id).with(user(login).roles("MONITOR")).with(csrf())
                .param("atualizadoEm", carimbo)).andExpect(redirectedUrl("/questoes/" + id));
        mvc.perform(post("/questoes/{id}/retirar", id).with(user(login).roles("MONITOR")).with(csrf())
                .param("atualizadoEm", carimbo)).andExpect(status().isConflict());
        assertEquals(1, contarQuestoes());
        assertEquals(List.of(primeiroTema), temasSalvos(id));
        assertTrue(Files.isRegularFile(imagemSalva(id)));
        String link = "href=\"/questoes/" + id + "\"";
        mvc.perform(get("/questoes").with(user(login).roles("MONITOR")))
            .andExpect(content().string(not(containsString(link))));
        mvc.perform(get("/questoes").param("retiradas", "true").with(user(login).roles("MONITOR")))
            .andExpect(content().string(containsString(link)));
        mvc.perform(get("/questoes/{id}", id).with(user(login).roles("MONITOR")))
            .andExpect(content().string(containsString("Retirada")))
            .andExpect(content().string(not(containsString("Retirar do acervo"))));
    }

    @Test
    void revisaoComOrigemOcupadaPreservaVersaoDisponivelENaoDeixaArquivoOrfao() throws Exception {
        long original = cadastrar(2024, 3, 17, "MEDIA", primeiroTema);
        cadastrar(2024, 3, 18, "MEDIA", segundoTema);
        registrarUso(original);
        long arquivosAntes = contarArquivos();
        mvc.perform(edicao(original, 18, "E", imagem(Color.RED), segundoTema)
                .with(user(login).roles("MONITOR")).with(csrf()))
            .andExpect(status().isOk()).andExpect(content().string(containsString("Já existe uma questão")));
        assertTrue(banco.queryForObject("SELECT ativo FROM questao WHERE id = ?", Boolean.class, original));
        assertEquals(List.of(primeiroTema), temasSalvos(original));
        assertEquals(2, contarQuestoes());
        assertEquals(arquivosAntes, contarArquivos());
        try (var itens = Files.list(raiz.resolve("questoes"))) { assertEquals(2, itens.count()); }
    }

    @Test
    void permiteManterTemaInativoJaVinculadoEBloqueiaFormularioDesatualizado() throws Exception {
        long id = cadastrar(2024, 3, 17, "MEDIA", primeiroTema);
        banco.update("UPDATE tema SET ativo = false WHERE id IN (?, ?)", primeiroTema, segundoTema);
        mvc.perform(get("/questoes/{id}/editar", id).with(user(login).roles("MONITOR")))
            .andExpect(content().string(containsString(nomePrimeiroTema + " (inativo)")));
        mvc.perform(edicao(id, 17, "C", null, segundoTema).with(user(login).roles("MONITOR")).with(csrf()))
            .andExpect(content().string(containsString("selecione um tema ativo")));
        var desatualizada = edicao(id, 17, "E", null, primeiroTema).with(user(login).roles("MONITOR")).with(csrf());
        assertEquals(id, destinoDaEdicao(id, 17, "C", null, primeiroTema));
        mvc.perform(desatualizada).andExpect(status().isConflict());
        assertEquals("C", banco.queryForObject("SELECT gabarito FROM questao WHERE id = ?", String.class, id));
    }

    @Test
    void registroDoUsoEAtomicoComATentativaEPreservaOPrimeiroInstante() throws Exception {
        long id = cadastrar(2024, 3, 17, "MEDIA", primeiroTema);
        new TransactionTemplate(transacoes).executeWithoutResult(transacao -> {
            uso.registrar(List.of(id));
            transacao.setRollbackOnly();
        });
        assertNull(banco.queryForObject("SELECT primeiro_uso_em FROM questao WHERE id = ?", OffsetDateTime.class, id));
        registrarUso(id);
        var primeiroUso = banco.queryForObject("SELECT primeiro_uso_em FROM questao WHERE id = ?", OffsetDateTime.class, id);
        assertNotNull(primeiroUso);
        registrarUso(id);
        assertEquals(primeiroUso, banco.queryForObject("SELECT primeiro_uso_em FROM questao WHERE id = ?", OffsetDateTime.class, id));
    }

    private Path imagemSalva(long id) {
        return raiz.resolve(banco.queryForObject("""
            SELECT a.chave_armazenamento FROM arquivo a JOIN questao q ON a.id = q.arquivo_id WHERE q.id = ?
            """, String.class, id));
    }

    private List<Long> temasSalvos(long id) {
        return banco.queryForList("SELECT tema_id FROM questao_tema WHERE questao_id = ? ORDER BY tema_id", Long.class, id);
    }

    private String carimbo(long id) {
        return banco.queryForObject("SELECT atualizado_em FROM questao WHERE id = ?", OffsetDateTime.class, id).toInstant().toString();
    }

    private void registrarUso(long id) {
        new TransactionTemplate(transacoes).executeWithoutResult(transacao -> uso.registrar(List.of(id)));
    }

    private long destinoDaEdicao(long id, int numero, String gabarito, MockMultipartFile imagem, long tema) throws Exception {
        String destino = mvc.perform(edicao(id, numero, gabarito, imagem, tema).with(user(login).roles("MONITOR")).with(csrf()))
            .andExpect(status().is3xxRedirection()).andReturn().getResponse().getRedirectedUrl();
        assertNotNull(destino);
        return Long.parseLong(destino.substring("/questoes/".length()));
    }

    private MockMultipartHttpServletRequestBuilder edicao(long id, int numero, String gabarito, MockMultipartFile imagem, long tema) {
        var requisicao = multipart("/questoes/{id}/editar", id);
        if (imagem != null) requisicao.file(imagem);
        requisicao.param("atualizadoEm", carimbo(id)).param("ano", "2024").param("fase", "1").param("nivel", "3")
            .param("numero", Integer.toString(numero)).param("dificuldade", "FACIL").param("gabarito", gabarito)
            .param("temas", Long.toString(tema));
        return requisicao;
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
        return imagem(Color.BLUE);
    }

    private MockMultipartFile imagem(Color cor) throws IOException {
        BufferedImage figura = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        figura.setRGB(12, 12, cor.getRGB());
        var saida = new ByteArrayOutputStream();
        ImageIO.write(figura, "png", saida);
        return new MockMultipartFile("imagem", "C:\\fakepath\\figura.png", "image/png", saida.toByteArray());
    }
}
