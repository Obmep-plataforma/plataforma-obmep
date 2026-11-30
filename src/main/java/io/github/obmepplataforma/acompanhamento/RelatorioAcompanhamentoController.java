package io.github.obmepplataforma.acompanhamento;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("/gestao/acompanhamento")
class RelatorioAcompanhamentoController {
    private static final MediaType CSV = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final ProgressoTurma progresso;

    RelatorioAcompanhamentoController(ProgressoTurma progresso) {
        this.progresso = progresso;
    }

    @GetMapping("/relatorio")
    String relatorio(Principal pessoa, @RequestParam(required = false) Long edicao,
                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate semana,
                     Model model) {
        model.addAttribute("painel", progresso.abrir(pessoa.getName(), edicao, semana));
        model.addAttribute("semana", semana);
        return "acompanhamento/relatorio";
    }

    @GetMapping("/exportar")
    ResponseEntity<byte[]> exportar(Principal pessoa, @RequestParam(required = false) Long edicao,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                                    LocalDate semana) {
        var painel = progresso.abrir(pessoa.getName(), edicao, semana);
        if (painel.semEdicao()) throw new AccessDeniedException("Nenhuma edição disponível para exportação.");

        short ano = painel.edicao().ano();
        var turma = painel.turma();
        String nome = "acompanhamento-" + ano + "-semana-" + turma.inicioSemana() + ".csv";
        return ResponseEntity.ok()
            .contentType(CSV)
            .cacheControl(CacheControl.noStore().cachePrivate())
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nome).build().toString())
            .body(RelatorioAcompanhamentoCsv.gerar(ano, turma));
    }
}
