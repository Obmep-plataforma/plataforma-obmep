package io.github.obmepplataforma.diagnostico;

import io.github.obmepplataforma.questao.ConsultaImagemQuestao;
import java.security.Principal;
import java.util.NoSuchElementException;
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
@RequestMapping("/estudo/diagnostico")
class DiagnosticoController {
    private static final String ROTA = "/estudo/diagnostico";
    private final AvaliacaoDiagnostica avaliacao;
    private final ConsultaImagemQuestao imagens;

    DiagnosticoController(AvaliacaoDiagnostica avaliacao, ConsultaImagemQuestao imagens) {
        this.avaliacao = avaliacao;
        this.imagens = imagens;
    }

    @GetMapping
    String abrir(@RequestParam(required = false) Long tema, Principal pessoa, Model model) {
        var visao = avaliacao.abrir(pessoa.getName(), tema);
        if (visao.situacao() == AvaliacaoDiagnostica.Situacao.CONCLUIDO) {
            return "redirect:" + ROTA + "/resultado";
        }
        model.addAttribute("diagnostico", visao);
        model.addAttribute("respostas", RespostaDiagnostico.values());
        return "diagnostico/avaliacao";
    }

    @PostMapping("/itens/{item}/resposta")
    String responder(@PathVariable long item, @RequestParam(required = false) RespostaDiagnostico resposta,
                     @RequestParam Long tema, Principal pessoa, RedirectAttributes redirecionamento) {
        try {
            Long proximo = avaliacao.responder(pessoa.getName(), item, resposta);
            redirecionamento.addFlashAttribute("aviso", proximo == null
                ? "Resposta salva. Você já pode concluir o diagnóstico."
                : "Resposta salva.");
            return redirecionar(proximo);
        } catch (IllegalArgumentException erro) {
            redirecionamento.addFlashAttribute("erro", erro.getMessage());
            return redirecionar(tema);
        }
    }

    @PostMapping("/itens/{item}/pular")
    String pular(@PathVariable long item, Principal pessoa, RedirectAttributes redirecionamento) {
        Long proximo = avaliacao.pular(pessoa.getName(), item);
        redirecionamento.addFlashAttribute("aviso", "Tema mantido como pendente.");
        return redirecionar(proximo);
    }

    @PostMapping("/concluir")
    String concluir(Principal pessoa, RedirectAttributes redirecionamento) {
        try {
            avaliacao.concluir(pessoa.getName());
            return "redirect:" + ROTA + "/resultado";
        } catch (IllegalArgumentException erro) {
            redirecionamento.addFlashAttribute("erro", erro.getMessage());
            return "redirect:" + ROTA;
        }
    }

    @GetMapping("/resultado")
    String resultado(Principal pessoa, Model model) {
        model.addAttribute("resultado", avaliacao.resultado(pessoa.getName()));
        return "diagnostico/resultado";
    }

    @PostMapping("/resultado/{diagnostico}/refazer")
    String refazer(@PathVariable long diagnostico, Principal pessoa, RedirectAttributes redirecionamento) {
        try {
            avaliacao.refazer(pessoa.getName(), diagnostico);
            return "redirect:" + ROTA;
        } catch (IllegalArgumentException erro) {
            redirecionamento.addFlashAttribute("erro", erro.getMessage());
            return "redirect:" + ROTA + "/resultado";
        }
    }

    @GetMapping("/questoes/{questao}/imagem")
    ResponseEntity<Resource> imagem(@PathVariable long questao, Principal pessoa) {
        if (!avaliacao.podeVerAmostra(pessoa.getName(), questao)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var imagem = imagens.buscar(questao)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(imagem.tipoMime()))
            .cacheControl(CacheControl.noCache().cachePrivate())
            .body(new FileSystemResource(imagem.arquivo()));
    }

    @ExceptionHandler(NoSuchElementException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    void ausente() {}

    private static String redirecionar(Long tema) {
        return tema == null ? "redirect:" + ROTA : "redirect:" + ROTA + "?tema=" + tema;
    }
}
