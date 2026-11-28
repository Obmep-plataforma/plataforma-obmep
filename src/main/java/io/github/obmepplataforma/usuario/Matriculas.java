package io.github.obmepplataforma.usuario;

import java.util.Optional;
import org.springframework.data.domain.Limit;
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

    /** Id da participação ativa na edição vigente mais recente, com datas inclusivas no fuso de São Paulo. */
    @Transactional(readOnly = true)
    public Optional<Long> participacaoAtual(String login) {
        return participacoes.buscarVigentes(login, Edicao.hoje(), Limit.of(1)).stream().findFirst()
            .map(Participacao::id);
    }
}
