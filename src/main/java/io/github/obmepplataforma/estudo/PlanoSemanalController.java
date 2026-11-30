package io.github.obmepplataforma.estudo;

import io.github.obmepplataforma.diagnostico.AvaliacaoDiagnostica;
import io.github.obmepplataforma.simulado.ConsultaSimulados;
import java.security.Principal;
import java.time.LocalDate;
import java.util.Locale;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/estudo/plano-semanal")
class PlanoSemanalController {
    private final Planejamento planejamento;
    private final ConsultaSimulados simulados;
    private final AvaliacaoDiagnostica diagnostico;
    private final SequenciaEstudo sequencia;

    PlanoSemanalController(Planejamento planejamento, ConsultaSimulados simulados, AvaliacaoDiagnostica diagnostico,
                          SequenciaEstudo sequencia) {
        this.planejamento = planejamento;
        this.simulados = simulados;
        this.diagnostico = diagnostico;
        this.sequencia = sequencia;
    }

    @GetMapping
    String abrir(Principal pessoa,
                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana,
                 @RequestParam(required = false) Long editar,
                 @RequestParam(required = false) Long excluir,
                 Model model) {
        model.addAttribute("itemEmEdicao", editar);
        model.addAttribute("itemParaExcluir", excluir);
        return mostrar(pessoa, semana, model);
    }

    private String mostrar(Principal pessoa, LocalDate semana, Model model) {
        var plano = planejamento.consultar(pessoa.getName(), semana);
        model.addAttribute("plano", plano);
        model.addAttribute("idioma", Locale.forLanguageTag("pt-BR"));
        if (plano.matriculado() && plano.inicio().equals(Semana.de(planejamento.hoje()).inicio())) {
            model.addAttribute("sequencia", sequencia.consultar(plano.participacao()));
            var recentes = simulados.recentes(plano.participacao());
            model.addAttribute("simuladosRecentes", recentes);
            model.addAttribute("temSimuladoEmAndamento", recentes.stream().anyMatch(s -> s.tentativaAberta() != null));
            model.addAttribute("diagnostico", diagnostico.resumo(pessoa.getName()));
        }
        return "estudo/plano-semanal";
    }

    @PostMapping("/meta")
    String definirMeta(Principal pessoa, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana,
                       @RequestParam(required = false) Integer quantidade, Model model, RedirectAttributes aviso) {
        try {
            planejamento.definirMeta(pessoa.getName(), semana, quantidade);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            return mostrar(pessoa, semana, model);
        }
        aviso.addFlashAttribute("aviso", "Meta semanal salva.");
        return retornar(semana, aviso);
    }

    @PostMapping("/itens/{id}/tema")
    String editarTema(Principal pessoa, @PathVariable Long id,
                      @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana,
                      @RequestParam(required = false) Long temaId, Model model, RedirectAttributes aviso) {
        try {
            planejamento.editarTema(pessoa.getName(), semana, id, temaId);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            model.addAttribute("itemEmEdicao", id);
            return mostrar(pessoa, semana, model);
        }
        aviso.addFlashAttribute("aviso", "Tema do item atualizado.");
        return retornar(semana, aviso);
    }

    @PostMapping("/itens/{id}/excluir")
    String excluir(Principal pessoa, @PathVariable Long id,
                   @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana,
                   Model model, RedirectAttributes aviso) {
        try {
            planejamento.excluir(pessoa.getName(), semana, id);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            return mostrar(pessoa, semana, model);
        }
        aviso.addFlashAttribute("aviso", "Item excluído do seu plano.");
        return retornar(semana, aviso);
    }

    @PostMapping("/itens")
    String adicionar(Principal pessoa,
                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana,
                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dia,
                     @RequestParam String descricao, @RequestParam(required = false) Long temaId,
                     Model model, RedirectAttributes aviso) {
        try {
            planejamento.adicionar(pessoa.getName(), semana, dia, descricao, temaId);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            model.addAttribute("descricao", descricao);
            model.addAttribute("diaSelecionado", dia);
            model.addAttribute("temaSelecionado", temaId);
            return mostrar(pessoa, semana, model);
        }
        aviso.addFlashAttribute("aviso", "Item adicionado ao seu plano.");
        return retornar(semana, aviso);
    }

    @PostMapping("/itens/{id}/conclusao")
    String concluir(Principal pessoa, @PathVariable Long id,
                    @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana,
                    @RequestParam boolean concluido, Model model, RedirectAttributes aviso) {
        try {
            planejamento.definirConclusao(pessoa.getName(), semana, id, concluido);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("erro", ex.getMessage());
            return mostrar(pessoa, semana, model);
        }
        aviso.addFlashAttribute("aviso", concluido ? "Item marcado como concluído." : "Item marcado como pendente.");
        return retornar(semana, aviso);
    }

    private String retornar(LocalDate semana, RedirectAttributes atributos) {
        atributos.addAttribute("semana", semana.toString());
        return "redirect:/estudo/plano-semanal";
    }
}
