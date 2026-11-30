package io.github.obmepplataforma.usuario;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.*;
import org.springframework.security.authentication.AccountStatusUserDetailsChecker;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.session.HttpSessionEventPublisher;

@Configuration
class Seguranca {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    HttpSessionEventPublisher eventosDeSessao() {
        return new HttpSessionEventPublisher();
    }

    @Bean
    @ConditionalOnWebApplication
    DaoAuthenticationProvider autenticacao(Contas contas, PasswordEncoder encoder) {
        var autenticacao = new DaoAuthenticationProvider(contas);
        autenticacao.setPasswordEncoder(encoder);
        // Verifica a senha antes de informar a situação da conta.
        autenticacao.setPreAuthenticationChecks(usuario -> {});
        autenticacao.setPostAuthenticationChecks(new AccountStatusUserDetailsChecker());
        return autenticacao;
    }

    @Bean
    @ConditionalOnWebApplication
    SecurityFilterChain acesso(HttpSecurity http, Contas contas, Sessoes sessoes) throws Exception {
        return http.authorizeHttpRequests(rotas -> rotas
                .requestMatchers("/login", "/css/acesso.css", "/css/plano-semanal.css", "/error").permitAll()
                .requestMatchers("/css/aparencia.css", "/js/aparencia.js").permitAll()
                .requestMatchers("/js/acesso.js").permitAll()
                .requestMatchers("/trocar-senha").hasAuthority(Contas.PRIMEIRO_ACESSO)
                .requestMatchers("/estudo/**").hasRole("ALUNO")
                .requestMatchers("/simulados", "/simulados/**").hasRole("ALUNO")
                .requestMatchers("/temas", "/temas/**").hasAnyRole("MONITOR", "PROFESSOR")
                .requestMatchers("/questoes", "/questoes/**").hasAnyRole("MONITOR", "PROFESSOR")
                .requestMatchers("/gestao/monitores/**", "/gestao/edicoes/**").hasRole("PROFESSOR")
                .requestMatchers("/gestao/**").hasAnyRole("MONITOR", "PROFESSOR")
                .anyRequest().hasAnyRole("ALUNO", "MONITOR", "PROFESSOR"))
            .sessionManagement(config -> config.maximumSessions(-1).sessionRegistry(sessoes).expiredUrl("/login"))
            .formLogin(form -> form.loginPage("/login")
                .failureHandler((req, res, erro) -> res.sendRedirect(req.getContextPath()
                    + (erro instanceof DisabledException ? "/login?conta-inativa" : "/login?erro")))
                .successHandler((req, res, auth) -> {
                    contas.registrarLogin(auth.getName());
                    res.sendRedirect(req.getContextPath() + (primeiroAcesso(auth) ? "/trocar-senha" : "/"));
                }))
            .exceptionHandling(erros -> erros.accessDeniedHandler((req, res, ex) -> {
                if (req.getUserPrincipal() instanceof Authentication auth && primeiroAcesso(auth) && req.getMethod().equals("GET")) {
                    res.sendRedirect(req.getContextPath() + "/trocar-senha");
                } else {
                    res.sendError(403);
                }
            }))
            .logout(sair -> sair.logoutSuccessUrl("/login?saiu"))
            .build();
    }

    private boolean primeiroAcesso(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(a -> Contas.PRIMEIRO_ACESSO.equals(a.getAuthority()));
    }
}
