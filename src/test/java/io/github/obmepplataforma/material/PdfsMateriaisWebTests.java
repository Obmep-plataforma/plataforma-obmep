package io.github.obmepplataforma.material;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class PdfsMateriaisWebTests {
    private static final String GESTAO = "/gestao/materiais";
    private static final String ESTUDO = "/estudo/materiais";
    private static final byte[] ASSINATURA_PDF = "%PDF-1.7\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);
    @TempDir static Path raiz;

    @DynamicPropertySource
    static void configurarRaiz(DynamicPropertyRegistry propriedades) {
        propriedades.add("obmep.armazenamento.raiz", () -> raiz.toString());
    }

    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    @Autowired CatalogoMateriais catalogo;
    @Autowired PlatformTransactionManager transacoes;
    MockMvc mvc;
    String login = "pdf-material-" + UUID.randomUUID();
    long autor;
    long tema;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        autor = banco.queryForObject("""
            INSERT INTO usuario (login, nome, perfil, senha_hash, deve_trocar_senha)
            VALUES (?, 'Professor de teste', 'PROFESSOR', 'hash-teste', false) RETURNING id
            """, Long.class, login);
        tema = banco.queryForObject("""
            INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?) RETURNING id
            """, Long.class, "Tema PDF " + UUID.randomUUID(), autor, autor);
    }

    @AfterEach
    void limpar() throws Exception {
        var arquivos = banco.queryForList("""
            SELECT a.chave_armazenamento FROM arquivo a JOIN material m ON m.arquivo_id = a.id
            WHERE m.criado_por_id = ?
            """, String.class, autor);
        banco.update("DELETE FROM material_tema WHERE material_id IN (SELECT id FROM material WHERE criado_por_id = ?)", autor);
        banco.update("DELETE FROM material WHERE criado_por_id = ?", autor);
        for (String chave : arquivos) {
            banco.update("DELETE FROM arquivo WHERE chave_armazenamento = ?", chave);
            Files.deleteIfExists(raiz.resolve(chave));
        }
        banco.update("DELETE FROM tema WHERE id = ?", tema);
        banco.update("DELETE FROM usuario WHERE id = ?", autor);
        Path pasta = raiz.resolve("materiais");
        if (Files.isRegularFile(pasta)) Files.delete(pasta);
    }

    private RequestPostProcessor professor() { return user(login).roles("PROFESSOR"); }
    private RequestPostProcessor aluno() { return user("aluno-pdf").roles("ALUNO"); }

    private MockMultipartFile arquivo(String nome, byte[] dados) {
        return new MockMultipartFile("pdf", nome, "application/pdf", dados);
    }

    private MockMultipartHttpServletRequestBuilder publicacao(MockMultipartFile pdf) {
        return multipart(GESTAO).file(pdf).param("titulo", "Apostila de geometria").param("formato", "ARQUIVO")
            .param("temas", Long.toString(tema)).with(csrf()).with(professor());
    }

    @Test
    void persisteArquivoEPermiteDownloadSomenteEnquantoAtivoParaAluno() throws Exception {
        mvc.perform(publicacao(arquivo("C:/documentos/Apostila de Geometría.pdf", ASSINATURA_PDF)))
            .andExpect(redirectedUrl(GESTAO));
        long id = banco.queryForObject("SELECT id FROM material WHERE criado_por_id = ?", Long.class, autor);
        String chave = banco.queryForObject("""
            SELECT a.chave_armazenamento FROM material m JOIN arquivo a ON a.id = m.arquivo_id WHERE m.id = ?
            """, String.class, id);
        assertTrue(chave.matches("materiais/[0-9a-f-]{36}\\.pdf"));
        assertArrayEquals(ASSINATURA_PDF, Files.readAllBytes(raiz.resolve(chave)));
        assertTrue(new PdfsMateriais(raiz.toString()).localizar(chave).isPresent());

        String baixar = ESTUDO + "/" + id + "/pdf";
        mvc.perform(get(ESTUDO).with(aluno()))
            .andExpect(content().string(containsString("href=\"" + baixar + "\"")));
        var resposta = mvc.perform(get(baixar).with(aluno())).andExpect(status().isOk())
            .andExpect(content().contentType("application/pdf")).andExpect(content().bytes(ASSINATURA_PDF))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
            .andReturn().getResponse();
        var destino = ContentDisposition.parse(resposta.getHeader(HttpHeaders.CONTENT_DISPOSITION));
        assertEquals("attachment", destino.getType());
        assertEquals("Apostila de Geometría.pdf", destino.getFilename());

        String baixarGestao = GESTAO + "/" + id + "/pdf";
        mvc.perform(get(baixar)).andExpect(status().is3xxRedirection());
        mvc.perform(get(baixarGestao).with(aluno())).andExpect(status().isForbidden());
        mvc.perform(post(GESTAO + "/" + id + "/situacao").param("ativo", "false").with(csrf()).with(professor()))
            .andExpect(redirectedUrl(GESTAO));
        mvc.perform(get(baixar).with(aluno())).andExpect(status().isNotFound());
        mvc.perform(get(baixarGestao).with(professor())).andExpect(status().isOk());
    }

    @Test
    void recusaPdfInvalidoGrandeOuComUrlSemCriarRegistro() throws Exception {
        mvc.perform(publicacao(arquivo("falso.pdf", "<html>inválido</html>".getBytes(StandardCharsets.UTF_8))))
            .andExpect(content().string(containsString("Selecione um arquivo PDF válido")));
        mvc.perform(publicacao(arquivo("grande.pdf", new byte[PdfsMateriais.LIMITE_BYTES + 1])))
            .andExpect(content().string(containsString("O PDF deve ter até 8 MiB")));
        mvc.perform(publicacao(arquivo("apostila.pdf", ASSINATURA_PDF)).param("url", "https://example.org"))
            .andExpect(content().string(containsString("Deixe o endereço do link em branco")));
        assertEquals(0, materiais());
        assertEquals(0, arquivosNoDisco());
    }

    @Test
    void recuperaFalhaDeGravacaoSemPublicarMaterial() throws Exception {
        Path pasta = raiz.resolve("materiais");
        Files.deleteIfExists(pasta);
        Files.createFile(pasta);
        mvc.perform(publicacao(arquivo("apostila.pdf", ASSINATURA_PDF)))
            .andExpect(status().isServiceUnavailable())
            .andExpect(content().string(containsString("Não foi possível salvar o PDF")));
        assertEquals(0, materiais());
    }

    @Test
    void desfazerTransacaoRemoveArquivoEReverteMetadados() throws Exception {
        long metadadosAntes = banco.queryForObject("SELECT count(*) FROM arquivo", Long.class);
        var dados = new CatalogoMateriais.Publicacao("PDF em teste", null, List.of(tema),
            CatalogoMateriais.Formato.ARQUIVO, null);
        new TransactionTemplate(transacoes).executeWithoutResult(transacao -> {
            catalogo.publicar(dados, arquivo("apostila.pdf", ASSINATURA_PDF), login);
            assertEquals(1, materiais());
            transacao.setRollbackOnly();
        });
        assertEquals(0, materiais());
        assertEquals(metadadosAntes, banco.queryForObject("SELECT count(*) FROM arquivo", Long.class));
        assertEquals(0, arquivosNoDisco());
    }

    private int materiais() {
        return banco.queryForObject("SELECT count(*) FROM material WHERE criado_por_id = ?", Integer.class, autor);
    }

    private long arquivosNoDisco() throws Exception {
        Path pasta = raiz.resolve("materiais");
        if (!Files.isDirectory(pasta)) return 0;
        try (var arquivos = Files.list(pasta)) {
            return arquivos.count();
        }
    }
}
