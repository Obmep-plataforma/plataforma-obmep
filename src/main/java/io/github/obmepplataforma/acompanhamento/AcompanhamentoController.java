package io.github.obmepplataforma.acompanhamento;

import java.security.Principal;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Painel da turma e desempenho do aluno para monitor e professor (RF22, RF23 e RNF12). */
@Controller
@RequestMapping("/gestao/acompanhamento")
class AcompanhamentoController {
    private final ProgressoTurma progresso;

    AcompanhamentoController(ProgressoTurma progresso) {
        this.progresso = progresso;
    }

    @GetMapping
    String turma(Principal pessoa, @RequestParam(required = false) Long edicao,
                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana,
                 Model model) {
        model.addAttribute("painel", progresso.abrir(pessoa.getName(), edicao, semana));
        return "acompanhamento/turma";
    }

    @GetMapping("/alunos/{participacao}")
    String desempenho(Principal pessoa, @PathVariable long participacao, @RequestParam long edicao,
                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana,
                      Model model) {
        model.addAttribute("desempenho", progresso.desempenho(pessoa.getName(), edicao, participacao));
        model.addAttribute("semana", semana);
        return "acompanhamento/desempenho";
    }
}
