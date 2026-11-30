package io.github.obmepplataforma.simulado;

import io.github.obmepplataforma.armazenamento.ImagensQuestoes;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Leitura da tentativa para a tela de resolução (TEL-03). Nenhum dado desta classe carrega o gabarito. */
@Service
class ConsultaResolucao {
    record ItemMapa(short ordem, boolean respondida) {}
    /** gabarito: preenchido só quando a tentativa exibida está concluída (RNF13). */
    record Visao(Long simuladoId, String titulo, int total, int respondidas, boolean editavel, boolean concluida,
                 short ordem, short ano, short fase, short nivel, short numero, String marcada, String gabarito,
                 List<ItemMapa> mapa, Long tentativaId, boolean pausada, int tempoSegundos) {
        public String tempoFormatado() {
            return "%02d:%02d:%02d".formatted(tempoSegundos / 3600, tempoSegundos / 60 % 60, tempoSegundos % 60);
        }
    }
    record ImagemDaQuestao(Path arquivo, String tipoMime) {}

    private final Atividades atividades;
    private final Tentativas tentativas;
    private final VinculosSimulado vinculos;
    private final ImagensQuestoes imagens;
    private final Clock relogio;

    ConsultaResolucao(Atividades atividades, Tentativas tentativas, VinculosSimulado vinculos,
                      ImagensQuestoes imagens, @Qualifier("relogioSimulado") Clock relogio) {
        this.atividades = atividades;
        this.tentativas = tentativas;
        this.vinculos = vinculos;
        this.imagens = imagens;
        this.relogio = relogio.withZone(CalendarioSimulado.FUSO);
    }

    /** Tentativa mais recente do simulado do aluno, na questão pedida ou na primeira ainda sem resposta. */
    @Transactional(readOnly = true)
    public Optional<Visao> consultar(String login, long simuladoId, Integer questao) {
        return simuladoDaConta(login, simuladoId).flatMap(simulado -> tentativas
            .findTopByAtividadeIdAndParticipacaoAlunoIdOrderByNumeroDesc(simuladoId, simulado.participacaoDestinatariaId())
            .map(tentativa -> montar(login, simulado, tentativa, questao)));
    }

    /** A imagem vai só para o dono do simulado e só depois que a tentativa começa, quando o uso já foi registrado. */
    @Transactional(readOnly = true)
    public Optional<ImagemDaQuestao> imagem(String login, long simuladoId, int ordem) {
        return simuladoDaConta(login, simuladoId)
            .filter(simulado -> tentativas.existsByAtividadeIdAndParticipacaoAlunoId(simuladoId, simulado.participacaoDestinatariaId()))
            .flatMap(simulado -> naOrdem(simulado, ordem))
            .flatMap(questao -> vinculos.arquivo(questao.questaoId()))
            .flatMap(arquivo -> imagens.localizar(arquivo.chave())
                .map(caminho -> new ImagemDaQuestao(caminho, arquivo.tipoMime())));
    }

    private Optional<Atividade> simuladoDaConta(String login, long simuladoId) {
        return atividades.findByIdAndTipo(simuladoId, Atividade.Tipo.SIMULADO)
            .filter(simulado -> vinculos.participacaoDaConta(simulado.participacaoDestinatariaId(), login));
    }

    private static Optional<AtividadeQuestao> naOrdem(Atividade simulado, int ordem) {
        return simulado.questoes().stream().filter(questao -> questao.ordem() == ordem).findFirst();
    }

    private Visao montar(String login, Atividade simulado, Tentativa tentativa, Integer pedida) {
        var composicao = simulado.questoes();
        var mapa = composicao.stream()
            .map(questao -> new ItemMapa(questao.ordem(), tentativa.resposta(questao.id()).isPresent()))
            .toList();
        int ordem = pedida == null
            ? mapa.stream().filter(item -> !item.respondida()).map(ItemMapa::ordem).findFirst().orElse((short) 1)
            : Math.clamp(pedida, 1, composicao.size());
        AtividadeQuestao atual = naOrdem(simulado, ordem).orElseThrow();
        var origem = vinculos.origens(List.of(atual.questaoId())).get(atual.questaoId());
        String marcada = tentativa.resposta(atual.id()).map(resposta -> String.valueOf(resposta.alternativa())).orElse(null);
        boolean editavel = tentativa.estado() == Tentativa.Estado.EM_ANDAMENTO
            && simulado.estado() == Atividade.Estado.PUBLICADA
            && vinculos.matriculaAtual(login, LocalDate.now(relogio), false)
                .map(matricula -> matricula.participacao() == simulado.participacaoDestinatariaId())
                .orElse(false);
        int respondidas = (int) mapa.stream().filter(ItemMapa::respondida).count();
        boolean concluida = tentativa.estado() == Tentativa.Estado.CONCLUIDA;
        String gabarito = concluida
            ? String.valueOf(vinculos.gabaritos(List.of(atual.questaoId())).get(atual.questaoId()))
            : null;
        return new Visao(simulado.id(), simulado.titulo(), composicao.size(), respondidas, editavel, concluida,
            (short) ordem, origem.ano(), origem.fase(), origem.nivel(), origem.numero(), marcada, gabarito, mapa,
            tentativa.id(), tentativa.pausada(), tentativa.tempoAcumuladoSegundos());
    }
}
