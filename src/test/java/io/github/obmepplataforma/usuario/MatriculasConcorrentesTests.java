package io.github.obmepplataforma.usuario;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.Connection;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class MatriculasConcorrentesTests {
    @Autowired DataSource fonte;
    @Autowired JdbcTemplate banco;
    @Autowired Cadastros cadastros;
    @Autowired PlatformTransactionManager gerenciador;

    @Test
    void matriculasSimultaneasPreservamUmUnicoVinculo() throws Exception {
        String login = "concorrencia-" + UUID.randomUUID();
        long aluno = banco.queryForObject("""
            insert into usuario (login, nome, senha_hash, perfil, deve_trocar_senha)
            values (?, 'Concorrência', 'teste', 'ALUNO', false) returning id
            """, Long.class, login);
        long edicao = banco.queryForObject("""
            insert into edicao (ano, data_inicio) values (8999, current_date) returning id
            """, Long.class);
        var tarefas = Executors.newFixedThreadPool(2);
        var sessoes = new ArrayBlockingQueue<Integer>(2);
        var transacoes = new TransactionTemplate(gerenciador);
        transacoes.setTimeout(20);
        try {
            Callable<Boolean> matricular = () -> transacoes.execute(status -> {
                sessoes.add(banco.queryForObject("select pg_backend_pid()", Integer.class));
                return cadastros.matricular(aluno, edicao);
            });
            // O bloqueio mantém as duas transações em andamento antes de permitir a gravação.
            try (Connection bloqueio = fonte.getConnection()) {
                bloqueio.setAutoCommit(false);
                try (var consulta = bloqueio.prepareStatement("select id from usuario where id = ? for update")) {
                    consulta.setLong(1, aluno);
                    consulta.executeQuery().close();
                }
                var primeira = tarefas.submit(matricular);
                var segunda = tarefas.submit(matricular);
                Integer sessao1 = sessoes.poll(10, TimeUnit.SECONDS);
                Integer sessao2 = sessoes.poll(10, TimeUnit.SECONDS);
                assertNotNull(sessao1);
                assertNotNull(sessao2);
                aguardarBloqueios(sessao1, sessao2);
                bloqueio.commit();
                boolean nova1 = primeira.get(10, TimeUnit.SECONDS);
                boolean nova2 = segunda.get(10, TimeUnit.SECONDS);
                assertNotEquals(nova1, nova2, "Uma matrícula deve ser criada e a outra reconhecida como existente");
            }
            long vinculo = banco.queryForObject("""
                select id from participacao_aluno where usuario_id = ? and edicao_id = ?
                """, Long.class, aluno, edicao);
            banco.update("""
                update participacao_aluno set ativo = false, data_saida = current_date where id = ?
                """, vinculo);
            assertFalse(cadastros.matricular(aluno, edicao));
            assertEquals(vinculo, banco.queryForObject("""
                select id from participacao_aluno where usuario_id = ? and edicao_id = ? and ativo and data_saida is null
                """, Long.class, aluno, edicao));
        } finally {
            tarefas.shutdownNow();
            assertTrue(tarefas.awaitTermination(30, TimeUnit.SECONDS));
            banco.update("delete from participacao_aluno where usuario_id = ?", aluno);
            banco.update("delete from usuario where id = ?", aluno);
            banco.update("delete from edicao where id = ?", edicao);
        }
    }

    private void aguardarBloqueios(int sessao1, int sessao2) throws InterruptedException {
        long limite = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (System.nanoTime() < limite) {
            int bloqueadas = banco.queryForObject("""
                select count(*) from pg_stat_activity where pid in (?, ?) and wait_event_type = 'Lock'
                """, Integer.class, sessao1, sessao2);
            if (bloqueadas == 2) {
                return;
            }
            Thread.sleep(20);
        }
        fail("As duas matrículas devem aguardar o bloqueio antes de prosseguir");
    }
}
