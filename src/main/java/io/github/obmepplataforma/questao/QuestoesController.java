package io.github.obmepplataforma.questao;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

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
                  @RequestParam(defaultValue = "false") boolean retiradas,
                  @RequestParam(defaultValue = "0") int pagina, Model model) {
        model.addAttribute("pagina", acervo.listar(ano, nivel, dificuldade, tema, retiradas, Math.max(0, Math.min(pagina, 100_000))));
        model.addAttribute("filtroAno", ano);
        model.addAttribute("filtroNivel", nivel);
        model.addAttribute("filtroDificuldade", dificuldade);
        model.addAttribute("filtroTema", tema);
        model.addAttribute("retiradas", retiradas);
        model.addAttribute("temasCatalogo", temas.findAllByOrderByNomeAsc());
        model.addAttribute("dificuldades", Dificuldade.values());
        return "questao/questoes";
    }

    @GetMapping("/nova")
    String nova(@RequestParam(required = false) Long temaDiagnostico, Model model) {
        var disponiveis = temas.findAllByAtivoTrueOrderByNomeAsc();
        List<Long> preSelecionados = disponiveis.stream().map(Tema::getId)
            .filter(id -> id.equals(temaDiagnostico)).toList();
        model.addAttribute("dados", new DadosQuestao(null, 1, 3, null, null, null, preSelecionados));
        model.addAttribute("temaDiagnostico", temaDiagnostico);
        return formulario(model, disponiveis);
    }

    @PostMapping({"", "/para-diagnostico/{temaDiagnostico}"})
    String cadastrar(@Valid @ModelAttribute("dados") DadosQuestao dados, BindingResult validacao,
                     @RequestParam(required = false) MultipartFile imagem,
                     @PathVariable(required = false) Long temaDiagnostico, Principal usuario,
                     HttpServletResponse resposta, Model model, RedirectAttributes redirecionamento) {
        if (!validacao.hasErrors()) {
            try {
                long id = acervo.cadastrar(dados, imagem, usuario.getName());
                if (temaDiagnostico != null) {
                    redirecionamento.addFlashAttribute("sucesso", "Questão cadastrada. Agora escolha a amostra no tema correspondente.");
                    return "redirect:/gestao/diagnostico";
                }
                return "redirect:/questoes/" + id;
            } catch (IllegalArgumentException erro) {
                model.addAttribute("erro", erro.getMessage());
            } catch (AcervoQuestoes.FalhaAoGravarImagem erro) {
                erroImagem(resposta, model);
            }
        }
        model.addAttribute("temaDiagnostico", temaDiagnostico);
        return formulario(model, temas.findAllByAtivoTrueOrderByNomeAsc());
    }

    @GetMapping("/{id}/editar")
    String editar(@PathVariable long id, Model model) {
        var edicao = acervo.edicao(id).orElseThrow(AcervoQuestoes.QuestaoAusente::new);
        model.addAttribute("dados", edicao.dados());
        return formularioEdicao(model, edicao);
    }

    @PostMapping("/{id}/editar")
    String salvarEdicao(@PathVariable long id, @RequestParam Instant atualizadoEm,
                        @Valid @ModelAttribute("dados") DadosQuestao dados, BindingResult validacao,
                        @RequestParam(required = false) MultipartFile imagem, Principal usuario,
                        HttpServletResponse resposta, Model model, RedirectAttributes redirecionamento) {
        try {
            if (!validacao.hasErrors()) {
                var alteracao = acervo.editar(id, atualizadoEm, dados, imagem, usuario.getName());
                redirecionamento.addFlashAttribute("sucesso", alteracao.novaVersao()
                    ? "Nova versão salva. A versão anterior foi preservada no histórico." : "Questão salva.");
                return "redirect:/questoes/" + alteracao.id();
            }
        } catch (AcervoQuestoes.AlteracaoDesatualizada erro) {
            return conflito(id, resposta, model);
        } catch (IllegalArgumentException erro) {
            model.addAttribute("erro", erro.getMessage());
        } catch (AcervoQuestoes.FalhaAoGravarImagem erro) {
            erroImagem(resposta, model);
        }
        var edicao = acervo.edicao(id).filter(atual -> atual.atualizadoEm().equals(atualizadoEm));
        return edicao.isPresent() ? formularioEdicao(model, edicao.get()) : conflito(id, resposta, model);
    }

    @GetMapping("/{id}/retirar")
    String confirmarRetirada(@PathVariable long id, Model model) {
        var detalhe = acervo.detalhe(id).filter(AcervoQuestoes.Detalhe::ativa)
            .orElseThrow(AcervoQuestoes.QuestaoAusente::new);
        model.addAttribute("detalhe", detalhe);
        return "questao/confirmar-retirada";
    }

    @PostMapping("/{id}/retirar")
    String retirar(@PathVariable long id, @RequestParam Instant atualizadoEm, Principal usuario,
                   HttpServletResponse resposta, Model model, RedirectAttributes redirecionamento) {
        try {
            acervo.retirar(id, atualizadoEm, usuario.getName());
        } catch (AcervoQuestoes.AlteracaoDesatualizada erro) {
            return conflito(id, resposta, model);
        }
        redirecionamento.addFlashAttribute("sucesso", "Questão retirada do acervo disponível.");
        return "redirect:/questoes/" + id;
    }

    @GetMapping("/{id}")
    String detalhe(@PathVariable long id, Model model) {
        model.addAttribute("detalhe", acervo.detalhe(id)
            .orElseThrow(AcervoQuestoes.QuestaoAusente::new));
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
    String imagemGrande(HttpServletRequest requisicao, Model model) {
        model.addAttribute("erro", "A imagem excede o limite de 8 MiB.");
        Object variaveis = requisicao.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (variaveis instanceof Map<?, ?> rota) {
            if (rota.get("id") instanceof String id) return editar(Long.parseLong(id), model);
            if (rota.get("temaDiagnostico") instanceof String tema) return nova(Long.valueOf(tema), model);
        }
        return nova(null, model);
    }

    @ExceptionHandler(AcervoQuestoes.QuestaoAusente.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    void questaoAusente() {}

    private String conflito(long id, HttpServletResponse resposta, Model model) {
        resposta.setStatus(HttpStatus.CONFLICT.value());
        model.addAttribute("erro", "Esta questão mudou desde que você abriu a página. Confira os dados atuais antes de tentar novamente.");
        return detalhe(id, model);
    }

    private static void erroImagem(HttpServletResponse resposta, Model model) {
        resposta.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        model.addAttribute("erro", "Não foi possível salvar a imagem. Tente novamente.");
    }

    private String formularioEdicao(Model model, AcervoQuestoes.Edicao edicao) {
        model.addAttribute("edicao", edicao);
        return formulario(model, edicao.temasDisponiveis());
    }

    private String formulario(Model model, List<Tema> temasDisponiveis) {
        model.addAttribute("temasDisponiveis", temasDisponiveis);
        model.addAttribute("dificuldades", Dificuldade.values());
        return "questao/formulario-questao";
    }
}
