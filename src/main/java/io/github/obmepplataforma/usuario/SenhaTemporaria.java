package io.github.obmepplataforma.usuario;

import java.security.SecureRandom;
import java.util.Base64;

/** Gera a senha do primeiro acesso. A equipe entrega pessoalmente e o sistema exige a troca. */
final class SenhaTemporaria {
    private static final SecureRandom SORTEIO = new SecureRandom();

    private SenhaTemporaria() {}

    static String gerar() {
        byte[] bytes = new byte[18];
        SORTEIO.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
