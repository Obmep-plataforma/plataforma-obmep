package io.github.obmepplataforma.usuario;

import io.github.obmepplataforma.diagnostico.AvaliacaoDiagnostica;
import io.github.obmepplataforma.estudo.PainelAluno;
import jakarta.servlet.http.*;
import java.security.Principal;
import java.util.Locale;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
class AcessoController {
    private final Contas contas;
    private final PainelAluno painelAluno;
    private final AvaliacaoDiagnostica diagnostico;

    AcessoController(Contas contas, PainelAluno painelAluno, AvaliacaoDiagnostica diagnostico) {
        this.contas = contas;
        this.painelAluno = painelAluno;
        this.diagnostico = diagnostico;
    }

    @GetMapping("/login")
    String login() { return "usuario/login"; }

    @GetMapping("/")
    String inicio(Principal pessoa, HttpServletRequest request, Model model) {
        if (request.isUserInRole("ALUNO")) {
            if (diagnostico.precisaResponder(pessoa.getName())) return "redirect:/estudo/diagnostico";
            return painel(pessoa, model);
        }
        return conta(pessoa, model);
    }

    @GetMapping("/minha-conta")
    String conta(Principal pessoa, Model model) {
        model.addAttribute("login", pessoa.getName());
        return "usuario/inicio";
    }

    @GetMapping("/estudo/painel")
    String painel(Principal pessoa, Model model) {
        model.addAttribute("login", pessoa.getName());
        model.addAttribute("painel", painelAluno.consultar(pessoa.getName()));
        model.addAttribute("idioma", Locale.forLanguageTag("pt-BR"));
        return "estudo/painel-aluno";
    }

    @GetMapping("/trocar-senha")
    String troca() { return "usuario/trocar-senha"; }

    @PostMapping("/trocar-senha")
    String trocarSenha(@RequestParam String atual, @RequestParam String nova, @RequestParam String confirmacao,
                       Authentication auth, HttpServletRequest request, HttpServletResponse response, Model model) {
        try {
            contas.trocarSenha(auth.getName(), atual, nova, confirmacao);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            return troca();
        }
        new SecurityContextLogoutHandler().logout(request, response, auth);
        return "redirect:/login?senha-alterada";
    }
}
