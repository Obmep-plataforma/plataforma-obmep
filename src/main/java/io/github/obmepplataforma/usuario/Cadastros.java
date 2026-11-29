package io.github.obmepplataforma.usuario;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Regras do T03: edições, alunos e monitores (RF02 e RF03). */
@Service
class Cadastros {
    static final String ALUNO = "ALUNO";
    static final String MONITOR = "MONITOR";
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    public record Conta(Long id, String nome, String login, String telefone, boolean ativo, List<Short> anos) {}
    public record EdicaoResumo(Long id, Short ano, LocalDate dataInicio, LocalDate dataFim, boolean ativa, String situacao) {}
    public record RemocaoEdicao(EdicaoResumo edicao, boolean excluir) {}

    private final Usuarios usuarios;
    private final Edicoes edicoes;
    private final Participacoes participacoes;
    private final Vinculos vinculos;
    private final PasswordEncoder encoder;

    Cadastros(Usuarios usuarios, Edicoes edicoes, Participacoes participacoes, Vinculos vinculos, PasswordEncoder encoder) {
        this.usuarios = usuarios;
        this.edicoes = edicoes;
        this.participacoes = participacoes;
        this.vinculos = vinculos;
        this.encoder = encoder;
    }

    @Transactional(readOnly = true)
    List<EdicaoResumo> edicoes() {
        return edicoes.findAllByOrderByAnoDesc().stream().map(Cadastros::resumo).toList();
    }

    @Transactional(readOnly = true)
    List<EdicaoResumo> edicoesParaVinculo() {
        return edicoes.findAllByAtivoTrueOrderByAnoDesc().stream().map(Cadastros::resumo).toList();
    }

    @Transactional(readOnly = true)
    EdicaoResumo consultarEdicao(Long id) {
        return resumo(edicoes.findById(id).orElseThrow(Cadastros::edicaoNaoEncontrada));
    }

    @Transactional(readOnly = true)
    RemocaoEdicao consultarRemocao(Long id) {
        return new RemocaoEdicao(consultarEdicao(id), !possuiVinculos(id));
    }

    @Transactional
    short criarEdicao(String ano, LocalDate inicio, LocalDate fim) {
        short valor = validarEdicao(ano, inicio, fim);
        verificarAnoDisponivel(valor);
        edicoes.save(Edicao.nova(valor, inicio, fim));
        return valor;
    }

    @Transactional
    void editarEdicao(Long id, String ano, LocalDate inicio, LocalDate fim) {
        Edicao edicao = edicoes.buscarParaAlterar(id).orElseThrow(Cadastros::edicaoNaoEncontrada);
        short valor = validarEdicao(ano, inicio, fim);
        if (valor != edicao.ano()) {
            verificarAnoDisponivel(valor);
        }
        edicao.editar(valor, inicio, fim);
    }

    @Transactional
    void removerEdicao(Long id, boolean excluir) {
        // Mantém a decisão da confirmação e serializa a remoção com novos vínculos.
        Edicao edicao = edicoes.buscarParaAlterar(id).orElseThrow(Cadastros::edicaoNaoEncontrada);
        if (excluir) {
            if (possuiVinculos(id)) {
                throw new IllegalArgumentException("A edição possui vínculos e pode ser inativada. Abra a remoção novamente.");
            }
            edicoes.delete(edicao);
        } else {
            edicao.inativar();
        }
    }

    @Transactional
    void reativarEdicao(Long id) {
        edicoes.buscarParaAlterar(id).orElseThrow(Cadastros::edicaoNaoEncontrada).reativar();
    }

    private boolean possuiVinculos(Long id) {
        return participacoes.existsByEdicaoId(id) || vinculos.existsByEdicaoId(id);
    }

    private static EdicaoResumo resumo(Edicao e) {
        return new EdicaoResumo(e.id(), e.ano(), e.dataInicio(), e.dataFim(), e.ativo(), e.situacao());
    }

    private static short validarEdicao(String ano, LocalDate inicio, LocalDate fim) {
        short valor;
        try {
            valor = Short.parseShort(ano == null ? "" : ano.strip());
        } catch (NumberFormatException e) {
            valor = 0;
        }
        if (valor < 2000 || valor > 9999) {
            throw new IllegalArgumentException("Informe o ano com 4 dígitos, por exemplo 2026.");
        }
        if (inicio == null) {
            throw new IllegalArgumentException("Informe a data de início da edição.");
        }
        if (fim != null && fim.isBefore(inicio)) {
            throw new IllegalArgumentException("A data de fim não pode ser anterior à data de início.");
        }
        return valor;
    }

    private void verificarAnoDisponivel(short ano) {
        if (edicoes.existsByAno(ano)) {
            throw new IllegalArgumentException("Já existe uma edição de " + ano + ".");
        }
    }

    @Transactional(readOnly = true)
    List<Conta> contas(String perfil) {
        List<Usuario> lista = usuarios.findAllByPerfilOrderByNomeAsc(perfil);
        Map<Long, List<Short>> anos = anosPorConta(perfil, lista.stream().map(Usuario::id).toList());
        return lista.stream().map(u -> resumo(u, anos)).toList();
    }

    @Transactional(readOnly = true)
    Conta conta(String perfil, Long id) {
        Usuario usuario = buscar(perfil, id);
        return resumo(usuario, anosPorConta(perfil, List.of(usuario.id())));
    }

    /** Cria a conta já ligada à edição escolhida e devolve a senha temporária, que só aparece uma vez. */
    @Transactional
    CredencialTemporaria cadastrar(String perfil, String autor, String nome, String login, String telefone, Long edicaoId) {
        String nomeLimpo = obrigatorio(nome, 150, "o nome");
        String loginLimpo = obrigatorio(login, 80, "o login");
        String telefoneLimpo = opcional(telefone, 20, "o telefone");
        if (usuarios.findByLogin(loginLimpo).isPresent()) {
            throw new IllegalArgumentException("Já existe uma conta com o login " + loginLimpo + ".");
        }
        Edicao edicao = edicaoParaVincular(edicaoId);
        Long autorId = usuarios.findByLogin(autor).map(Usuario::id).orElse(null);
        String senha = SenhaTemporaria.gerar();
        Usuario conta = usuarios.save(Usuario.nova(perfil, loginLimpo, nomeLimpo, telefoneLimpo, encoder.encode(senha), autorId));
        LocalDate hoje = LocalDate.now(FUSO);
        if (ALUNO.equals(perfil)) {
            participacoes.save(Participacao.nova(conta, edicao, hoje));
        } else {
            vinculos.save(VinculoMonitor.novo(conta, edicao, hoje));
        }
        return new CredencialTemporaria(nomeLimpo, loginLimpo, senha);
    }

    @Transactional
    void editar(String perfil, Long id, String nome, String telefone) {
        buscar(perfil, id).editar(obrigatorio(nome, 150, "o nome"), opcional(telefone, 20, "o telefone"));
    }

    @Transactional
    void inativar(String perfil, Long id) {
        buscar(perfil, id).inativar();
    }

    @Transactional
    void reativar(String perfil, Long id) {
        buscar(perfil, id).reativar();
    }

    /** Matricula o aluno na edição. Devolve false quando ele já estava matriculado: a matrícula nunca se repete. */
    @Transactional
    boolean matricular(Long alunoId, Long edicaoId) {
        Usuario aluno = buscarParaVincular(alunoId, ALUNO);
        Edicao edicao = edicaoParaVincular(edicaoId);
        Optional<Participacao> existente = participacoes.findByUsuarioIdAndEdicaoId(aluno.id(), edicao.id());
        if (existente.isPresent()) {
            existente.get().reativar();
            return false;
        }
        participacoes.save(Participacao.nova(aluno, edicao, LocalDate.now(FUSO)));
        return true;
    }

    @Transactional
    boolean vincularMonitor(Long monitorId, Long edicaoId) {
        Usuario monitor = buscarParaVincular(monitorId, MONITOR);
        Edicao edicao = edicaoParaVincular(edicaoId);
        Optional<VinculoMonitor> existente = vinculos.findByUsuarioIdAndEdicaoId(monitor.id(), edicao.id());
        if (existente.isPresent()) {
            existente.get().reativar();
            return false;
        }
        vinculos.save(VinculoMonitor.novo(monitor, edicao, LocalDate.now(FUSO)));
        return true;
    }

    private Usuario buscarParaVincular(Long id, String perfil) {
        // Serializa alterações dos vínculos da conta, inclusive quando o vínculo ainda não existe.
        return usuarios.buscarParaVincular(id, perfil)
            .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
    }

    private Map<Long, List<Short>> anosPorConta(String perfil, List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        if (ALUNO.equals(perfil)) {
            return participacoes.comEdicao(ids).stream().filter(Participacao::ativo)
                .collect(Collectors.groupingBy(p -> p.usuario().id(),
                    Collectors.mapping(p -> p.edicao().ano(), Collectors.toList())));
        }
        return vinculos.comEdicao(ids).stream().filter(VinculoMonitor::ativo)
            .collect(Collectors.groupingBy(v -> v.usuario().id(),
                Collectors.mapping(v -> v.edicao().ano(), Collectors.toList())));
    }

    private static Conta resumo(Usuario u, Map<Long, List<Short>> anos) {
        return new Conta(u.id(), u.nome(), u.login(), u.telefone(), u.ativo(), anos.getOrDefault(u.id(), List.of()));
    }

    /** Só encontra contas do perfil pedido: pela tela de alunos, ninguém altera um monitor. */
    private Usuario buscar(String perfil, Long id) {
        return usuarios.findById(id).filter(u -> u.perfil().equals(perfil))
            .orElseThrow(() -> new IllegalArgumentException("Conta não encontrada."));
    }

    private Edicao edicaoParaVincular(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("Escolha a edição.");
        }
        Edicao edicao = edicoes.buscarParaVincular(id).orElseThrow(Cadastros::edicaoNaoEncontrada);
        if (!edicao.ativo()) {
            throw new IllegalArgumentException("A edição está inativa. Escolha outra edição.");
        }
        return edicao;
    }

    private static IllegalArgumentException edicaoNaoEncontrada() {
        return new IllegalArgumentException("Edição não encontrada.");
    }

    private static String obrigatorio(String valor, int maximo, String campo) {
        String limpo = valor == null ? "" : valor.strip();
        if (limpo.isEmpty()) {
            throw new IllegalArgumentException("Informe " + campo + ".");
        }
        return limite(limpo, maximo, campo);
    }

    private static String opcional(String valor, int maximo, String campo) {
        String limpo = valor == null ? "" : valor.strip();
        return limpo.isEmpty() ? null : limite(limpo, maximo, campo);
    }

    private static String limite(String valor, int maximo, String campo) {
        if (valor.length() > maximo) {
            String nome = Character.toUpperCase(campo.charAt(0)) + campo.substring(1);
            throw new IllegalArgumentException(nome + " pode ter até " + maximo + " caracteres.");
        }
        return valor;
    }
}
