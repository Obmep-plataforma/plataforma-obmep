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
    private final Redefinicoes senhas;

    AlunosController(Cadastros cadastros, Redefinicoes senhas) {
        this.cadastros = cadastros;
        this.senhas = senhas;
    }

    @GetMapping
    String lista(Model model) {
        model.addAttribute("contas", cadastros.contas(Cadastros.ALUNO));
        model.addAttribute("edicoes", cadastros.edicoesParaVinculo());
        return "usuario/alunos";
    }

    @PostMapping
    String cadastrar(@RequestParam String nome, @RequestParam String login, @RequestParam(required = false) String telefone,
                     @RequestParam(required = false) Long edicaoId, Principal autor, Model model) {
        try {
            model.addAttribute("credencial", cadastros.cadastrar(Cadastros.ALUNO, autor.getName(), nome, login, telefone, edicaoId));
            model.addAttribute("voltar", "/gestao/alunos");
            return "usuario/senha-temporaria";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            return lista(model);
        }
    }

    @GetMapping("/{id}")
    String conta(@PathVariable Long id, Principal autor, Model model) {
        model.addAttribute("conta", cadastros.conta(Cadastros.ALUNO, id));
        model.addAttribute("podeRedefinir", senhas.permitida(autor.getName(), Cadastros.ALUNO, id));
        model.addAttribute("edicoes", cadastros.edicoesParaVinculo());
        model.addAttribute("monitor", false);
        return "usuario/editar-conta";
    }

    @PostMapping("/{id}/redefinir-senha")
    String redefinirSenha(@PathVariable Long id, Principal autor, Model model) {
        model.addAttribute("credencial", senhas.redefinir(autor.getName(), Cadastros.ALUNO, id));
        model.addAttribute("redefinida", true);
        model.addAttribute("voltar", "/gestao/alunos/" + id);
        return "usuario/senha-temporaria";
    }

    @PostMapping("/{id}")
    String editar(@PathVariable Long id, @RequestParam String nome, @RequestParam(required = false) String telefone,
                  Principal autor, Model model, RedirectAttributes aviso) {
        try {
            cadastros.editar(Cadastros.ALUNO, id, nome, telefone);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            return conta(id, autor, model);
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
