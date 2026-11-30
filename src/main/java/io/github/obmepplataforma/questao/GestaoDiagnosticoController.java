package io.github.obmepplataforma.questao;

import java.security.Principal;
import java.util.NoSuchElementException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/gestao/diagnostico")
class GestaoDiagnosticoController {
    private static final String VOLTAR = "redirect:/gestao/diagnostico";
    private final CatalogoTemas catalogo;

    GestaoDiagnosticoController(CatalogoTemas catalogo) {
        this.catalogo = catalogo;
    }

    @GetMapping
    String configuracao(Model model) {
        var temas = catalogo.configuracaoDiagnostico();
        model.addAttribute("temas", temas);
        model.addAttribute("configurados", temas.stream().filter(CatalogoTemas.Edicao::amostraDisponivel).count());
        return "diagnostico/configuracao";
    }

    @PostMapping("/temas/{tema}/amostra")
    String salvar(@PathVariable long tema, @RequestParam(required = false) Long questaoAmostraId,
                  Principal usuario, RedirectAttributes redirecionamento) {
        try {
            String nome = catalogo.definirAmostra(tema, questaoAmostraId, usuario.getName());
            String mensagem = questaoAmostraId == null ? "Amostra desvinculada de %s." : "Amostra vinculada a %s.";
            redirecionamento.addFlashAttribute("sucesso", mensagem.formatted(nome));
        } catch (NoSuchElementException erro) {
            redirecionamento.addFlashAttribute("erro", "O tema selecionado não está mais disponível.");
        } catch (IllegalArgumentException erro) {
            redirecionamento.addFlashAttribute("erro", erro.getMessage());
        }
        return VOLTAR;
    }
}
