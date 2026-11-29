package io.github.obmepplataforma.questao;

import java.nio.file.Path;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class ConsultaImagemQuestao {
    public record Conteudo(Path arquivo, String tipoMime) {}

    private final AcervoQuestoes acervo;

    ConsultaImagemQuestao(AcervoQuestoes acervo) {
        this.acervo = acervo;
    }

    public Optional<Conteudo> buscar(long questao) {
        return acervo.imagem(questao).map(imagem -> new Conteudo(imagem.arquivo(), imagem.tipoMime()));
    }
}
