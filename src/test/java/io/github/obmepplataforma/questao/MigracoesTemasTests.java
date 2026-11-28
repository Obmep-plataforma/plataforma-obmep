package io.github.obmepplataforma.questao;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** Executa os SQL originais em schemas exclusivos, preservando os dados da aplicação. */
@SpringBootTest
class MigracoesTemasTests {
    @Autowired DataSource fonte;
    @Autowired JdbcTemplate banco;
    @TempDir Path diretorio;

    @Test
    void bancoNovoAplicaV1V2V3EUsaTimestampComFuso() throws IOException {
        String schema = novoSchema();
        copiarOriginal("V1__criar_usuario.sql");
        copiarOriginal("V2__criar_tema.sql");
        copiarOriginal("V3__criar_edicao_e_vinculos.sql");
        try {
            migrador(schema, false).migrate();
            assertEquals(List.of("1", "2", "3"), versoes(schema));
            assertEquals("timestamp with time zone", banco.queryForObject("""
                SELECT data_type FROM information_schema.columns
                WHERE table_schema = ? AND table_name = 'tema' AND column_name = 'criado_em'
                """, String.class, schema));
            migrador(schema, false).validate();
        } finally {
            removerSchema(schema);
        }
    }

    @Test
    void bancoComV3RecebeV2ForaDeOrdemSemPerderUsuario() throws Exception {
        String schema = novoSchema();
        // Reproduz a main de T03: os mesmos V1 e V3, sem incluir o V2 de T05.
        copiarOriginal("V1__criar_usuario.sql");
        copiarOriginal("V3__criar_edicao_e_vinculos.sql");
        try {
            migrador(schema, false).migrate();
            banco.update("INSERT INTO " + schema + ".usuario (nome, login, senha_hash, perfil) VALUES ('Preservado', 'migracao-teste', 'hash-teste', 'ALUNO')");
            assertEquals(List.of("1", "3"), versoes(schema));

            // Sem a autorização pontual, Flyway detecta a V2 pendente abaixo da V3.
            copiarOriginal("V2__criar_tema.sql");
            assertFalse(migrador(schema, false).validateWithResult().validationSuccessful);
            migrador(schema, true).migrate();
            assertEquals(List.of("1", "3", "2"), versoes(schema));
            assertEquals("Preservado", banco.queryForObject("SELECT nome FROM " + schema + ".usuario WHERE login = 'migracao-teste'", String.class));
            migrador(schema, false).validate();
        } finally {
            removerSchema(schema);
        }
    }

    private Flyway migrador(String schema, boolean foraDeOrdem) {
        // Cada cenário executa apenas as migrações originais relevantes para T05.
        String local = "filesystem:" + diretorio.toAbsolutePath().toString().replace('\\', '/');
        return Flyway.configure().dataSource(fonte).schemas(schema).defaultSchema(schema)
            .locations(local).outOfOrder(foraDeOrdem).load();
    }

    private List<String> versoes(String schema) {
        return banco.queryForList("SELECT version FROM " + schema + ".flyway_schema_history WHERE success AND version IS NOT NULL ORDER BY installed_rank", String.class);
    }

    private void copiarOriginal(String nome) throws IOException {
        try (var entrada = getClass().getResourceAsStream("/db/migration/" + nome)) {
            if (entrada == null) throw new IOException("Migração não encontrada: " + nome);
            Files.copy(entrada, diretorio.resolve(nome));
        }
    }

    private String novoSchema() { return "t05_teste_" + UUID.randomUUID().toString().replace("-", ""); }

    private void removerSchema(String schema) {
        // Nome gerado pelo próprio teste; nunca recebe schema informado pelo usuário.
        if (!schema.matches("t05_teste_[a-f0-9]{32}")) throw new IllegalArgumentException("Schema de teste inválido");
        banco.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
    }
}
