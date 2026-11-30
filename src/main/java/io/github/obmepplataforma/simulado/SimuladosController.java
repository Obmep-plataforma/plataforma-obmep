package io.github.obmepplataforma.simulado;

import io.github.obmepplataforma.questao.Dificuldade;
import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/simulados")
class SimuladosController {
    private static final int QUANTIDADE_SUGERIDA = 10;
    private final GeracaoSimulado geracao;
    private final ConsultaSimulados consulta;
    private final ResultadoSimulado resultados;

    SimuladosController(GeracaoSimulado geracao, ConsultaSimulados consulta, ResultadoSimulado resultados) {
        this.geracao = geracao;
        this.consulta = consulta;
        this.resultados = resultados;
    }

    @GetMapping
    String listar(Principal aluno, Model model) {
        return painel(aluno, model, List.of(), null, QUANTIDADE_SUGERIDA);
    }

    @GetMapping("/historico")
    String historico(Principal aluno, Model model) {
        model.addAttribute("tentativas", resultados.historico(aluno.getName()));
        return "simulado/historico";
    }

    @PostMapping
    String gerar(Principal aluno, @RequestParam(required = false) List<Long> temas,
                 @RequestParam(required = false) Dificuldade dificuldade,
                 @RequestParam(required = false) Integer quantidade,
                 Model model, RedirectAttributes aviso) {
        try {
            long id = geracao.gerar(aluno.getName(), new GeracaoSimulado.Pedido(temas, dificuldade, quantidade));
            aviso.addFlashAttribute("aviso", "Simulado gerado.");
            return "redirect:/simulados/" + id;
        } catch (IllegalArgumentException erro) {
            model.addAttribute("erro", erro.getMessage());
            return painel(aluno, model, temas == null ? List.of() : temas, dificuldade, quantidade);
        }
    }

    @GetMapping("/{id}")
    String abrir(Principal aluno, @PathVariable long id, Model model) {
        model.addAttribute("simulado", consulta.abrir(aluno.getName(), id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        return "simulado/simulado";
    }

    private String painel(Principal aluno, Model model, List<Long> temas, Dificuldade dificuldade, Integer quantidade) {
        model.addAttribute("painel", consulta.painel(aluno.getName()));
        model.addAttribute("dificuldades", Dificuldade.values());
        model.addAttribute("temasEscolhidos", temas);
        model.addAttribute("dificuldadeEscolhida", dificuldade);
        model.addAttribute("quantidade", quantidade);
        model.addAttribute("minimo", GeracaoSimulado.MINIMO_QUESTOES);
        model.addAttribute("maximo", GeracaoSimulado.MAXIMO_QUESTOES);
        return "simulado/simulados";
    }
}
