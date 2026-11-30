package io.github.obmepplataforma.acompanhamento;

import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/**
 * Usa o mesmo contexto do Spring dos outros testes, sem relógio próprio, para não abrir mais um grupo de
 * conexões com o banco. Por isso as páginas pedem a semana pelo endereço. A semana inicial calculada pelo
 * relógio, inclusive na virada de domingo para segunda, fica com ProgressoTurmaTests e AlcanceTurmaTests.
 */
@SpringBootTest
@Transactional
class AcompanhamentoWebTests {
    static final String ROTA = "/gestao/acompanhamento";

    @Autowired WebApplicationContext contexto;
    @Autowired JdbcTemplate banco;
    MockMvc mvc;
    String monitor = "monitor-web-t14-" + UUID.randomUUID();
    String professor = "professor-web-t14-" + UUID.randomUUID();
    String aluna = "aluna-web-t14-" + UUID.randomUUID();
    int ano;
    long edicao;
    long anterior;
    long ana;
    long davi;

    @BeforeEach
    void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(contexto).apply(springSecurity()).build();
        ano = ThreadLocalRandom.current().nextInt(16000, 16900);
        edicao = edicao(ano, "2026-03-01", null);
        // A edição anterior terminou no domingo, 30/11/2025. A última semana começa em 24/11/2025.
        anterior = edicao(ano - 1, "2025-03-01", "2025-11-30");
        long monitorId = conta(monitor, "Monitor web", "MONITOR", true);
        conta(professor, "Professor web", "PROFESSOR", true);
        banco.update("INSERT INTO vinculo_monitor (usuario_id, edicao_id, data_inicio) VALUES (?, ?, '2026-03-01')",
            monitorId, edicao);

        // Ana: 2 de 4 itens e um simulado refeito. Bruno: sem plano. Carla, com a conta inativa: 1 de 1 item.
        ana = matricular(conta(aluna, "Ana Beatriz", "ALUNO", true), edicao);
        matricular(conta("bruno-web-t14-" + UUID.randomUUID(), "Bruno Lima", "ALUNO", true), edicao);
        long carla = matricular(conta("carla-web-t14-" + UUID.randomUUID(), "Carla Souza", "ALUNO", false), edicao);
        itens(plano(ana, "2026-11-23"), "2026-11-24", 2, 2);
        itens(plano(carla, "2026-11-23"), "2026-11-26", 0, 1);
        long simulado = simulado(ana);
        concluir(simulado, ana, 1);
        concluir(simulado, ana, 2);

        davi = matricular(conta("davi-web-t14-" + UUID.randomUUID(), "Davi Rocha", "ALUNO", true), anterior);
        itens(plano(davi, "2025-11-24"), "2025-11-28", 1, 1);
    }

    long edicao(int anoEdicao, String inicio, String fim) {
        return banco.queryForObject("""
            INSERT INTO edicao (ano, data_inicio, data_fim) VALUES (?, ?::date, ?::date) RETURNING id
            """, Long.class, anoEdicao, inicio, fim);
    }

    long conta(String login, String nome, String perfil, boolean ativa) {
        return banco.queryForObject("""
            INSERT INTO usuario (nome, login, perfil, senha_hash, ativo, deve_trocar_senha)
            VALUES (?, ?, ?, 'hash-teste', ?, false) RETURNING id
            """, Long.class, nome, login, perfil, ativa);
    }

    long matricular(long usuario, long edicaoId) {
        return banco.queryForObject("""
            INSERT INTO participacao_aluno (usuario_id, edicao_id, data_entrada) VALUES (?, ?, '2025-03-01') RETURNING id
            """, Long.class, usuario, edicaoId);
    }

    long plano(long participacao, String semana) {
        return banco.queryForObject("""
            INSERT INTO plano_semanal (participacao_aluno_id, inicio_semana) VALUES (?, ?::date) RETURNING id
            """, Long.class, participacao, semana);
    }

    void itens(long plano, String dia, int pendentes, int concluidos) {
        for (int i = 0; i < pendentes + concluidos; i++) {
            banco.update("""
                INSERT INTO item_plano (plano_semanal_id, descricao, data_planejada, concluido_em)
                VALUES (?, 'Estudo do T14', ?::date, CASE WHEN ? THEN CURRENT_TIMESTAMP END)
                """, plano, dia, i >= pendentes);
        }
    }

    long simulado(long participacao) {
        return banco.queryForObject("""
            INSERT INTO atividade (tipo, edicao_id, criado_por_id, atualizado_por_id,
                                   participacao_destinataria_id, titulo, estado)
            SELECT 'SIMULADO', edicao_id, usuario_id, usuario_id, id, 'Simulado do T14', 'PUBLICADA'
            FROM participacao_aluno WHERE id = ? RETURNING id
            """, Long.class, participacao);
    }

    void concluir(long atividade, long participacao, int numero) {
        banco.update("""
            INSERT INTO tentativa (atividade_id, participacao_aluno_id, numero, estado, concluida_em)
            VALUES (?, ?, ?, 'CONCLUIDA', CURRENT_TIMESTAMP)
            """, atividade, participacao, numero);
    }

    RequestPostProcessor comoMonitor() { return user(monitor).roles("MONITOR"); }

    RequestPostProcessor comoProfessor() { return user(professor).roles("PROFESSOR"); }

    @Test
    void monitorVeOPlanoDaSemanaEAsAtividadesDeCadaAluno() throws Exception {
        // Uma quarta-feira leva à semana que começa na segunda, 23/11.
        mvc.perform(get(ROTA).param("semana", "2026-11-25").with(comoMonitor()))
            .andExpect(status().isOk())
            .andExpect(view().name("acompanhamento/turma"))
            .andExpect(content().string(containsString("Edição " + ano + " · semana de 23/11 a 29/11/2026")))
            .andExpect(content().string(containsString("3 alunos matriculados.")))
            .andExpect(content().string(matchesPattern("(?s).*Ana Beatriz.*?2 de 4 itens · 50%</span>.*?Atividades</span>\\s*<span>1</span>"
                + ".*Bruno Lima.*?Sem planejamento</span>.*?Atividades</span>\\s*<span>0</span>"
                + ".*Carla Souza.*?Inativo.*?1 de 1 item · 100%</span>.*?Atividades</span>\\s*<span>0</span>.*")))
            .andExpect(content().string(not(containsString("Davi Rocha"))));
    }

    @Test
    void alunoNaoAbreOPainelESoAEquipeVeOMenu() throws Exception {
        mvc.perform(get(ROTA).with(user(aluna).roles("ALUNO"))).andExpect(status().isForbidden());
        mvc.perform(get(ROTA)).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/estudo/plano-semanal").with(user(aluna).roles("ALUNO")))
            .andExpect(status().isOk())
            .andExpect(content().string(not(containsString(ROTA))));
        mvc.perform(get(ROTA).with(comoMonitor()))
            .andExpect(content().string(containsString("href=\"" + ROTA + "\">Acompanhamento</a>")));
    }

    @Test
    void monitorNaoAbreOutraEdicaoPeloEndereco() throws Exception {
        mvc.perform(get(ROTA).param("edicao", String.valueOf(anterior)).with(comoMonitor()))
            .andExpect(status().isForbidden());
    }

    @Test
    void monitorSemVinculoVeOAviso() throws Exception {
        String novo = "monitor-sem-vinculo-t14-" + UUID.randomUUID();
        conta(novo, "Monitor sem vínculo", "MONITOR", true);

        mvc.perform(get(ROTA).with(user(novo).roles("MONITOR")))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Você ainda não tem vínculo com uma edição.")))
            .andExpect(content().string(not(containsString("Progresso dos alunos"))));
    }

    @Test
    void professorTrocaDeEdicaoEDeSemana() throws Exception {
        mvc.perform(get(ROTA).param("edicao", String.valueOf(anterior)).param("semana", "2025-10-15").with(comoProfessor()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Edição " + (ano - 1) + " · semana de 13/10 a 19/10/2025")))
            .andExpect(content().string(matchesPattern("(?s).*Davi Rocha.*?Sem planejamento</span>.*")))
            .andExpect(content().string(not(containsString("Ana Beatriz"))))
            .andExpect(content().string(containsString(">" + ano + " · Ativa</option>")))
            .andExpect(content().string(containsString("selected=\"selected\">" + (ano - 1) + " · Encerrada</option>")));
    }

    @Test
    void navegaParaASemanaAnteriorEAProxima() throws Exception {
        // Sem semana pedida, a página abre na semana atual e oferece o botão para voltar a ela.
        mvc.perform(get(ROTA).with(comoMonitor()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString(">Semana atual</a>")));

        mvc.perform(get(ROTA).param("semana", "2026-11-23").with(comoMonitor()))
            .andExpect(content().string(containsString(ROTA + "?edicao=" + edicao + "&amp;semana=2026-11-16")))
            .andExpect(content().string(containsString(ROTA + "?edicao=" + edicao + "&amp;semana=2026-11-30")))
            .andExpect(content().string(containsString(ROTA + "?edicao=" + edicao + "\">Semana atual</a>")));

        mvc.perform(get(ROTA).param("edicao", String.valueOf(edicao)).param("semana", "2026-11-30").with(comoMonitor()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("semana de 30/11 a 06/12/2026")))
            .andExpect(content().string(matchesPattern("(?s).*Ana Beatriz.*?Sem planejamento</span>.*?Atividades</span>\\s*<span>1</span>.*")));
    }

    @Test
    void edicaoEncerradaAbreNaUltimaSemana() throws Exception {
        mvc.perform(get(ROTA).param("edicao", String.valueOf(anterior)).with(comoProfessor()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("semana de 24/11 a 30/11/2025")))
            .andExpect(content().string(containsString(">Última semana</a>")))
            .andExpect(content().string(matchesPattern("(?s).*Davi Rocha.*?1 de 2 itens · 50%</span>.*")));
    }

    @Test
    void edicaoSemAlunosMostraOAviso() throws Exception {
        long vazia = edicao(ano + 1, "2026-03-01", null);

        mvc.perform(get(ROTA).param("edicao", String.valueOf(vazia)).with(comoProfessor()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Nenhum aluno matriculado nesta edição.")))
            .andExpect(content().string(not(containsString("Progresso dos alunos"))));
    }

    @Test
    void parametrosInvalidosSaoRecusados() throws Exception {
        mvc.perform(get(ROTA).param("semana", "30/11/2026").with(comoMonitor())).andExpect(status().isBadRequest());
        mvc.perform(get(ROTA).param("edicao", "abc").with(comoMonitor())).andExpect(status().isBadRequest());
    }

    @Test
    void painelMostraAcertosEAbreODetalheComARotaDeVolta() throws Exception {
        long autor = banco.queryForObject("SELECT id FROM usuario WHERE login = ?", Long.class, professor);
        String nomeTema = "Geometria " + UUID.randomUUID();
        long tema = banco.queryForObject("""
            INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?) RETURNING id
            """, Long.class, nomeTema, autor, autor);
        banco.update("INSERT INTO tema (nome, criado_por_id, atualizado_por_id) VALUES (?, ?, ?)",
            "Estatística " + UUID.randomUUID(), autor, autor);
        long arquivo = banco.queryForObject("""
            INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
            VALUES (?, 'questao.png', 'image/png', 1) RETURNING id
            """, Long.class, "questoes/t16-web-" + UUID.randomUUID() + ".png");
        long questao = banco.queryForObject("""
            INSERT INTO questao (ano, fase, numero_original, arquivo_id, gabarito, dificuldade,
                                 criado_por_id, atualizado_por_id)
            VALUES (2024, 1, 32002, ?, 'A', 'FACIL', ?, ?) RETURNING id
            """, Long.class, arquivo, autor, autor);
        banco.update("INSERT INTO questao_tema (questao_id, tema_id) VALUES (?, ?)", questao, tema);
        long item = banco.queryForObject("""
            INSERT INTO atividade_questao (atividade_id, questao_id, ordem)
            SELECT id, ?, 1 FROM atividade WHERE participacao_destinataria_id = ? RETURNING id
            """, Long.class, questao, ana);
        banco.update("""
            INSERT INTO resposta (tentativa_id, atividade_questao_id, alternativa)
            SELECT id, ?, 'E' FROM tentativa WHERE participacao_aluno_id = ? AND numero = 2
            """, item, ana);
        String detalhe = ROTA + "/alunos/" + ana;
        String consulta = "?edicao=" + edicao + "&amp;semana=2026-11-23";

        mvc.perform(get(ROTA).param("semana", "2026-11-23").with(comoMonitor()))
            .andExpect(content().string(containsString(">Acertos</th>")))
            .andExpect(content().string(containsString("0 de 1 · 0%")))
            .andExpect(content().string(containsString("Sem respostas")))
            .andExpect(content().string(containsString("href=\"" + detalhe + consulta + "\"")));
        mvc.perform(get(detalhe).param("edicao", String.valueOf(edicao)).param("semana", "2026-11-23").with(comoMonitor()))
            .andExpect(status().isOk())
            .andExpect(view().name("acompanhamento/desempenho"))
            .andExpect(content().string(containsString("Ana Beatriz · Edição " + ano)))
            .andExpect(content().string(containsString(nomeTema)))
            .andExpect(content().string(containsString("0 de 1 · 0%")))
            .andExpect(content().string(containsString("Sem respostas")))
            .andExpect(content().string(containsString("href=\"" + ROTA + consulta + "\"")));
    }

    @Test
    void detalheRecusaAlunoEParticipacaoDeOutraEdicao() throws Exception {
        mvc.perform(get(ROTA + "/alunos/" + ana).param("edicao", String.valueOf(edicao)).with(user(aluna).roles("ALUNO")))
            .andExpect(status().isForbidden());
        mvc.perform(get(ROTA + "/alunos/" + davi).param("edicao", String.valueOf(anterior)).with(comoMonitor()))
            .andExpect(status().isForbidden());
        mvc.perform(get(ROTA + "/alunos/" + davi).param("edicao", String.valueOf(edicao)).with(comoMonitor()))
            .andExpect(status().isForbidden());
        mvc.perform(get(ROTA + "/alunos/" + davi).param("edicao", String.valueOf(anterior)).with(comoProfessor()))
            .andExpect(status().isOk());
    }
}
