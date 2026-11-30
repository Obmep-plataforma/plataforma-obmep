package io.github.obmepplataforma.usuario;

import java.time.LocalDate;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Gestão de edições pelo professor. */
@Controller
@RequestMapping("/gestao/edicoes")
class EdicoesController {
    private static final String LISTA = "redirect:/gestao/edicoes";
    private static final String EDITAR = "usuario/editar-edicao";

    record Formulario(String ano,
                      @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
                      @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim) {}

    private final Cadastros cadastros;

    EdicoesController(Cadastros cadastros) {
        this.cadastros = cadastros;
    }

    @GetMapping
    String lista(@ModelAttribute("formulario") Formulario formulario, Model model) {
        return carregarLista(model);
    }

    @PostMapping
    String criar(@ModelAttribute("formulario") Formulario formulario, BindingResult dados,
                 Model model, RedirectAttributes aviso) {
        return salvar(null, formulario, dados, model, aviso);
    }

    @GetMapping("/{id}/editar")
    String abrirEdicao(@PathVariable Long id, Model model) {
        Cadastros.EdicaoResumo edicao = cadastros.consultarEdicao(id);
        model.addAttribute("edicao", edicao);
        model.addAttribute("formulario", new Formulario(edicao.ano().toString(), edicao.dataInicio(), edicao.dataFim()));
        return EDITAR;
    }

    @PostMapping("/{id}/editar")
    String editar(@PathVariable Long id, @ModelAttribute("formulario") Formulario formulario, BindingResult dados,
                  Model model, RedirectAttributes aviso) {
        model.addAttribute("edicao", cadastros.consultarEdicao(id));
        return salvar(id, formulario, dados, model, aviso);
    }

    @GetMapping("/{id}/remover")
    String confirmarRemocao(@PathVariable Long id, Model model) {
        Cadastros.RemocaoEdicao remocao = cadastros.consultarRemocao(id);
        model.addAttribute("edicao", remocao.edicao());
        model.addAttribute("excluir", remocao.excluir());
        return "usuario/confirmar-remocao-edicao";
    }

    @PostMapping("/{id}/remover")
    String remover(@PathVariable Long id, @RequestParam boolean excluir, RedirectAttributes aviso) {
        try {
            cadastros.removerEdicao(id, excluir);
            aviso.addFlashAttribute("aviso", excluir ? "Edição excluída." : "Edição inativada.");
        } catch (DataIntegrityViolationException ex) {
            aviso.addFlashAttribute("erro", "A edição está vinculada a outros registros. Abra a remoção novamente.");
        }
        return LISTA;
    }

    @PostMapping("/{id}/reativar")
    String reativar(@PathVariable Long id, RedirectAttributes aviso) {
        cadastros.reativarEdicao(id);
        aviso.addFlashAttribute("aviso", "Edição reativada.");
        return LISTA;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    String edicaoInvalida(IllegalArgumentException ex, RedirectAttributes aviso) {
        aviso.addFlashAttribute("erro", ex.getMessage());
        return LISTA;
    }

    private String salvar(Long id, Formulario formulario, BindingResult dados, Model model, RedirectAttributes aviso) {
        if (dados.hasErrors()) {
            return formularioComErro(id, model, "Confira as datas informadas.");
        }
        try {
            if (id == null) {
                short ano = cadastros.criarEdicao(formulario.ano(), formulario.inicio(), formulario.fim());
                aviso.addFlashAttribute("aviso", "Edição " + ano + " cadastrada.");
            } else {
                cadastros.editarEdicao(id, formulario.ano(), formulario.inicio(), formulario.fim());
                aviso.addFlashAttribute("aviso", "Edição atualizada.");
            }
            return LISTA;
        } catch (IllegalArgumentException ex) {
            return formularioComErro(id, model, ex.getMessage());
        } catch (DataIntegrityViolationException ex) {
            return formularioComErro(id, model, "Não foi possível salvar a edição. Confira se o ano está disponível.");
        }
    }

    private String formularioComErro(Long id, Model model, String mensagem) {
        model.addAttribute("erro", mensagem);
        return id == null ? carregarLista(model) : EDITAR;
    }

    private String carregarLista(Model model) {
        model.addAttribute("edicoes", cadastros.edicoes());
        return "usuario/edicoes";
    }
}
