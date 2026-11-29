package io.github.obmepplataforma.usuario;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class Redefinicoes {
    // O mesmo predicado controla o botão e a gravação, inclusive se um vínculo mudar entre eles.
    private static final String PERMISSAO = """
        alvo.id = :id and alvo.ativo and alvo.perfil = :perfil and alvo.perfil in ('ALUNO', 'MONITOR')
        and exists (
            select 1 from usuario autor
            where autor.login = :autor and autor.ativo and not autor.deve_trocar_senha
              and (autor.perfil = 'PROFESSOR' or (
                  autor.perfil = 'MONITOR' and alvo.perfil = 'ALUNO' and exists (
                      select 1 from vinculo_monitor v
                      join participacao_aluno p on p.edicao_id = v.edicao_id
                      join edicao e on e.id = v.edicao_id
                      where v.usuario_id = autor.id and p.usuario_id = alvo.id
                        and e.ativo and e.data_inicio <= :hoje and (e.data_fim is null or e.data_fim >= :hoje)
                        and v.ativo and v.data_inicio <= :hoje and (v.data_fim is null or v.data_fim >= :hoje)
                        and p.ativo and p.data_entrada <= :hoje and (p.data_saida is null or p.data_saida >= :hoje)
                  )
              ))
        )
        """;

    private final JdbcClient banco;
    private final PasswordEncoder encoder;
    private final ApplicationEventPublisher eventos;

    Redefinicoes(JdbcClient banco, PasswordEncoder encoder, ApplicationEventPublisher eventos) {
        this.banco = banco;
        this.encoder = encoder;
        this.eventos = eventos;
    }

    boolean permitida(String autor, String perfil, long id) {
        return paraConta("select exists (select 1 from usuario alvo where " + PERMISSAO + ")", autor, perfil, id)
            .query(Boolean.class).single();
    }

    @Transactional
    CredencialTemporaria redefinir(String autor, String perfil, long id) {
        String senha = SenhaTemporaria.gerar();
        String sql = """
            update usuario alvo set senha_hash = :hash, deve_trocar_senha = true, atualizado_em = current_timestamp
            where
            """ + PERMISSAO + " returning alvo.nome, alvo.login";
        var credencial = paraConta(sql, autor, perfil, id).param("hash", encoder.encode(senha))
            .query((rs, linha) -> new CredencialTemporaria(rs.getString("nome"), rs.getString("login"), senha))
            .optional().orElseThrow(() -> new AccessDeniedException("Redefinição não permitida para esta conta."));
        eventos.publishEvent(new Sessoes.SenhaRedefinida(credencial.login()));
        return credencial;
    }

    private JdbcClient.StatementSpec paraConta(String sql, String autor, String perfil, long id) {
        return banco.sql(sql).param("autor", autor).param("perfil", perfil).param("id", id).param("hoje", Edicao.hoje());
    }
}
