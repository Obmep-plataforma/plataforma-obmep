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
    String novo(Model model) {
        return formulario(model, null, "", "", null, java.util.List.of());
    }

    @GetMapping("/{id}/editar")
    String editar(@PathVariable long id, Model model) {
        var edicao = catalogo.edicao(id);
        Tema tema = edicao.tema();
        return formulario(model, id, tema.getNome(), tema.getDescricao(), tema.getQuestaoAmostraId(), edicao.amostras());
    }

    @PostMapping
    String criar(@RequestParam String nome, @RequestParam(defaultValue = "") String descricao,
                 Principal usuario, Model model) {
        try {
            catalogo.criar(nome, descricao, usuario.getName());
            return "redirect:/temas";
        } catch (IllegalArgumentException erro) {
            model.addAttribute("erro", erro.getMessage());
            return formulario(model, null, nome, descricao, null, java.util.List.of());
        }
    }

    @PostMapping("/{id}")
    String salvar(@PathVariable long id, @RequestParam String nome,
                  @RequestParam(defaultValue = "") String descricao,
                  @RequestParam(required = false) Long questaoAmostraId, Principal usuario, Model model) {
        try {
            catalogo.editar(id, nome, descricao, questaoAmostraId, usuario.getName());
            return "redirect:/temas";
        } catch (IllegalArgumentException erro) {
            model.addAttribute("erro", erro.getMessage());
            return formulario(model, id, nome, descricao, questaoAmostraId, catalogo.edicao(id).amostras());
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

    private String formulario(Model model, Long id, String nome, String descricao, Long questaoAmostraId,
                              java.util.List<CatalogoTemas.Amostra> amostras) {
        model.addAttribute("id", id);
        model.addAttribute("nome", nome);
        model.addAttribute("descricao", descricao);
        model.addAttribute("questaoAmostraId", questaoAmostraId);
        model.addAttribute("amostras", amostras);
        return "questao/formulario-tema";
    }
}
