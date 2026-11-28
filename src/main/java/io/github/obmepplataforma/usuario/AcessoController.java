package io.github.obmepplataforma.usuario;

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
    AcessoController(Contas contas) { this.contas = contas; }

    @GetMapping("/login")
    String login() { return "usuario/login"; }

    @GetMapping("/")
    String inicio(Principal pessoa, Model model) {
        model.addAttribute("login", pessoa.getName());
        return "usuario/inicio";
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
