package io.github.obmepplataforma.diagnostico;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "diagnostico")
class Diagnostico {
    enum Estado { EM_ANDAMENTO, CONCLUIDO }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private Long participacaoAlunoId;
    @Enumerated(EnumType.STRING)
    private Estado estado;
    private OffsetDateTime iniciadoEm;
    private OffsetDateTime concluidoEm;
    @OneToMany(mappedBy = "diagnostico", cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @OrderBy("id asc")
    private List<ItemDiagnostico> itens = new ArrayList<>();

    protected Diagnostico() {}

    static Diagnostico iniciar(long participacao, OffsetDateTime agora) {
        Diagnostico diagnostico = new Diagnostico();
        diagnostico.participacaoAlunoId = participacao;
        diagnostico.estado = Estado.EM_ANDAMENTO;
        diagnostico.iniciadoEm = agora;
        return diagnostico;
    }

    void incluir(long tema, long questao) {
        if (estado != Estado.EM_ANDAMENTO) throw new IllegalStateException("O diagnóstico já foi concluído.");
        if (itens.stream().noneMatch(item -> item.temaId() == tema)) {
            itens.add(new ItemDiagnostico(this, tema, questao));
        }
    }

    void responder(long itemId, RespostaDiagnostico resposta, OffsetDateTime agora) {
        if (estado != Estado.EM_ANDAMENTO) throw new IllegalStateException("O diagnóstico já foi concluído.");
        item(itemId).responder(resposta, agora);
    }

    void concluir(OffsetDateTime agora) {
        if (estado == Estado.CONCLUIDO) return;
        if (itens.isEmpty() || itens.stream().anyMatch(item -> !item.respondido())) {
            throw new IllegalArgumentException("Responda os temas pendentes antes de concluir o diagnóstico.");
        }
        estado = Estado.CONCLUIDO;
        concluidoEm = agora;
    }

    private ItemDiagnostico item(long itemId) {
        return itens.stream().filter(item -> item.id() != null && item.id() == itemId).findFirst()
            .orElseThrow(() -> new org.springframework.security.access.AccessDeniedException(
                "Tema indisponível para este diagnóstico."));
    }

    Long id() { return id; }
    Long participacaoAlunoId() { return participacaoAlunoId; }
    Estado estado() { return estado; }
    List<ItemDiagnostico> itens() { return List.copyOf(itens); }
}
