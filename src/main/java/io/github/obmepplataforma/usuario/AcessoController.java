package io.github.obmepplataforma.usuario;

import io.github.obmepplataforma.diagnostico.AvaliacaoDiagnostica;
import jakarta.servlet.http.*;
import java.security.Principal;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
class AcessoController {
    private final Contas contas;
    private final AvaliacaoDiagnostica diagnostico;
    private final Conquistas conquistas;

    AcessoController(Contas contas, AvaliacaoDiagnostica diagnostico, Conquistas conquistas) {
        this.contas = contas;
        this.diagnostico = diagnostico;
        this.conquistas = conquistas;
    }

    @GetMapping("/login")
    String login() { return "usuario/login"; }

    @GetMapping("/")
    String inicio(Principal pessoa, HttpServletRequest request, Model model) {
        if (request.isUserInRole("ALUNO")) {
            if (diagnostico.precisaResponder(pessoa.getName())) return "redirect:/estudo/diagnostico";
            return "redirect:/estudo/plano-semanal";
        }
        return conta(pessoa, request, model);
    }

    @GetMapping("/minha-conta")
    String conta(Principal pessoa, HttpServletRequest request, Model model) {
        model.addAttribute("login", pessoa.getName());
        if (request.isUserInRole("ALUNO")) {
            model.addAttribute("conquistas", conquistas.consultar(contas.idPorLogin(pessoa.getName())));
        }
        return "usuario/inicio";
    }

    @GetMapping("/estudo/painel")
    String painel() {
        return "redirect:/estudo/plano-semanal";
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
