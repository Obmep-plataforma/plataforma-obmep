package io.github.obmepplataforma.simulado;

import java.security.Principal;
import java.util.List;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/simulados/{id}")
class ResolucaoController {
    private static final List<String> ALTERNATIVAS = List.of("A", "B", "C", "D", "E");
    private final ResolucaoSimulado resolucao;
    private final ConsultaResolucao consulta;

    ResolucaoController(ResolucaoSimulado resolucao, ConsultaResolucao consulta) {
        this.resolucao = resolucao;
        this.consulta = consulta;
    }

    @PostMapping("/tentativa")
    String comecar(Principal aluno, @PathVariable long id, @RequestParam(required = false) Long tentativa,
                   RedirectAttributes aviso) {
        try {
            resolucao.iniciar(aluno.getName(), id, tentativa);
        } catch (IllegalStateException erro) {
            aviso.addFlashAttribute("erro", erro.getMessage());
            return "redirect:/simulados/" + id;
        }
        return "redirect:/simulados/" + id + "/resolver";
    }

    @GetMapping("/resolver")
    String resolver(Principal aluno, @PathVariable long id, @RequestParam(required = false) Integer questao, Model model) {
        var visao = consulta.consultar(aluno.getName(), id, questao);
        if (visao.isEmpty()) return "redirect:/simulados/" + id;
        if (visao.get().editavel() && visao.get().pausada()) return "redirect:/simulados/" + id;
        model.addAttribute("resolucao", visao.get());
        model.addAttribute("alternativas", ALTERNATIVAS);
        return "simulado/resolver";
    }

    @PostMapping("/pausar")
    String pausar(Principal aluno, @PathVariable long id, @RequestParam long tentativa,
                  @RequestParam int questao, @RequestParam(required = false) String alternativa,
                  Model model, RedirectAttributes aviso) {
        try {
            resolucao.salvarESair(aluno.getName(), id, tentativa, questao, alternativa);
        } catch (IllegalStateException erro) {
            aviso.addFlashAttribute("erro", erro.getMessage());
            return "redirect:/simulados/" + id;
        } catch (IllegalArgumentException erro) {
            model.addAttribute("erro", erro.getMessage());
            return resolver(aluno, id, questao, model);
        }
        aviso.addFlashAttribute("aviso", "Simulado salvo. Continue de onde parou quando quiser.");
        return "redirect:/simulados/" + id;
    }

    @PostMapping("/tempo")
    @ResponseBody
    int tempo(Principal aluno, @PathVariable long id, @RequestParam long tentativa,
              @RequestParam(defaultValue = "false") boolean reabrir) {
        try {
            return resolucao.registrarTempo(aluno.getName(), id, tentativa, reabrir);
        } catch (IllegalStateException erro) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    @PostMapping("/respostas")
    String salvar(Principal aluno, @PathVariable long id, @RequestParam int questao,
                  @RequestParam(required = false) String alternativa, @RequestParam(required = false) Long tentativa,
                  Model model, RedirectAttributes aviso) {
        try {
            resolucao.marcar(aluno.getName(), id, questao, alternativa, tentativa);
        } catch (IllegalStateException erro) {
            // Sem tentativa em andamento, o detalhe explica a situação e oferece o caminho certo.
            aviso.addFlashAttribute("erro", erro.getMessage());
            return "redirect:/simulados/" + id;
        } catch (IllegalArgumentException erro) {
            model.addAttribute("erro", erro.getMessage());
            return resolver(aluno, id, questao, model);
        }
        aviso.addFlashAttribute("aviso", "Resposta da questão " + questao + " salva.");
        aviso.addAttribute("questao", questao + 1);
        return "redirect:/simulados/" + id + "/resolver";
    }

    @GetMapping("/questoes/{ordem}/imagem")
    ResponseEntity<Resource> imagem(Principal aluno, @PathVariable long id, @PathVariable int ordem) {
        var imagem = consulta.imagem(aluno.getName(), id, ordem)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(imagem.tipoMime()))
            .cacheControl(CacheControl.noCache().cachePrivate())
            .body(new FileSystemResource(imagem.arquivo()));
    }
}
