package io.github.obmepplataforma.estudo;

import java.security.Principal;
import java.time.LocalDate;
import java.util.Locale;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/estudo/plano-semanal")
class PlanoSemanalController {
    private final Planejamento planejamento;

    PlanoSemanalController(Planejamento planejamento) { this.planejamento = planejamento; }

    @GetMapping
    String mostrar(Principal pessoa,
                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana,
                   Model model) {
        model.addAttribute("plano", planejamento.consultar(pessoa.getName(), semana));
        model.addAttribute("idioma", Locale.forLanguageTag("pt-BR"));
        return "estudo/plano-semanal";
    }

    @PostMapping("/itens")
    String adicionar(Principal pessoa,
                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana,
                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dia,
                     @RequestParam String descricao, @RequestParam(required = false) Long temaId,
                     Model model, RedirectAttributes aviso) {
        try {
            planejamento.adicionar(pessoa.getName(), semana, dia, descricao, temaId);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            model.addAttribute("descricao", descricao);
            model.addAttribute("diaSelecionado", dia);
            model.addAttribute("temaSelecionado", temaId);
            return mostrar(pessoa, semana, model);
        }
        aviso.addFlashAttribute("aviso", "Item adicionado ao seu plano.");
        return retornar(semana, aviso);
    }

    @PostMapping("/itens/{id}/conclusao")
    String concluir(Principal pessoa, @PathVariable Long id,
                    @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana,
                    @RequestParam boolean concluido, Model model, RedirectAttributes aviso) {
        try {
            planejamento.definirConclusao(pessoa.getName(), semana, id, concluido);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            return mostrar(pessoa, semana, model);
        }
        aviso.addFlashAttribute("aviso", concluido ? "Item marcado como concluído." : "Item marcado como pendente.");
        return retornar(semana, aviso);
    }

    private String retornar(LocalDate semana, RedirectAttributes atributos) {
        atributos.addAttribute("semana", semana.toString());
        return "redirect:/estudo/plano-semanal";
    }
}
