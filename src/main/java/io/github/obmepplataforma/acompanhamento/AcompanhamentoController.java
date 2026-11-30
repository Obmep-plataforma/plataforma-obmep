package io.github.obmepplataforma.acompanhamento;

import java.security.Principal;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Painel da turma para monitor e professor (RF22). As rotas de /gestao já recusam o aluno (RNF12). */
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
}
