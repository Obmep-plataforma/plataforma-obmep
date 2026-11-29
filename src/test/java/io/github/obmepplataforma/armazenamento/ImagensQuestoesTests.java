package io.github.obmepplataforma.armazenamento;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImagensQuestoesTests {
    @TempDir Path raiz;

    @Test
    void gravaComChaveRelativaEReabreComNovaInstancia() throws IOException {
        byte[] bytes = imagem("png", 640, 240);
        var salvo = new ImagensQuestoes(raiz.toString()).gravar(new ByteArrayInputStream(bytes), bytes.length);
        var reaberto = new ImagensQuestoes(raiz.toString());
        var arquivo = reaberto.localizar(salvo.chave()).orElseThrow();
        assertTrue(salvo.chave().matches("questoes/.+\\.png"));
        assertEquals("image/png", salvo.tipoMime());
        assertEquals(Files.size(arquivo), salvo.tamanhoBytes());
        assertEquals(640, ImageIO.read(arquivo.toFile()).getWidth());
        reaberto.remover(salvo.chave());
        assertTrue(reaberto.localizar(salvo.chave()).isEmpty());
    }

    @Test
    void otimizaJpegGrandePreservandoProporcao() throws IOException {
        byte[] bytes = imagem("jpeg", 4000, 1000);
        var armazenamento = new ImagensQuestoes(raiz.toString());
        var salvo = armazenamento.gravar(new ByteArrayInputStream(bytes), bytes.length);
        var imagem = ImageIO.read(armazenamento.localizar(salvo.chave()).orElseThrow().toFile());
        assertEquals("image/jpeg", salvo.tipoMime());
        assertEquals(3200, imagem.getWidth());
        assertEquals(800, imagem.getHeight());
    }

    @Test
    void recusaFormatoInvalidoDimensaoEArquivoExcessivos() throws IOException {
        var armazenamento = new ImagensQuestoes(raiz.toString());
        byte[] dados = {1, 2, 3};
        byte[] gif = imagem("gif", 50, 50);
        byte[] largo = imagem("png", 8193, 1);
        assertThrows(IllegalArgumentException.class, () -> armazenamento.gravar(new ByteArrayInputStream(dados), dados.length));
        assertThrows(IllegalArgumentException.class, () -> armazenamento.gravar(new ByteArrayInputStream(gif), gif.length));
        assertThrows(IllegalArgumentException.class, () -> armazenamento.gravar(new ByteArrayInputStream(largo), largo.length));
        assertThrows(IllegalArgumentException.class,
            () -> armazenamento.gravar(new ByteArrayInputStream(dados), ImagensQuestoes.LIMITE_BYTES + 1));
        assertThrows(IllegalArgumentException.class, () -> armazenamento.localizar("questoes/../outro.png"));
        assertFalse(Files.exists(raiz.resolve("questoes")));
    }

    @Test
    void falhaDeDiretorioNaoPublicaArquivo() throws IOException {
        byte[] bytes = imagem("png", 64, 64);
        Files.createFile(raiz.resolve("questoes"));
        assertThrows(IOException.class,
            () -> new ImagensQuestoes(raiz.toString()).gravar(new ByteArrayInputStream(bytes), bytes.length));
        assertTrue(Files.isRegularFile(raiz.resolve("questoes")));
        assertEquals(0, Files.size(raiz.resolve("questoes")));
    }

    private byte[] imagem(String formato, int largura, int altura) throws IOException {
        var saida = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(largura, altura, BufferedImage.TYPE_INT_RGB), formato, saida));
        return saida.toByteArray();
    }
}
