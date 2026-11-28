package io.github.obmepplataforma.usuario;

import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Só o professor cadastra edições. Alunos e monitores são ligados a uma delas. */
@Controller
@RequestMapping("/gestao/edicoes")
class EdicoesController {
    private final Cadastros cadastros;

    EdicoesController(Cadastros cadastros) {
        this.cadastros = cadastros;
    }

    @GetMapping
    String lista(Model model) {
        model.addAttribute("edicoes", cadastros.edicoes());
        return "usuario/edicoes";
    }

    @PostMapping
    String criar(@RequestParam(required = false) String ano,
                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
                 Model model, RedirectAttributes aviso) {
        try {
            cadastros.criarEdicao(ano, inicio, fim);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            return lista(model);
        }
        aviso.addFlashAttribute("aviso", "Edição " + ano.strip() + " cadastrada.");
        return "redirect:/gestao/edicoes";
    }
}
