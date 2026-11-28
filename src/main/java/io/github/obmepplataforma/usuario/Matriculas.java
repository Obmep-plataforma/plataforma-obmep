package io.github.obmepplataforma.usuario;

import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Para os outros módulos (plano semanal, simulado, diagnóstico, acompanhamento):
 * descobre a matrícula do aluno logado sem depender das classes internas deste pacote.
 */
@Service
public class Matriculas {
    private final Participacoes participacoes;

    Matriculas(Participacoes participacoes) {
        this.participacoes = participacoes;
    }

    /** Id da participação ativa do aluno na edição ativa mais recente, ou vazio se ele não estiver matriculado. */
    @Transactional(readOnly = true)
    public Optional<Long> participacaoAtual(String login) {
        return participacoes.findFirstByUsuarioLoginAndAtivoTrueAndEdicaoAtivoTrueOrderByEdicaoAnoDesc(login)
            .map(Participacao::id);
    }
}
