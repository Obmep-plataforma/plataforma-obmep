package io.github.obmepplataforma.estudo;

import java.time.*;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class Planejamento {
    record Item(Long id, String descricao, LocalDate dia, Long temaId, String tema, OffsetDateTime concluidoEm) {
        public boolean concluido() { return concluidoEm != null; }
    }
    record Dia(LocalDate data, List<Item> itens) {}
    record Visao(LocalDate inicio, LocalDate fim, Long participacao, boolean editavel,
                 List<Dia> dias, List<VinculosEstudo.TemaDisponivel> temas, long total, long concluidos,
                 Integer metaItens) {
        public boolean matriculado() { return participacao != null; }
        public long pendentes() { return total - concluidos; }
        public long progressoMeta() { return metaItens == null ? 0 : Math.min(concluidos, metaItens); }
        public boolean ofereceTema(Long id) { return temas.stream().anyMatch(tema -> tema.id().equals(id)); }
    }

    private final PlanosSemanais planos;
    private final ItensPlano itens;
    private final VinculosEstudo vinculos;
    private final Clock relogio;

    Planejamento(PlanosSemanais planos, ItensPlano itens, VinculosEstudo vinculos,
                 @Qualifier("relogioEstudo") Clock relogio) {
        this.planos = planos;
        this.itens = itens;
        this.vinculos = vinculos;
        this.relogio = relogio.withZone(Semana.FUSO);
    }

    LocalDate hoje() { return LocalDate.now(relogio); }

    @Transactional(readOnly = true)
    public Visao consultar(String login, LocalDate referencia) {
        LocalDate hoje = hoje();
        Semana semana = Semana.de(referencia == null ? hoje : referencia);
        var participacao = vinculos.participacaoAtual(login, hoje, false);
        var planoDaSemana = participacao.flatMap(id -> planos.findByParticipacaoAlunoIdAndInicioSemana(id, semana.inicio()));
        List<Item> lista = planoDaSemana
            .map(plano -> itens.findByPlanoSemanalIdOrderByDataPlanejadaAscIdAsc(plano.id()).stream()
                .map(i -> new Item(i.id(), i.descricao(), i.dataPlanejada(), i.temaId(), vinculos.nomeTema(i.temaId()),
                    i.concluidoEm() == null ? null : i.concluidoEm().atZoneSameInstant(Semana.FUSO).toOffsetDateTime())).toList())
            .orElse(List.of());
        List<Dia> dias = semana.dias().stream()
            .map(data -> new Dia(data, lista.stream().filter(i -> i.dia().equals(data)).toList())).toList();
        boolean editavel = participacao.isPresent() && semana.editavel(hoje);
        return new Visao(semana.inicio(), semana.fim(), participacao.orElse(null), editavel, dias,
            editavel ? vinculos.temasAtivos() : List.of(), lista.size(),
            lista.stream().filter(Item::concluido).count(), planoDaSemana.map(PlanoSemanal::metaItens).orElse(null));
    }

    @Transactional
    public void adicionar(String login, LocalDate inicio, LocalDate dia, String descricao, Long tema) {
        Semana semana = new Semana(inicio);
        semana.exigirEdicao(hoje());
        semana.exigirDia(dia);
        String texto = descricao == null ? "" : descricao.strip();
        if (texto.isEmpty() || texto.length() > 255) {
            throw new IllegalArgumentException("Descreva o estudo em até 255 caracteres.");
        }
        Long participacao = participacaoParaAlterar(login);
        validarTema(tema);
        OffsetDateTime agora = OffsetDateTime.now(relogio);
        PlanoSemanal plano = obterOuCriarPlano(participacao, semana, agora);
        itens.save(new ItemPlano(plano.id(), tema, texto, dia, agora));
        plano.registrarAlteracao(agora);
    }

    @Transactional
    public void definirMeta(String login, LocalDate inicio, Integer quantidade) {
        Semana semana = new Semana(inicio);
        semana.exigirEdicao(hoje());
        if (quantidade == null || quantidade < 1) {
            throw new IllegalArgumentException("Informe uma meta de pelo menos 1 item.");
        }
        Long participacao = participacaoParaAlterar(login);
        OffsetDateTime agora = OffsetDateTime.now(relogio);
        obterOuCriarPlano(participacao, semana, agora).definirMeta(quantidade, agora);
    }

    @Transactional
    public void definirConclusao(String login, LocalDate inicio, Long itemId, boolean concluido) {
        PlanoSemanal plano = planoParaAlterar(login, inicio);
        ItemPlano item = itemParaAlterar(plano, itemId);
        OffsetDateTime agora = OffsetDateTime.now(relogio);
        item.definirConcluido(concluido, agora);
        plano.registrarAlteracao(agora);
    }

    @Transactional
    public void editarTema(String login, LocalDate inicio, Long itemId, Long tema) {
        PlanoSemanal plano = planoParaAlterar(login, inicio);
        ItemPlano item = itemParaAlterar(plano, itemId);
        if (Objects.equals(item.temaId(), tema)) return;
        validarTema(tema);
        OffsetDateTime agora = OffsetDateTime.now(relogio);
        item.definirTema(tema, agora);
        plano.registrarAlteracao(agora);
    }

    @Transactional
    public void excluir(String login, LocalDate inicio, Long itemId) {
        PlanoSemanal plano = planoParaAlterar(login, inicio);
        itens.delete(itemParaAlterar(plano, itemId));
        plano.registrarAlteracao(OffsetDateTime.now(relogio));
    }

    private void validarTema(Long tema) {
        if (tema != null && !vinculos.temaAtivo(tema)) {
            throw new IllegalArgumentException("Escolha um tema ativo ou registre uma anotação livre.");
        }
    }

    private PlanoSemanal obterOuCriarPlano(Long participacao, Semana semana, OffsetDateTime agora) {
        return planos.findByParticipacaoAlunoIdAndInicioSemana(participacao, semana.inicio())
            .orElseGet(() -> planos.saveAndFlush(new PlanoSemanal(participacao, semana, agora)));
    }

    private PlanoSemanal planoParaAlterar(String login, LocalDate inicio) {
        Semana semana = new Semana(inicio);
        semana.exigirEdicao(hoje());
        Long participacao = participacaoParaAlterar(login);
        return planos.findByParticipacaoAlunoIdAndInicioSemana(participacao, inicio)
            .orElseThrow(() -> new AccessDeniedException("Item indisponível para esta conta."));
    }

    private ItemPlano itemParaAlterar(PlanoSemanal plano, Long itemId) {
        return itens.findByIdAndPlanoSemanalId(itemId, plano.id())
            .orElseThrow(() -> new AccessDeniedException("Item indisponível para esta conta."));
    }

    private Long participacaoParaAlterar(String login) {
        return vinculos.participacaoAtual(login, hoje(), true)
            .orElseThrow(() -> new AccessDeniedException("É necessário ter uma matrícula ativa para alterar o plano."));
    }
}
