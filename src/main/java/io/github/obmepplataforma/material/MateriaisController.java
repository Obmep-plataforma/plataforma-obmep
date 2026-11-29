package io.github.obmepplataforma.material;

import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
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
        model.addAttribute("materiais", catalogo.listar(true, null, null));
        return "material/materiais";
    }

    @GetMapping("/estudo/materiais")
    String consultar(@RequestParam(required = false) Long tema, Principal usuario, Model model) {
        model.addAttribute("gestao", false);
        model.addAttribute("materiais", catalogo.listar(false, tema, usuario.getName()));
        model.addAttribute("temasFiltro", catalogo.temasParaFiltro());
        model.addAttribute("temaSelecionado", tema);
        return "material/materiais";
    }

    @PostMapping("/estudo/materiais/{id}/estudado")
    String definirEstudado(@PathVariable long id, @RequestParam(defaultValue = "true") boolean estudado,
                          @RequestParam(required = false) Long tema, Principal usuario, RedirectAttributes aviso) {
        if (!catalogo.definirEstudado(id, usuario.getName(), estudado)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (tema != null) {
            aviso.addAttribute("tema", tema);
        }
        aviso.addFlashAttribute("aviso", estudado ? "Material marcado como estudado." : "Marcação desfeita.");
        return "redirect:/estudo/materiais";
    }

    @GetMapping("/gestao/materiais/novo")
    String novo(Model model) {
        model.addAttribute("dados", new CatalogoMateriais.Publicacao(null, null, null, CatalogoMateriais.Formato.LINK, null));
        return formulario(model);
    }

    @PostMapping("/gestao/materiais")
    String publicar(@ModelAttribute("dados") CatalogoMateriais.Publicacao dados, BindingResult validacao,
                    @RequestParam(required = false) MultipartFile pdf, Principal usuario,
                    HttpServletResponse resposta, Model model, RedirectAttributes aviso) {
        if (validacao.hasErrors()) {
            model.addAttribute("erro", "Confira os dados do material.");
            return formulario(model);
        }
        try {
            catalogo.publicar(dados, pdf, usuario.getName());
        } catch (IllegalArgumentException erro) {
            model.addAttribute("erro", erro.getMessage());
            return formulario(model);
        } catch (PdfsMateriais.FalhaAoGravar erro) {
            resposta.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
            model.addAttribute("erro", "Não foi possível salvar o PDF. Tente novamente.");
            return formulario(model);
        }
        aviso.addFlashAttribute("aviso", "Material publicado.");
        return "redirect:/gestao/materiais";
    }

    @GetMapping("/gestao/materiais/{id}/pdf")
    ResponseEntity<Resource> baixarNaGestao(@PathVariable long id) {
        return baixar(id, true);
    }

    @GetMapping("/estudo/materiais/{id}/pdf")
    ResponseEntity<Resource> baixarComoAluno(@PathVariable long id) {
        return baixar(id, false);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.CONTENT_TOO_LARGE)
    String pdfGrande(Model model) {
        model.addAttribute("dados", new CatalogoMateriais.Publicacao(null, null, null, CatalogoMateriais.Formato.ARQUIVO, null));
        model.addAttribute("erro", "O PDF deve ter até 8 MiB.");
        return formulario(model);
    }

    private ResponseEntity<Resource> baixar(long id, boolean gestao) {
        var download = catalogo.download(id, gestao)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "PDF indisponível."));
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_PDF)
            .cacheControl(CacheControl.noStore().cachePrivate())
            .header(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(download.nome(), StandardCharsets.UTF_8).build().toString())
            .body(new FileSystemResource(download.arquivo()));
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
