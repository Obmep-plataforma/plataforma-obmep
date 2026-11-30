package io.github.obmepplataforma.acompanhamento;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class RelatorioAcompanhamentoCsvTests {
    private static final String CABECALHO = "\uFEFFEdição;Início da semana;Fim da semana;Aluno;Conta;"
        + "Itens planejados;Itens concluídos;Plano da semana;Atividades realizadas\r\n";
    private static final ProgressoTurma.Acertos SEM_RESPOSTAS = new ProgressoTurma.Acertos(0, 0);

    @Test
    void exportaOsIndicadoresEIdentificaAEdicaoEAsemana() {
        String csv = gerar(List.of(
            new ProgressoTurma.Aluno(1, "Álvaro", "alvaro", true, 3, 2, 2, new ProgressoTurma.Acertos(5, 6)),
            new ProgressoTurma.Aluno(2, "Beatriz", "beatriz", false, 0, 0, 1, SEM_RESPOSTAS),
            new ProgressoTurma.Aluno(3, "Clara", "clara", true, 1, 0, 0, SEM_RESPOSTAS)
        ));

        assertEquals(CABECALHO
            + "2026;2026-11-23;2026-11-29;\"Álvaro\";Ativa;3;2;67%;2\r\n"
            + "2026;2026-11-23;2026-11-29;\"Beatriz\";Inativa;0;0;Sem planejamento;1\r\n"
            + "2026;2026-11-23;2026-11-29;\"Clara\";Ativa;1;0;0%;0\r\n", csv);
    }

    @Test
    void turmaVaziaGeraSomenteOCabecalho() {
        assertEquals(CABECALHO, gerar(List.of()));
    }

    @Test
    void preservaSeparadoresAspasEQuebrasDeLinhaNoNome() {
        String csv = gerar(List.of(new ProgressoTurma.Aluno(1, "Ana; \"Nina\"\nSouza", "ana", true, 0, 0, 0, SEM_RESPOSTAS)));
        assertTrue(csv.contains(";\"Ana; \"\"Nina\"\"\nSouza\";Ativa;"));
    }

    @Test
    void trataNomesComPrefixoInterpretadoComoFormulaComoTexto() {
        for (String nome : List.of("=1+1", " +123", "-1", "@nome", "\t＝1", "\u00a0=2")) {
            String csv = gerar(List.of(new ProgressoTurma.Aluno(1, nome, "login", true, 0, 0, 0, SEM_RESPOSTAS)));
            assertTrue(csv.contains(";\"'" + nome + "\";Ativa;"));
        }
    }

    private static String gerar(List<ProgressoTurma.Aluno> alunos) {
        var segunda = LocalDate.of(2026, 11, 23);
        var turma = new ProgressoTurma.Turma(1, segunda, segunda.plusDays(6), alunos);
        return new String(RelatorioAcompanhamentoCsv.gerar((short) 2026, turma), StandardCharsets.UTF_8);
    }
}
