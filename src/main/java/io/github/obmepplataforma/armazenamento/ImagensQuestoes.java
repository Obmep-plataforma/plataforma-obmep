package io.github.obmepplataforma.armazenamento;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import javax.imageio.IIOImage;
import javax.imageio.IIOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ImagensQuestoes {
    public static final long LIMITE_BYTES = 8L * 1024 * 1024;
    private static final int LADO_OTIMIZADO = 3200;
    private static final int LADO_MAXIMO = 8192;
    private static final long PIXELS_MAXIMOS = 16_000_000;
    private final Path pasta;

    public record Imagem(String chave, String tipoMime, long tamanhoBytes) {}
    private record Original(BufferedImage pixels, String formato) {}

    @FunctionalInterface
    private interface EscritaImagem {
        void escrever(Path destino) throws IOException;
    }

    public ImagensQuestoes(@Value("${obmep.armazenamento.raiz}") String raiz) {
        pasta = Path.of(raiz).toAbsolutePath().normalize().resolve("questoes");
    }

    public Imagem gravar(InputStream entrada, long tamanho) throws IOException {
        if (tamanho <= 0 || tamanho > LIMITE_BYTES) {
            throw new IllegalArgumentException("Envie uma imagem PNG ou JPEG de até 8 MiB.");
        }
        Original original = ler(entrada);
        BufferedImage otimizada = otimizar(original.pixels(), original.formato());
        return publicar(original.formato(), destino -> escrever(otimizada, original.formato(), destino));
    }

    public Imagem copiar(String chave) throws IOException {
        Path origem = localizar(chave).orElseThrow(() -> new IllegalArgumentException(
            "A imagem atual está indisponível. Envie uma nova imagem para salvar a revisão."));
        String formato = chave.endsWith(".png") ? "png" : "jpeg";
        return publicar(formato, destino -> Files.copy(origem, destino, StandardCopyOption.REPLACE_EXISTING));
    }

    private Original ler(InputStream entrada) throws IOException {
        try (var dados = new MemoryCacheImageInputStream(entrada)) {
            var leitores = ImageIO.getImageReaders(dados);
            if (!leitores.hasNext()) throw formatoInvalido();
            var leitor = leitores.next();
            try {
                leitor.setInput(dados, true, true);
                String formato = leitor.getFormatName().toLowerCase(Locale.ROOT);
                if (!formato.equals("png") && !formato.equals("jpeg")) throw formatoInvalido();
                int largura = leitor.getWidth(0);
                int altura = leitor.getHeight(0);
                if (largura <= 0 || altura <= 0 || largura > LADO_MAXIMO || altura > LADO_MAXIMO
                        || (long) largura * altura > PIXELS_MAXIMOS) {
                    throw new IllegalArgumentException("A imagem tem dimensões excessivas. Reduza a resolução e tente novamente.");
                }
                BufferedImage imagem = leitor.read(0);
                if (imagem == null) throw formatoInvalido();
                return new Original(imagem, formato);
            } finally {
                leitor.dispose();
            }
        } catch (IIOException erro) {
            throw new IllegalArgumentException("A imagem não pôde ser lida. Envie um PNG ou JPEG válido.", erro);
        }
    }

    private BufferedImage otimizar(BufferedImage original, String formato) {
        int largura = original.getWidth();
        int altura = original.getHeight();
        int maior = Math.max(largura, altura);
        if (maior <= LADO_OTIMIZADO) return original;
        double escala = (double) LADO_OTIMIZADO / maior;
        BufferedImage destino = new BufferedImage(Math.max(1, (int) Math.round(largura * escala)),
            Math.max(1, (int) Math.round(altura * escala)),
            formato.equals("png") && original.getColorModel().hasAlpha()
                ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D desenho = destino.createGraphics();
        try {
            desenho.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            desenho.drawImage(original, 0, 0, destino.getWidth(), destino.getHeight(), null);
        } finally {
            desenho.dispose();
        }
        return destino;
    }

    private Imagem publicar(String formato, EscritaImagem escrita) throws IOException {
        Files.createDirectories(pasta);
        String nome = UUID.randomUUID() + (formato.equals("png") ? ".png" : ".jpg");
        Path temporario = Files.createTempFile(pasta, ".upload-", ".tmp");
        try {
            escrita.escrever(temporario);
            long tamanho = Files.size(temporario);
            if (tamanho > LIMITE_BYTES) {
                throw new IllegalArgumentException("A imagem ainda excede 8 MiB. Reduza a resolução e tente novamente.");
            }
            Files.move(temporario, pasta.resolve(nome), StandardCopyOption.ATOMIC_MOVE);
            return new Imagem("questoes/" + nome, "image/" + formato, tamanho);
        } finally {
            Files.deleteIfExists(temporario);
        }
    }

    private void escrever(BufferedImage imagem, String formato, Path destino) throws IOException {
        var escritor = ImageIO.getImageWritersByFormatName(formato).next();
        try (var saida = ImageIO.createImageOutputStream(destino.toFile())) {
            escritor.setOutput(saida);
            var parametros = escritor.getDefaultWriteParam();
            if (formato.equals("jpeg")) {
                parametros.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                parametros.setCompressionQuality(0.92f);
            }
            escritor.write(null, new IIOImage(imagem, null, null), parametros);
        } finally {
            escritor.dispose();
        }
    }

    public Optional<Path> localizar(String chave) {
        Path arquivo = caminho(chave);
        return Files.isRegularFile(arquivo, LinkOption.NOFOLLOW_LINKS) && Files.isReadable(arquivo)
            ? Optional.of(arquivo) : Optional.empty();
    }

    public void remover(String chave) throws IOException {
        Files.deleteIfExists(caminho(chave));
    }

    private Path caminho(String chave) {
        if (chave == null || !chave.matches("questoes/[0-9a-f-]{36}\\.(png|jpg)")) {
            throw new IllegalArgumentException("Referência de imagem inválida.");
        }
        return pasta.resolve(chave.substring("questoes/".length()));
    }

    private static IllegalArgumentException formatoInvalido() {
        return new IllegalArgumentException("Envie um PNG ou JPEG válido.");
    }
}
