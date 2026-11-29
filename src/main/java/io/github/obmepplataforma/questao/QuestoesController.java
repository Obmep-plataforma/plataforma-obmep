package io.github.obmepplataforma.questao;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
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
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Controller
@RequestMapping("/questoes")
class QuestoesController {
    private final AcervoQuestoes acervo;
    private final Temas temas;

    QuestoesController(AcervoQuestoes acervo, Temas temas) {
        this.acervo = acervo;
        this.temas = temas;
    }

    @GetMapping
    String listar(@RequestParam(required = false) Short ano, @RequestParam(required = false) Short nivel,
                  @RequestParam(required = false) Dificuldade dificuldade, @RequestParam(required = false) Long tema,
                  @RequestParam(defaultValue = "0") int pagina, Model model) {
        model.addAttribute("pagina", acervo.listar(ano, nivel, dificuldade, tema, Math.max(0, Math.min(pagina, 100_000))));
        model.addAttribute("filtroAno", ano);
        model.addAttribute("filtroNivel", nivel);
        model.addAttribute("filtroDificuldade", dificuldade);
        model.addAttribute("filtroTema", tema);
        model.addAttribute("temasCatalogo", temas.findAllByOrderByNomeAsc());
        model.addAttribute("dificuldades", Dificuldade.values());
        return "questao/questoes";
    }

    @GetMapping("/nova")
    String nova(Model model) {
        model.addAttribute("dados", new DadosQuestao(null, 1, 3, null, null, null, List.of()));
        return formulario(model);
    }

    @PostMapping
    String cadastrar(@Valid @ModelAttribute("dados") DadosQuestao dados, BindingResult validacao,
                     @RequestParam(required = false) MultipartFile imagem, Principal usuario,
                     HttpServletResponse resposta, Model model) {
        if (validacao.hasErrors()) return formulario(model);
        try {
            return "redirect:/questoes/" + acervo.cadastrar(dados, imagem, usuario.getName());
        } catch (IllegalArgumentException erro) {
            model.addAttribute("erro", erro.getMessage());
        } catch (AcervoQuestoes.FalhaAoGravarImagem erro) {
            resposta.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
            model.addAttribute("erro", "Não foi possível salvar a imagem. Tente novamente.");
        }
        return formulario(model);
    }

    @GetMapping("/{id}")
    String detalhe(@PathVariable long id, Model model) {
        model.addAttribute("detalhe", acervo.detalhe(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        return "questao/detalhe-questao";
    }

    @GetMapping("/{id}/imagem")
    ResponseEntity<Resource> imagem(@PathVariable long id) {
        var imagem = acervo.imagem(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok()
            .contentType(MediaType.parseMediaType(imagem.tipoMime()))
            .cacheControl(CacheControl.noCache().cachePrivate())
            .body(new FileSystemResource(imagem.arquivo()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.CONTENT_TOO_LARGE)
    String imagemGrande(Model model) {
        model.addAttribute("erro", "A imagem excede o limite de 8 MiB.");
        return nova(model);
    }

    private String formulario(Model model) {
        model.addAttribute("temasAtivos", temas.findAllByAtivoTrueOrderByNomeAsc());
        model.addAttribute("dificuldades", Dificuldade.values());
        return "questao/formulario-questao";
    }
}
