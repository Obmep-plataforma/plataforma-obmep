package io.github.obmepplataforma.questao;

import java.security.Principal;
import java.util.NoSuchElementException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
@RequestMapping("/temas")
class TemasController {
    private final CatalogoTemas catalogo;

    TemasController(CatalogoTemas catalogo) {
        this.catalogo = catalogo;
    }

    @GetMapping
    String listar(Model model) {
        model.addAttribute("temas", catalogo.listar());
        return "questao/temas";
    }

    @GetMapping("/novo")
    String novo() {
        return "questao/formulario-tema";
    }

    @GetMapping("/{id}/editar")
    String editar(@PathVariable long id, Model model) {
        Tema tema = catalogo.obter(id);
        return formulario(model, id, tema.getNome(), tema.getDescricao());
    }

    @PostMapping
    String criar(@RequestParam String nome, @RequestParam(defaultValue = "") String descricao,
                 Principal usuario, Model model) {
        try {
            catalogo.criar(nome, descricao, usuario.getName());
            return "redirect:/temas";
        } catch (IllegalArgumentException erro) {
            model.addAttribute("erro", erro.getMessage());
            return formulario(model, null, nome, descricao);
        }
    }

    @PostMapping("/{id}")
    String salvar(@PathVariable long id, @RequestParam String nome,
                  @RequestParam(defaultValue = "") String descricao, Principal usuario, Model model) {
        try {
            catalogo.editar(id, nome, descricao, usuario.getName());
            return "redirect:/temas";
        } catch (IllegalArgumentException erro) {
            model.addAttribute("erro", erro.getMessage());
            return formulario(model, id, nome, descricao);
        }
    }

    @PostMapping("/{id}/situacao")
    String situacao(@PathVariable long id, @RequestParam boolean ativo, Principal usuario) {
        catalogo.definirAtivo(id, ativo, usuario.getName());
        return "redirect:/temas";
    }

    @ExceptionHandler(NoSuchElementException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ResponseBody
    String ausente() {
        return "Tema não encontrado.";
    }

    private String formulario(Model model, Long id, String nome, String descricao) {
        model.addAttribute("id", id);
        model.addAttribute("nome", nome);
        model.addAttribute("descricao", descricao);
        return "questao/formulario-tema";
    }
}
