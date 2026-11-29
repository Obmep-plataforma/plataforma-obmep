package io.github.obmepplataforma.questao;

import io.github.obmepplataforma.armazenamento.ImagensQuestoes.Imagem;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "arquivo")
class Arquivo {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String chaveArmazenamento;
    private String nomeOriginal;
    private String tipoMime;
    private long tamanhoBytes;
    private Instant enviadoEm;

    protected Arquivo() {}

    Arquivo(Imagem imagem, String nomeOriginal, Instant envio) {
        substituir(imagem, nomeOriginal, envio);
    }

    void substituir(Imagem imagem, String nomeOriginal, Instant envio) {
        chaveArmazenamento = imagem.chave();
        this.nomeOriginal = nomeOriginal;
        tipoMime = imagem.tipoMime();
        tamanhoBytes = imagem.tamanhoBytes();
        enviadoEm = envio;
    }

    String chave() { return chaveArmazenamento; }
    String nomeOriginal() { return nomeOriginal; }
    String tipoMime() { return tipoMime; }
}
