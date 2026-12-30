package com.eyram.dev.church_project_spring.business.config;

import java.nio.charset.StandardCharsets;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * BCrypt n'utilise au maximum que 72 octets du mot de passe.
 * Cette variante refuse explicitement les encodages trop longs afin d'éviter
 * une troncature ambiguë ou une erreur interne selon l'opération appelée.
 */
public final class SafeBCryptPasswordEncoder implements PasswordEncoder {

    static final int MAX_PASSWORD_BYTES = 72;
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();

    @Override
    public String encode(CharSequence rawPassword) {
        requireSupportedLength(rawPassword);
        return bcrypt.encode(rawPassword);
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        if (isTooLong(rawPassword)) {
            return false;
        }
        return bcrypt.matches(rawPassword, encodedPassword);
    }

    @Override
    public boolean upgradeEncoding(String encodedPassword) {
        return bcrypt.upgradeEncoding(encodedPassword);
    }

    private static void requireSupportedLength(CharSequence rawPassword) {
        if (isTooLong(rawPassword)) {
            throw new IllegalArgumentException(
                    "Le mot de passe ne doit pas dépasser 72 octets encodés en UTF-8"
            );
        }
    }

    private static boolean isTooLong(CharSequence rawPassword) {
        return rawPassword != null
                && rawPassword.toString().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
    }
}
