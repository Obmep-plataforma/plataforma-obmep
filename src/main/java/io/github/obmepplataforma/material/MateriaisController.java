package io.github.obmepplataforma.material;

import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class MateriaisController {
    private final CatalogoMateriais catalogo;

    MateriaisController(CatalogoMateriais catalogo) {
        this.catalogo = catalogo;
    }

    @GetMapping("/gestao/materiais")
    String gerenciar(Model model) {
        model.addAttribute("gestao", true);
        model.addAttribute("materiais", catalogo.listar(true, null));
        return "material/materiais";
    }

    @GetMapping("/estudo/materiais")
    String consultar(@RequestParam(required = false) Long tema, Model model) {
        model.addAttribute("gestao", false);
        model.addAttribute("materiais", catalogo.listar(false, tema));
        model.addAttribute("temasFiltro", catalogo.temasParaFiltro());
        model.addAttribute("temaSelecionado", tema);
        return "material/materiais";
    }

    @GetMapping("/gestao/materiais/novo")
    String novo(Model model) {
        model.addAttribute("dados", new CatalogoMateriais.Publicacao(null, null, null, null));
        return formulario(model);
    }

    @PostMapping("/gestao/materiais")
    String publicar(@ModelAttribute("dados") CatalogoMateriais.Publicacao dados, BindingResult validacao,
                    Principal usuario, Model model, RedirectAttributes aviso) {
        if (validacao.hasErrors()) {
            model.addAttribute("erro", "Confira os dados do material.");
            return formulario(model);
        }
        try {
            catalogo.publicarLink(dados, usuario.getName());
        } catch (IllegalArgumentException erro) {
            model.addAttribute("erro", erro.getMessage());
            return formulario(model);
        }
        aviso.addFlashAttribute("aviso", "Material publicado.");
        return "redirect:/gestao/materiais";
    }

    @PostMapping("/gestao/materiais/{id}/situacao")
    String situacao(@PathVariable long id, @RequestParam boolean ativo,
                    Principal usuario, RedirectAttributes aviso) {
        if (!catalogo.definirAtivo(id, ativo, usuario.getName())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        aviso.addFlashAttribute("aviso", ativo ? "Material reativado." : "Material inativado.");
        return "redirect:/gestao/materiais";
    }

    private String formulario(Model model) {
        model.addAttribute("temasDisponiveis", catalogo.temasParaPublicacao());
        return "material/formulario";
    }
}
