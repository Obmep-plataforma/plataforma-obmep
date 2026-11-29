package io.github.obmepplataforma.material;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
class CatalogoMateriais {
    enum Formato { LINK, ARQUIVO }
    record Publicacao(String titulo, String descricao, List<Long> temas, Formato formato, String url) {}
    record Material(long id, String titulo, String descricao, String url, boolean ativo, List<String> temas,
                    boolean estudado) {}
    record Tema(Long id, String nome) {}
    record Download(Path arquivo, String nome) {}
    private record Arquivo(String chave, String nome) {}

    private final JdbcClient banco;
    private final PdfsMateriais pdfs;

    CatalogoMateriais(JdbcClient banco, PdfsMateriais pdfs) {
        this.banco = banco;
        this.pdfs = pdfs;
    }

    List<Material> listar(boolean gestao, Long tema, String login) {
        return banco.sql("""
            SELECT m.id, m.titulo, m.descricao, m.url, m.ativo, ARRAY(
                SELECT t.nome FROM material_tema mt JOIN tema t ON t.id = mt.tema_id
                WHERE mt.material_id = m.id ORDER BY t.nome, t.id
            ) AS temas, EXISTS (
                SELECT 1 FROM material_estudado me JOIN usuario u ON u.id = me.usuario_id
                WHERE me.material_id = m.id AND u.login = :login
                  AND u.ativo AND NOT u.deve_trocar_senha AND u.perfil = 'ALUNO'
            ) AS estudado
            FROM material m
            WHERE (:gestao OR m.ativo)
              AND (CAST(:tema AS bigint) IS NULL OR EXISTS (
                  SELECT 1 FROM material_tema mt WHERE mt.material_id = m.id AND mt.tema_id = :tema
              ))
            ORDER BY m.criado_em DESC, m.id DESC
            """).param("gestao", gestao).param("tema", tema).param("login", login)
            .query((linha, numero) -> new Material(linha.getLong("id"), linha.getString("titulo"),
                linha.getString("descricao"), linha.getString("url"), linha.getBoolean("ativo"),
                List.of((String[]) linha.getArray("temas").getArray()), linha.getBoolean("estudado")))
            .list();
    }

    List<Tema> temasParaPublicacao() {
        return banco.sql("SELECT id, nome FROM tema WHERE ativo ORDER BY nome, id").query(Tema.class).list();
    }

    List<Tema> temasParaFiltro() {
        return banco.sql("""
            SELECT t.id, t.nome FROM tema t WHERE EXISTS (
                SELECT 1 FROM material_tema mt JOIN material m ON m.id = mt.material_id
                WHERE mt.tema_id = t.id AND m.ativo
            )
            ORDER BY t.nome, t.id
            """).query(Tema.class).list();
    }

    @Transactional
    public boolean definirEstudado(long id, String login, boolean estudado) {
        long aluno = banco.sql("""
            SELECT id FROM usuario WHERE login = :login AND ativo AND NOT deve_trocar_senha
              AND perfil = 'ALUNO' FOR SHARE
            """).param("login", login).query(Long.class).optional()
            .orElseThrow(() -> new AccessDeniedException("Esta conta não pode alterar a marcação de materiais."));
        boolean disponivel = banco.sql("SELECT id FROM material WHERE id = :id AND ativo FOR SHARE")
            .param("id", id).query(Long.class).optional().isPresent();
        if (!disponivel) {
            return false;
        }
        String comando = estudado ? """
            INSERT INTO material_estudado (usuario_id, material_id) VALUES (:aluno, :material)
            ON CONFLICT (usuario_id, material_id) DO NOTHING
            """ : """
            DELETE FROM material_estudado WHERE usuario_id = :aluno AND material_id = :material
            """;
        banco.sql(comando).param("aluno", aluno).param("material", id).update();
        return true;
    }

    @Transactional
    public long publicar(Publicacao dados, MultipartFile pdf, String login) {
        long autor = autorAtivo(login);
        String titulo = texto(dados.titulo(), 150, "Informe um título de até 150 caracteres.", true);
        String descricao = texto(dados.descricao(), 1000, "Use até 1.000 caracteres na descrição.", false);
        List<Long> temas = validarTemas(dados.temas());
        Formato formato = dados.formato();
        if (formato == null) {
            throw new IllegalArgumentException("Escolha o formato do material.");
        }
        String url = null;
        Long arquivo = null;
        if (formato == Formato.LINK) {
            if (pdf != null && !pdf.isEmpty()) {
                throw new IllegalArgumentException("Escolha o formato PDF para enviar um arquivo.");
            }
            url = validarUrl(dados.url());
        } else {
            if (dados.url() != null && !dados.url().isBlank()) {
                throw new IllegalArgumentException("Deixe o endereço do link em branco ao publicar um PDF.");
            }
            arquivo = registrarArquivo(pdfs.gravar(pdf));
        }

        long id = banco.sql("""
            INSERT INTO material (tipo, titulo, descricao, url, arquivo_id, criado_por_id, atualizado_por_id)
            VALUES (:tipo, :titulo, :descricao, :url, :arquivo, :autor, :autor) RETURNING id
            """).param("tipo", formato.name()).param("titulo", titulo).param("descricao", descricao)
            .param("url", url).param("arquivo", arquivo).param("autor", autor)
            .query(Long.class).single();
        for (Long tema : temas) {
            banco.sql("INSERT INTO material_tema (material_id, tema_id) VALUES (:material, :tema)")
                .param("material", id).param("tema", tema).update();
        }
        return id;
    }

    Optional<Download> download(long id, boolean gestao) {
        return banco.sql("""
            SELECT a.chave_armazenamento, a.nome_original
            FROM material m JOIN arquivo a ON a.id = m.arquivo_id
            WHERE m.id = :id AND (:gestao OR m.ativo)
            """).param("id", id).param("gestao", gestao)
            .query((linha, numero) -> new Arquivo(linha.getString("chave_armazenamento"), linha.getString("nome_original")))
            .optional().flatMap(arquivo -> pdfs.localizar(arquivo.chave()).map(caminho -> new Download(caminho, arquivo.nome())));
    }

    private long registrarArquivo(PdfsMateriais.Pdf pdf) {
        return banco.sql("""
            INSERT INTO arquivo (chave_armazenamento, nome_original, tipo_mime, tamanho_bytes)
            VALUES (:chave, :nome, 'application/pdf', :tamanho) RETURNING id
            """).param("chave", pdf.chave()).param("nome", pdf.nome()).param("tamanho", pdf.tamanho())
            .query(Long.class).single();
    }

    @Transactional
    public boolean definirAtivo(long id, boolean ativo, String login) {
        long autor = autorAtivo(login);
        return banco.sql("""
            UPDATE material SET ativo = :ativo, atualizado_por_id = :autor, atualizado_em = CURRENT_TIMESTAMP
            WHERE id = :id
            """).param("id", id).param("ativo", ativo).param("autor", autor).update() == 1;
    }

    private long autorAtivo(String login) {
        return banco.sql("""
            SELECT id FROM usuario WHERE login = :login AND ativo AND NOT deve_trocar_senha
              AND perfil IN ('MONITOR', 'PROFESSOR')
            """).param("login", login).query(Long.class).optional()
            .orElseThrow(() -> new AccessDeniedException("Esta conta não pode gerenciar materiais."));
    }

    private List<Long> validarTemas(List<Long> temas) {
        if (temas == null || temas.isEmpty() || temas.stream().anyMatch(id -> id == null)) {
            throw new IllegalArgumentException("Escolha pelo menos um tema ativo.");
        }
        List<Long> ids = temas.stream().distinct().toList();
        var ativos = banco.sql("SELECT id FROM tema WHERE ativo AND id IN (:ids) ORDER BY id FOR SHARE")
            .param("ids", ids).query(Long.class).list();
        if (ativos.size() != ids.size()) {
            throw new IllegalArgumentException("Escolha somente temas ativos.");
        }
        return ids;
    }

    private String validarUrl(String valor) {
        String mensagem = "Informe um endereço completo que comece com https:// ou http://.";
        String url = texto(valor, 2048, mensagem, true);
        try {
            URI endereco = new URI(url);
            String ascii = endereco.toASCIIString();
            if (endereco.getHost() != null && endereco.getUserInfo() == null && ascii.length() <= 2048
                && ("https".equalsIgnoreCase(endereco.getScheme()) || "http".equalsIgnoreCase(endereco.getScheme()))) {
                return ascii;
            }
        } catch (URISyntaxException erro) {
            throw new IllegalArgumentException(mensagem, erro);
        }
        throw new IllegalArgumentException(mensagem);
    }

    private String texto(String valor, int limite, String mensagem, boolean obrigatorio) {
        String texto = valor == null ? "" : valor.strip();
        if (texto.length() > limite || (obrigatorio && texto.isEmpty())) {
            throw new IllegalArgumentException(mensagem);
        }
        return texto.isEmpty() ? null : texto;
    }
}
