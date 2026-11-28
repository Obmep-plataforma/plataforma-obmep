package io.github.obmepplataforma.usuario;

import java.security.Principal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Só o professor cadastra, inativa e reativa monitores (RF03). A rota é protegida em Seguranca. */
@Controller
@RequestMapping("/gestao/monitores")
class MonitoresController {
    private final Cadastros cadastros;

    MonitoresController(Cadastros cadastros) {
        this.cadastros = cadastros;
    }

    @GetMapping
    String lista(Model model) {
        model.addAttribute("contas", cadastros.contas(Cadastros.MONITOR));
        model.addAttribute("edicoes", cadastros.edicoes());
        return "usuario/monitores";
    }

    @PostMapping
    String cadastrar(@RequestParam String nome, @RequestParam String login, @RequestParam(required = false) String telefone,
                     @RequestParam(required = false) Long edicaoId, Principal autor, Model model) {
        try {
            model.addAttribute("criada", cadastros.cadastrar(Cadastros.MONITOR, autor.getName(), nome, login, telefone, edicaoId));
            model.addAttribute("voltar", "/gestao/monitores");
            return "usuario/senha-temporaria";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            return lista(model);
        }
    }

    @PostMapping("/{id}/inativar")
    String inativar(@PathVariable Long id, RedirectAttributes aviso) {
        cadastros.inativar(Cadastros.MONITOR, id);
        aviso.addFlashAttribute("aviso", "Monitor inativado. Ele não consegue mais entrar até ser reativado.");
        return "redirect:/gestao/monitores";
    }

    @PostMapping("/{id}/reativar")
    String reativar(@PathVariable Long id, RedirectAttributes aviso) {
        cadastros.reativar(Cadastros.MONITOR, id);
        aviso.addFlashAttribute("aviso", "Monitor reativado.");
        return "redirect:/gestao/monitores";
    }

    @ExceptionHandler(IllegalArgumentException.class)
    String contaInvalida(IllegalArgumentException ex, RedirectAttributes aviso) {
        aviso.addFlashAttribute("erro", ex.getMessage());
        return "redirect:/gestao/monitores";
    }
}
