package io.github.obmepplataforma.material;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Component
class PdfsMateriais {
    static final int LIMITE_BYTES = 8 * 1024 * 1024;
    private static final String DIRETORIO = "materiais/";
    private static final Pattern CHAVE = Pattern.compile("materiais/[0-9a-f-]{36}\\.pdf");
    private static final Pattern CABECALHO = Pattern.compile("%PDF-(?:1\\.[0-7]|2\\.0)[\\r\\n]");
    private static final Logger LOG = LoggerFactory.getLogger(PdfsMateriais.class);

    record Pdf(String chave, String nome, long tamanho) {}

    static class FalhaAoGravar extends RuntimeException {
        FalhaAoGravar(IOException causa) { super(causa); }
    }

    private final Path pasta;

    PdfsMateriais(@Value("${obmep.armazenamento.raiz}") String raiz) {
        pasta = Path.of(raiz).toAbsolutePath().normalize().resolve("materiais");
    }

    Pdf gravar(MultipartFile arquivo) {
        if (arquivo == null || arquivo.isEmpty()) {
            throw new IllegalArgumentException("Selecione um PDF para publicar.");
        }
        if (arquivo.getSize() > LIMITE_BYTES) {
            throw new IllegalArgumentException("O PDF deve ter até 8 MiB.");
        }
        String nome = nomeParaDownload(arquivo.getOriginalFilename());
        try (var entrada = arquivo.getInputStream()) {
            byte[] dados = entrada.readNBytes(LIMITE_BYTES + 1);
            validarConteudo(dados);
            String nomeFisico = UUID.randomUUID() + ".pdf";
            Path destino = pasta.resolve(nomeFisico);
            Files.createDirectories(pasta);
            Path temporario = Files.createTempFile(pasta, ".envio-", ".tmp");
            try {
                Files.write(temporario, dados);
                moverParaDestino(temporario, destino);
            } finally {
                Files.deleteIfExists(temporario);
            }
            removerAoDesfazerTransacao(destino);
            return new Pdf(DIRETORIO + nomeFisico, nome, dados.length);
        } catch (IOException erro) {
            throw new FalhaAoGravar(erro);
        }
    }

    Optional<Path> localizar(String chave) {
        if (!CHAVE.matcher(chave).matches()) return Optional.empty();
        Path arquivo = pasta.resolve(chave.substring(DIRETORIO.length()));
        return Files.isRegularFile(arquivo, LinkOption.NOFOLLOW_LINKS) ? Optional.of(arquivo) : Optional.empty();
    }

    private void validarConteudo(byte[] dados) {
        if (dados.length > LIMITE_BYTES) {
            throw new IllegalArgumentException("O PDF deve ter até 8 MiB.");
        }
        int fim = Math.max(0, dados.length - 1024);
        String cabecalho = new String(dados, 0, Math.min(dados.length, 9), StandardCharsets.US_ASCII);
        String rodape = new String(dados, fim, dados.length - fim, StandardCharsets.US_ASCII);
        if (!CABECALHO.matcher(cabecalho).matches() || !rodape.stripTrailing().endsWith("%%EOF")) {
            throw new IllegalArgumentException("Selecione um arquivo PDF válido.");
        }
    }

    private String nomeParaDownload(String nome) {
        String caminho = nome == null ? "" : nome.replace('\\', '/');
        String base = caminho.substring(caminho.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").strip();
        if (base.isEmpty() || ".".equals(base) || "..".equals(base)) return "material.pdf";
        String nomePdf = base.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf") ? base : base + ".pdf";
        if (nomePdf.length() > 255) {
            throw new IllegalArgumentException("Use um nome de arquivo de até 255 caracteres.");
        }
        return nomePdf;
    }

    private void moverParaDestino(Path temporario, Path destino) throws IOException {
        try {
            Files.move(temporario, destino, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException erro) {
            Files.move(temporario, destino);
        }
    }

    private void removerAoDesfazerTransacao(Path destino) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_ROLLED_BACK) return;
                try {
                    Files.deleteIfExists(destino);
                } catch (IOException erro) {
                    LOG.error("Não foi possível remover o PDF de uma publicação desfeita: {}", destino.getFileName(), erro);
                }
            }
        });
    }
}
