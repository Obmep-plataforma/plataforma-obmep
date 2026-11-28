package io.github.obmepplataforma.estudo;

import java.time.*;
import java.util.List;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class Planejamento {
    record Item(Long id, String descricao, LocalDate dia, String tema, OffsetDateTime concluidoEm) {
        public boolean concluido() { return concluidoEm != null; }
    }
    record Dia(LocalDate data, List<Item> itens) {}
    record Visao(LocalDate inicio, LocalDate fim, boolean matriculado, boolean editavel,
                 List<Dia> dias, List<VinculosEstudo.TemaDisponivel> temas, long total, long concluidos) {
        public long pendentes() { return total - concluidos; }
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
        Semana semana = Semana.de(referencia == null ? hoje() : referencia);
        var participacao = vinculos.participacaoAtual(login, hoje(), false);
        List<Item> lista = participacao.flatMap(id -> planos.findByParticipacaoAlunoIdAndInicioSemana(id, semana.inicio()))
            .map(plano -> itens.findByPlanoSemanalIdOrderByDataPlanejadaAscIdAsc(plano.id()).stream()
                .map(i -> new Item(i.id(), i.descricao(), i.dataPlanejada(), vinculos.nomeTema(i.temaId()),
                    i.concluidoEm() == null ? null : i.concluidoEm().atZoneSameInstant(Semana.FUSO).toOffsetDateTime())).toList())
            .orElse(List.of());
        List<Dia> dias = semana.dias().stream()
            .map(data -> new Dia(data, lista.stream().filter(i -> i.dia().equals(data)).toList())).toList();
        boolean editavel = participacao.isPresent() && semana.editavel(hoje());
        return new Visao(semana.inicio(), semana.fim(), participacao.isPresent(), editavel, dias,
            editavel ? vinculos.temasAtivos() : List.of(), lista.size(), lista.stream().filter(Item::concluido).count());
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
        if (tema != null && !vinculos.temaAtivo(tema)) {
            throw new IllegalArgumentException("Escolha um tema ativo ou registre uma anotação livre.");
        }
        OffsetDateTime agora = OffsetDateTime.now(relogio);
        PlanoSemanal plano = planos.findByParticipacaoAlunoIdAndInicioSemana(participacao, inicio)
            .orElseGet(() -> planos.saveAndFlush(new PlanoSemanal(participacao, semana, agora)));
        itens.save(new ItemPlano(plano.id(), tema, texto, dia, agora));
        plano.registrarAlteracao(agora);
    }

    @Transactional
    public void definirConclusao(String login, LocalDate inicio, Long itemId, boolean concluido) {
        Semana semana = new Semana(inicio);
        semana.exigirEdicao(hoje());
        Long participacao = participacaoParaAlterar(login);
        PlanoSemanal plano = planos.findByParticipacaoAlunoIdAndInicioSemana(participacao, inicio)
            .orElseThrow(() -> new AccessDeniedException("Item indisponível para esta conta."));
        ItemPlano item = itens.findByIdAndPlanoSemanalId(itemId, plano.id())
            .orElseThrow(() -> new AccessDeniedException("Item indisponível para esta conta."));
        OffsetDateTime agora = OffsetDateTime.now(relogio);
        item.definirConcluido(concluido, agora);
        plano.registrarAlteracao(agora);
    }

    private Long participacaoParaAlterar(String login) {
        return vinculos.participacaoAtual(login, hoje(), true)
            .orElseThrow(() -> new AccessDeniedException("É necessário ter uma matrícula ativa para alterar o plano."));
    }
}
