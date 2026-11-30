package io.github.obmepplataforma.simulado;

import io.github.obmepplataforma.questao.UsoQuestoes;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ListasFixas {
    static final int LIMITE_TITULO = 150;

    record Pedido(Long edicao, String titulo, String descricao, List<Long> questoes) {}
    record Resumo(long id, short ano, String titulo, int quantidade, Atividade.Estado estado) {}
    record Item(short ordem, long id, VinculosSimulado.Origem origem) {}
    record Detalhe(Resumo resumo, String descricao, List<Item> itens) {}
    record Painel(List<VinculosLista.Edicao> edicoes, List<Resumo> listas) {}
    record Formulario(List<VinculosLista.Edicao> edicoes, List<VinculosLista.Questao> acervo) {}

    private final Atividades atividades;
    private final VinculosLista vinculos;
    private final VinculosSimulado questoes;
    private final UsoQuestoes usoQuestoes;
    private final Clock relogio;

    ListasFixas(Atividades atividades, VinculosLista vinculos, VinculosSimulado questoes, UsoQuestoes usoQuestoes,
                @Qualifier("relogioSimulado") Clock relogio) {
        this.atividades = atividades;
        this.vinculos = vinculos;
        this.questoes = questoes;
        this.usoQuestoes = usoQuestoes;
        this.relogio = relogio.withZone(CalendarioSimulado.FUSO);
    }

    @Transactional(readOnly = true)
    public Painel painel(String login) {
        var edicoes = edicoes(login);
        if (edicoes.isEmpty()) return new Painel(edicoes, List.of());
        Map<Long, VinculosLista.Edicao> porId = edicoes.stream()
            .collect(Collectors.toMap(VinculosLista.Edicao::id, Function.identity()));
        var listas = atividades.findByTipoAndEdicaoIdInOrderByCriadoEmDescIdDesc(
                Atividade.Tipo.LISTA, edicoes.stream().map(VinculosLista.Edicao::id).toList()).stream()
            .map(lista -> resumo(lista, porId.get(lista.edicaoId()))).toList();
        return new Painel(edicoes, listas);
    }

    @Transactional(readOnly = true)
    public Formulario formulario(String login) {
        var disponiveis = edicoes(login).stream().filter(VinculosLista.Edicao::publicavel).toList();
        return new Formulario(disponiveis, disponiveis.isEmpty() ? List.of() : vinculos.acervo());
    }

    @Transactional(readOnly = true)
    public Optional<Detalhe> detalhe(String login, long id) {
        var edicoes = edicoes(login);
        return atividades.findByIdAndTipo(id, Atividade.Tipo.LISTA).flatMap(lista ->
            edicoes.stream().filter(edicao -> edicao.id() == lista.edicaoId()).findFirst()
                .map(edicao -> detalhe(lista, edicao)));
    }

    @Transactional
    public long publicar(String login, Pedido pedido) {
        if (pedido.edicao() == null) throw new IllegalArgumentException("Escolha a edição da lista.");
        var edicao = edicoes(login).stream()
            .filter(item -> item.id() == pedido.edicao())
            .findFirst().orElseThrow(() -> new AccessDeniedException("Você não pode publicar nessa edição."));
        if (!edicao.publicavel()) throw new IllegalArgumentException("Escolha uma edição vigente.");

        String titulo = Objects.requireNonNullElse(pedido.titulo(), "").strip();
        if (titulo.isEmpty() || titulo.codePointCount(0, titulo.length()) > LIMITE_TITULO) {
            throw new IllegalArgumentException("Informe um título de até " + LIMITE_TITULO + " caracteres.");
        }
        var escolhidas = pedido.questoes();
        if (escolhidas == null || escolhidas.isEmpty()) {
            throw new IllegalArgumentException("Adicione pelo menos uma questão.");
        }
        if (escolhidas.size() > Short.MAX_VALUE) {
            throw new IllegalArgumentException("A lista excede o limite de questões.");
        }
        if (escolhidas.stream().anyMatch(Objects::isNull) || new HashSet<>(escolhidas).size() != escolhidas.size()) {
            throw new IllegalArgumentException("Escolha questões válidas, sem repetições.");
        }
        // O registro de uso bloqueia as versões antes de verificar a elegibilidade e publicar.
        usoQuestoes.registrar(escolhidas);
        if (!vinculos.todasPublicaveis(escolhidas)) {
            throw new IllegalArgumentException("Uma das questões selecionadas saiu do acervo ou não está disponível para listas.");
        }

        String descricao = Objects.requireNonNullElse(pedido.descricao(), "").strip();
        var lista = Atividade.listaPublicada(edicao.id(), edicao.autor(), titulo,
            descricao.isEmpty() ? null : descricao, escolhidas, OffsetDateTime.now(relogio));
        return atividades.saveAndFlush(lista).id();
    }

    private List<VinculosLista.Edicao> edicoes(String login) {
        return vinculos.edicoes(login, LocalDate.now(relogio));
    }

    private static Resumo resumo(Atividade lista, VinculosLista.Edicao edicao) {
        return new Resumo(lista.id(), edicao.ano(), lista.titulo(), lista.questoes().size(), lista.estado());
    }

    private Detalhe detalhe(Atividade lista, VinculosLista.Edicao edicao) {
        var itens = lista.questoes();
        var origens = itens.isEmpty() ? Map.<Long, VinculosSimulado.Origem>of()
            : questoes.origens(itens.stream().map(AtividadeQuestao::questaoId).toList());
        return new Detalhe(resumo(lista, edicao), lista.descricao(), itens.stream()
            .map(item -> new Item(item.ordem(), item.questaoId(), origens.get(item.questaoId()))).toList());
    }
}
