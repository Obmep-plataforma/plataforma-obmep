package io.github.obmepplataforma.simulado;

import io.github.obmepplataforma.questao.Dificuldade;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Gera o simulado pessoal do aluno (RF09) a partir do acervo ativo. */
@Service
class GeracaoSimulado {
    static final int MINIMO_QUESTOES = 1;
    static final int MAXIMO_QUESTOES = 20;
    private static final int LIMITE_TITULO = 150;

    record Pedido(List<Long> temas, Dificuldade dificuldade, Integer quantidade) {}

    /** Resposta de Q07: com acervo insuficiente, a geração é barrada e nenhum simulado é criado. */
    static class AcervoInsuficiente extends IllegalArgumentException {
        private final int disponiveis;

        AcervoInsuficiente(int disponiveis) {
            super(disponiveis == 0
                ? "Não há questões no acervo para esses temas e essa dificuldade."
                : "O acervo tem só " + (disponiveis == 1 ? "1 questão" : disponiveis + " questões")
                    + " para esses temas e essa dificuldade. Escolha até " + disponiveis + " ou mude os filtros.");
            this.disponiveis = disponiveis;
        }

        int disponiveis() { return disponiveis; }
    }

    private final Atividades atividades;
    private final VinculosSimulado vinculos;
    private final Clock relogio;

    GeracaoSimulado(Atividades atividades, VinculosSimulado vinculos, @Qualifier("relogioSimulado") Clock relogio) {
        this.atividades = atividades;
        this.vinculos = vinculos;
        this.relogio = relogio.withZone(CalendarioSimulado.FUSO);
    }

    @Transactional
    public long gerar(String login, Pedido pedido) {
        Set<Long> temas = validar(pedido);
        var matricula = vinculos.matriculaAtual(login, LocalDate.now(relogio), true)
            .orElseThrow(() -> new AccessDeniedException("É necessário ter uma matrícula ativa para gerar simulados."));
        var escolhidos = vinculos.temasAtivos(temas);
        if (escolhidos.size() != temas.size()) {
            throw new IllegalArgumentException("Escolha apenas temas ativos do acervo.");
        }
        List<Long> elegiveis = new ArrayList<>(vinculos.questoesElegiveis(temas, pedido.dificuldade()));
        if (elegiveis.size() < pedido.quantidade()) {
            throw new AcervoInsuficiente(elegiveis.size());
        }
        Collections.shuffle(elegiveis);
        List<String> nomes = escolhidos.stream().map(VinculosSimulado.TemaDisponivel::nome).toList();
        var simulado = Atividade.simuladoPessoal(matricula.edicao(), matricula.participacao(), matricula.aluno(),
            titulo(nomes), descricao(pedido.dificuldade(), nomes),
            List.copyOf(elegiveis.subList(0, pedido.quantidade())), OffsetDateTime.now(relogio));
        return atividades.saveAndFlush(simulado).id();
    }

    private static Set<Long> validar(Pedido pedido) {
        if (pedido.temas() == null || pedido.temas().isEmpty()) {
            throw new IllegalArgumentException("Escolha pelo menos um tema.");
        }
        if (pedido.temas().stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Escolha apenas temas ativos do acervo.");
        }
        if (pedido.dificuldade() == null) {
            throw new IllegalArgumentException("Escolha a dificuldade.");
        }
        Integer quantidade = pedido.quantidade();
        if (quantidade == null || quantidade < MINIMO_QUESTOES || quantidade > MAXIMO_QUESTOES) {
            throw new IllegalArgumentException("Escolha de " + MINIMO_QUESTOES + " a " + MAXIMO_QUESTOES + " questões.");
        }
        return new LinkedHashSet<>(pedido.temas());
    }

    /** Título com os temas escolhidos, limitado aos 150 caracteres da coluna. */
    static String titulo(List<String> temas) {
        String texto = "Simulado de " + enumerar(temas);
        if (texto.codePointCount(0, texto.length()) <= LIMITE_TITULO) return texto;
        return texto.substring(0, texto.offsetByCodePoints(0, LIMITE_TITULO - 1)) + "…";
    }

    static String descricao(Dificuldade dificuldade, List<String> temas) {
        return "Dificuldade: " + dificuldade.getRotulo() + ". Temas: " + enumerar(temas) + ".";
    }

    private static String enumerar(List<String> nomes) {
        if (nomes.size() == 1) return nomes.getFirst();
        return String.join(", ", nomes.subList(0, nomes.size() - 1)) + " e " + nomes.getLast();
    }
}
