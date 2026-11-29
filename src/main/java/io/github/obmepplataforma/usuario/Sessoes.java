package io.github.obmepplataforma.usuario;

import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
class Sessoes extends SessionRegistryImpl {
    record SenhaRedefinida(String login) {}

    @TransactionalEventListener
    public void encerrarSessoesAnteriores(SenhaRedefinida evento) {
        for (Object principal : getAllPrincipals()) {
            if (principal instanceof UserDetails conta && conta.getUsername().equals(evento.login())) {
                getAllSessions(principal, false).forEach(sessao -> sessao.expireNow());
            }
        }
    }
}
