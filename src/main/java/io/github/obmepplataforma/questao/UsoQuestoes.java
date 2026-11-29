package io.github.obmepplataforma.questao;

import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UsoQuestoes {
    private final Questoes questoes;

    UsoQuestoes(Questoes questoes) {
        this.questoes = questoes;
    }

    /** Registra os IDs exatos antes de expor as questões, na transação que inicia a tentativa ou o diagnóstico. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void registrar(Collection<Long> versoes) {
        var ids = Set.copyOf(versoes);
        if (ids.isEmpty()) return;
        var encontradas = questoes.buscarParaRegistrarUso(ids);
        if (encontradas.size() != ids.size()) {
            throw new IllegalArgumentException("Há versões de questão que não existem no acervo.");
        }
        Instant agora = Instant.now();
        encontradas.forEach(questao -> questao.registrarUso(agora));
    }
}
