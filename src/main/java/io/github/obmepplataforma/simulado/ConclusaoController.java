package io.github.obmepplataforma.simulado;

import java.security.Principal;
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

/** Confirmação da finalização e resultado do simulado (RF11, RNF04 e RNF13). */
@Controller
@RequestMapping("/simulados/{id}")
class ConclusaoController {
    private final ResolucaoSimulado resolucao;
    private final ConsultaResolucao consulta;
    private final ResultadoSimulado resultados;
    private final ConsultaSimulados simulados;

    ConclusaoController(ResolucaoSimulado resolucao, ConsultaResolucao consulta, ResultadoSimulado resultados,
                        ConsultaSimulados simulados) {
        this.resolucao = resolucao;
        this.consulta = consulta;
        this.resultados = resultados;
        this.simulados = simulados;
    }

    /** Tela de confirmação: informa as pendentes ou avisa que as respostas ficarão travadas. */
    @GetMapping("/finalizar")
    String confirmar(Principal aluno, @PathVariable long id, Model model) {
        var visao = consulta.consultar(aluno.getName(), id, null);
        if (visao.isEmpty()) return "redirect:/simulados/" + id;
        if (visao.get().concluida()) return "redirect:/simulados/" + id + "/resultado";
        if (visao.get().pausada() && visao.get().editavel()) return "redirect:/simulados/" + id;
        if (!visao.get().editavel()) return "redirect:/simulados/" + id + "/resolver";
        model.addAttribute("resolucao", visao.get());
        return "simulado/finalizar";
    }

    @PostMapping("/finalizar")
    String finalizar(Principal aluno, @PathVariable long id, @RequestParam(required = false) Long tentativa,
                      Model model, RedirectAttributes aviso) {
        try {
            resolucao.concluir(aluno.getName(), id, tentativa);
        } catch (ResolucaoSimulado.TentativaIncompleta pendente) {
            model.addAttribute("erro", pendente.getMessage());
            return confirmar(aluno, id, model);
        } catch (IllegalStateException erro) {
            aviso.addFlashAttribute("erro", erro.getMessage());
            return "redirect:/simulados/" + id;
        }
        aviso.addFlashAttribute("aviso", "Simulado finalizado.");
        return "redirect:/simulados/" + id + "/resultado";
    }

    /** Resultado da última tentativa concluída, logo após a finalização (RNF04). */
    @GetMapping("/resultado")
    String resultado(Principal aluno, @PathVariable long id, Model model) {
        var resultado = resultados.ultimo(aluno.getName(), id);
        if (resultado.isEmpty()) return "redirect:/simulados/" + id;
        model.addAttribute("resultado", resultado.get());
        model.addAttribute("simulado", simulados.abrir(aluno.getName(), id).orElseThrow());
        return "simulado/resultado";
    }

    @GetMapping("/resultado/{tentativa}")
    String resultadoDoHistorico(Principal aluno, @PathVariable long id, @PathVariable short tentativa, Model model) {
        model.addAttribute("resultado", resultados.daTentativa(aluno.getName(), id, tentativa)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        model.addAttribute("doHistorico", true);
        return "simulado/resultado";
    }
}
