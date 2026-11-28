package io.github.obmepplataforma.usuario;

import java.security.Principal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Monitor e professor cadastram, editam, inativam e matriculam alunos (RF02). */
@Controller
@RequestMapping("/gestao/alunos")
class AlunosController {
    private final Cadastros cadastros;

    AlunosController(Cadastros cadastros) {
        this.cadastros = cadastros;
    }

    @GetMapping
    String lista(Model model) {
        model.addAttribute("contas", cadastros.contas(Cadastros.ALUNO));
        model.addAttribute("edicoes", cadastros.edicoes());
        return "usuario/alunos";
    }

    @PostMapping
    String cadastrar(@RequestParam String nome, @RequestParam String login, @RequestParam(required = false) String telefone,
                     @RequestParam(required = false) Long edicaoId, Principal autor, Model model) {
        try {
            model.addAttribute("criada", cadastros.cadastrar(Cadastros.ALUNO, autor.getName(), nome, login, telefone, edicaoId));
            model.addAttribute("voltar", "/gestao/alunos");
            return "usuario/senha-temporaria";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            return lista(model);
        }
    }

    @GetMapping("/{id}")
    String conta(@PathVariable Long id, Model model) {
        model.addAttribute("conta", cadastros.conta(Cadastros.ALUNO, id));
        model.addAttribute("edicoes", cadastros.edicoes());
        return "usuario/aluno";
    }

    @PostMapping("/{id}")
    String editar(@PathVariable Long id, @RequestParam String nome, @RequestParam(required = false) String telefone,
                  Model model, RedirectAttributes aviso) {
        try {
            cadastros.editar(Cadastros.ALUNO, id, nome, telefone);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            return conta(id, model);
        }
        aviso.addFlashAttribute("aviso", "Dados salvos.");
        return "redirect:/gestao/alunos/" + id;
    }

    @PostMapping("/{id}/matricular")
    String matricular(@PathVariable Long id, @RequestParam(required = false) Long edicaoId, RedirectAttributes aviso) {
        try {
            boolean nova = cadastros.matricular(id, edicaoId);
            aviso.addFlashAttribute("aviso", nova ? "Aluno matriculado." : "O aluno já estava matriculado nessa edição.");
        } catch (IllegalArgumentException ex) {
            aviso.addFlashAttribute("erro", ex.getMessage());
        }
        return "redirect:/gestao/alunos/" + id;
    }

    @PostMapping("/{id}/inativar")
    String inativar(@PathVariable Long id, RedirectAttributes aviso) {
        cadastros.inativar(Cadastros.ALUNO, id);
        aviso.addFlashAttribute("aviso", "Aluno inativado. Ele não consegue mais entrar até ser reativado.");
        return "redirect:/gestao/alunos";
    }

    @PostMapping("/{id}/reativar")
    String reativar(@PathVariable Long id, RedirectAttributes aviso) {
        cadastros.reativar(Cadastros.ALUNO, id);
        aviso.addFlashAttribute("aviso", "Aluno reativado.");
        return "redirect:/gestao/alunos";
    }

    @ExceptionHandler(IllegalArgumentException.class)
    String contaInvalida(IllegalArgumentException ex, RedirectAttributes aviso) {
        aviso.addFlashAttribute("erro", ex.getMessage());
        return "redirect:/gestao/alunos";
    }
}
