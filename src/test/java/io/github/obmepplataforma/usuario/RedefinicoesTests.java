package io.github.obmepplataforma.usuario;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class RedefinicoesTests {
    @Autowired Redefinicoes senhas;
    @Autowired JdbcTemplate banco;
    @Autowired PasswordEncoder encoder;
    final LocalDate hoje = Edicao.hoje();
    final String monitor = "monitor-" + UUID.randomUUID();
    long alunoId;
    long monitorId;
    long edicao;

    @BeforeEach
    void preparar() {
        monitorId = conta(monitor, "MONITOR");
        alunoId = conta("aluno-" + UUID.randomUUID(), "ALUNO");
        edicao = banco.queryForObject("insert into edicao (ano, data_inicio, data_fim) values (?, ?, ?) returning id",
            Long.class, ThreadLocalRandom.current().nextInt(9000, 9900), hoje, hoje);
        banco.update("insert into participacao_aluno (usuario_id, edicao_id, data_entrada, data_saida) values (?, ?, ?, ?)",
            alunoId, edicao, hoje, hoje);
        banco.update("insert into vinculo_monitor (usuario_id, edicao_id, data_inicio, data_fim) values (?, ?, ?, ?)",
            monitorId, edicao, hoje, hoje);
    }

    long conta(String login, String perfil) {
        return banco.queryForObject("""
            insert into usuario (nome, login, perfil, senha_hash, deve_trocar_senha)
            values (?, ?, ?, 'hash-anterior', false) returning id
            """, Long.class, login, login, perfil);
    }

    @Test
    void monitorRedefineNoPrimeiroEUltimoDiaDoVinculo() {
        assertTrue(senhas.permitida(monitor, "ALUNO", alunoId));
        var primeira = senhas.redefinir(monitor, "ALUNO", alunoId);
        var segunda = senhas.redefinir(monitor, "ALUNO", alunoId);
        String hash = banco.queryForObject("select senha_hash from usuario where id = ? and deve_trocar_senha",
            String.class, alunoId);
        assertTrue(encoder.matches(segunda.senhaTemporaria(), hash));
        assertFalse(encoder.matches(primeira.senhaTemporaria(), hash));
    }

    @ParameterizedTest
    @ValueSource(strings = {"outra edição", "edição encerrada", "edição futura", "edição inativa",
        "vínculo encerrado", "vínculo futuro", "vínculo inativo", "matrícula encerrada", "matrícula futura",
        "matrícula inativa", "aluno inativo", "monitor inativo", "monitor com senha temporária"})
    void recusaForaDoEscopoMesmoAposExibirOBotao(String caso) {
        assertTrue(senhas.permitida(monitor, "ALUNO", alunoId));
        switch (caso) {
            case "outra edição" -> {
                long outra = banco.queryForObject("insert into edicao (ano, data_inicio) values (9999, ?) returning id",
                    Long.class, hoje);
                banco.update("update vinculo_monitor set edicao_id = ? where usuario_id = ?", outra, monitorId);
            }
            case "edição encerrada" -> banco.update("update edicao set data_inicio = ?, data_fim = ? where id = ?", hoje.minusDays(2), hoje.minusDays(1), edicao);
            case "edição futura" -> banco.update("update edicao set data_inicio = ?, data_fim = null where id = ?", hoje.plusDays(1), edicao);
            case "edição inativa" -> banco.update("update edicao set ativo = false where id = ?", edicao);
            case "vínculo encerrado" -> banco.update("update vinculo_monitor set data_inicio = ?, data_fim = ? where usuario_id = ?", hoje.minusDays(2), hoje.minusDays(1), monitorId);
            case "vínculo futuro" -> banco.update("update vinculo_monitor set data_inicio = ?, data_fim = null where usuario_id = ?", hoje.plusDays(1), monitorId);
            case "vínculo inativo" -> banco.update("update vinculo_monitor set ativo = false where usuario_id = ?", monitorId);
            case "matrícula encerrada" -> banco.update("update participacao_aluno set data_entrada = ?, data_saida = ? where usuario_id = ?", hoje.minusDays(2), hoje.minusDays(1), alunoId);
            case "matrícula futura" -> banco.update("update participacao_aluno set data_entrada = ?, data_saida = null where usuario_id = ?", hoje.plusDays(1), alunoId);
            case "matrícula inativa" -> banco.update("update participacao_aluno set ativo = false where usuario_id = ?", alunoId);
            case "aluno inativo" -> banco.update("update usuario set ativo = false where id = ?", alunoId);
            case "monitor inativo" -> banco.update("update usuario set ativo = false where id = ?", monitorId);
            case "monitor com senha temporária" -> banco.update("update usuario set deve_trocar_senha = true where id = ?", monitorId);
            default -> throw new AssertionError(caso);
        }
        assertFalse(senhas.permitida(monitor, "ALUNO", alunoId));
        assertThrows(AccessDeniedException.class, () -> senhas.redefinir(monitor, "ALUNO", alunoId));
        assertEquals("hash-anterior", banco.queryForObject("select senha_hash from usuario where id = ? and not deve_trocar_senha",
            String.class, alunoId));
    }
}
