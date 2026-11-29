package io.github.obmepplataforma.usuario;

import java.security.Principal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** A gestão de monitores é restrita ao professor (RF03). */
@Controller
@RequestMapping("/gestao/monitores")
class MonitoresController {
    private final Cadastros cadastros;
    private final Redefinicoes senhas;

    MonitoresController(Cadastros cadastros, Redefinicoes senhas) {
        this.cadastros = cadastros;
        this.senhas = senhas;
    }

    @GetMapping
    String lista(Model model) {
        model.addAttribute("contas", cadastros.contas(Cadastros.MONITOR));
        model.addAttribute("edicoes", cadastros.edicoesParaVinculo());
        return "usuario/monitores";
    }

    @PostMapping
    String cadastrar(@RequestParam String nome, @RequestParam String login, @RequestParam(required = false) String telefone,
                     @RequestParam(required = false) Long edicaoId, Principal autor, Model model) {
        try {
            model.addAttribute("credencial", cadastros.cadastrar(Cadastros.MONITOR, autor.getName(), nome, login, telefone, edicaoId));
            model.addAttribute("voltar", "/gestao/monitores");
            return "usuario/senha-temporaria";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            return lista(model);
        }
    }

    @GetMapping("/{id}")
    String conta(@PathVariable Long id, Principal autor, Model model) {
        model.addAttribute("conta", cadastros.conta(Cadastros.MONITOR, id));
        model.addAttribute("podeRedefinir", senhas.permitida(autor.getName(), Cadastros.MONITOR, id));
        model.addAttribute("edicoes", cadastros.edicoesParaVinculo());
        model.addAttribute("monitor", true);
        return "usuario/editar-conta";
    }

    @PostMapping("/{id}")
    String editar(@PathVariable Long id, @RequestParam String nome, @RequestParam(required = false) String telefone,
                 Principal autor, Model model, RedirectAttributes aviso) {
        try {
            cadastros.editar(Cadastros.MONITOR, id, nome, telefone);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            return conta(id, autor, model);
        }
        aviso.addFlashAttribute("aviso", "Dados salvos.");
        return "redirect:/gestao/monitores/" + id;
    }

    @PostMapping("/{id}/vincular")
    String vincular(@PathVariable Long id, @RequestParam(required = false) Long edicaoId, RedirectAttributes aviso) {
        try {
            boolean novo = cadastros.vincularMonitor(id, edicaoId);
            aviso.addFlashAttribute("aviso", novo ? "Monitor vinculado." : "O monitor já tinha vínculo com essa edição.");
        } catch (IllegalArgumentException ex) {
            aviso.addFlashAttribute("erro", ex.getMessage());
        }
        return "redirect:/gestao/monitores/" + id;
    }

    @PostMapping("/{id}/redefinir-senha")
    String redefinirSenha(@PathVariable Long id, Principal autor, Model model) {
        model.addAttribute("credencial", senhas.redefinir(autor.getName(), Cadastros.MONITOR, id));
        model.addAttribute("redefinida", true);
        model.addAttribute("voltar", "/gestao/monitores/" + id);
        return "usuario/senha-temporaria";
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
