package io.github.obmepplataforma.acompanhamento;

import java.nio.charset.StandardCharsets;

/** Serializa os mesmos indicadores que a equipe vê no painel da turma. */
final class RelatorioAcompanhamentoCsv {
    private static final String CABECALHO = "Edição;Início da semana;Fim da semana;Aluno;Conta;"
        + "Itens planejados;Itens concluídos;Plano da semana;Atividades realizadas";

    private RelatorioAcompanhamentoCsv() {}

    static byte[] gerar(short ano, ProgressoTurma.Turma turma) {
        // A marca de UTF-8 permite abrir os nomes acentuados diretamente no Excel.
        var csv = new StringBuilder("\uFEFF").append(CABECALHO).append("\r\n");
        for (var aluno : turma.alunos()) {
            csv.append(ano).append(';')
                .append(turma.inicioSemana()).append(';')
                .append(turma.fimSemana()).append(';')
                .append(celulaTexto(aluno.nome())).append(';')
                .append(aluno.contaAtiva() ? "Ativa" : "Inativa").append(';')
                .append(aluno.itensPlano()).append(';')
                .append(aluno.itensConcluidos()).append(';')
                .append(aluno.semPlanejamento() ? "Sem planejamento" : aluno.percentualPlano() + "%").append(';')
                .append(aluno.atividadesRealizadas()).append("\r\n");
        }
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String celulaTexto(String valor) {
        // Aspas mantêm separadores e quebras no mesmo campo. O apóstrofo impede que nomes virem fórmulas.
        int primeiro = valor.codePoints()
            .dropWhile(c -> Character.isWhitespace(c) || Character.isSpaceChar(c) || Character.getType(c) == Character.FORMAT)
            .findFirst().orElse(-1);
        String prefixo = "=+-@＝＋－＠".indexOf(primeiro) >= 0 ? "'" : "";
        return "\"" + prefixo + valor.replace("\"", "\"\"") + "\"";
    }
}
