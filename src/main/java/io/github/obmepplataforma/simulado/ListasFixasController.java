package io.github.obmepplataforma.simulado;

import jakarta.servlet.http.HttpServletResponse;
import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/gestao/listas")
class ListasFixasController {
    private final ListasFixas listas;

    ListasFixasController(ListasFixas listas) {
        this.listas = listas;
    }

    @GetMapping
    String painel(Principal usuario, Model model) {
        var painel = listas.painel(usuario.getName());
        model.addAttribute("listas", painel.listas());
        model.addAttribute("podePublicar", painel.edicoes().stream().anyMatch(VinculosLista.Edicao::publicavel));
        return "lista/listas";
    }

    @GetMapping("/nova")
    String nova(Principal usuario, Model model) {
        return formulario(usuario.getName(), new ListasFixas.Pedido(null, "", "", List.of()), model);
    }

    @PostMapping
    String publicar(@RequestParam(required = false) Long edicao, @RequestParam(required = false) String titulo,
                    @RequestParam(required = false) String descricao,
                    @RequestParam(required = false) List<Long> questoes, Principal usuario,
                    HttpServletResponse resposta, Model model, RedirectAttributes redirecionamento) {
        var pedido = new ListasFixas.Pedido(edicao, titulo, descricao, questoes == null ? List.of() : questoes);
        try {
            long id = listas.publicar(usuario.getName(), pedido);
            redirecionamento.addFlashAttribute("sucesso", "Lista publicada.");
            return "redirect:/gestao/listas/" + id;
        } catch (IllegalArgumentException erro) {
            resposta.setStatus(HttpStatus.BAD_REQUEST.value());
            model.addAttribute("erro", erro.getMessage());
            return formulario(usuario.getName(), pedido, model);
        }
    }

    @GetMapping("/{id}")
    String detalhe(@PathVariable long id, Principal usuario, Model model) {
        var detalhe = listas.detalhe(usuario.getName(), id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        model.addAttribute("detalhe", detalhe);
        return "lista/lista";
    }

    private String formulario(String login, ListasFixas.Pedido pedido, Model model) {
        var dados = listas.formulario(login);
        Long edicaoEscolhida = pedido.edicao();
        if (edicaoEscolhida == null && dados.edicoes().size() == 1) {
            edicaoEscolhida = dados.edicoes().getFirst().id();
        }
        model.addAttribute("dados", dados);
        model.addAttribute("pedido", pedido);
        model.addAttribute("edicaoEscolhida", edicaoEscolhida);
        model.addAttribute("limiteTitulo", ListasFixas.LIMITE_TITULO);
        return "lista/formulario";
    }
}
