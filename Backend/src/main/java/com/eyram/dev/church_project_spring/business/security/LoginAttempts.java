package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.business.utils.exception.TooManyAttemptsException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

/**
 * Limite les essais de mot de passe par compte, quelle que soit l'adresse d'où ils viennent.
 * Un identifiant inconnu est compté de la même façon : la réponse ne révèle pas quels comptes existent.
 */
@Component
public class LoginAttempts {
    static final int MAX = 10;
    private static final Duration WINDOW = Duration.ofMinutes(15);

    private final Cache<String, AtomicInteger> attempts =
            Caffeine.newBuilder().expireAfterWrite(WINDOW).maximumSize(20_000).build();

    /** À appeler avant de vérifier le mot de passe : des essais simultanés ne dépassent pas la limite. */
    public void begin(String username) {
        if (attempts.get(key(username), k -> new AtomicInteger()).incrementAndGet() > MAX) {
            throw new TooManyAttemptsException(
                    "Trop d'essais pour ce compte. Réessayez dans 15 minutes, ou choisissez un nouveau mot de passe.");
        }
    }

    /** Connexion réussie ou mot de passe changé. */
    public void clear(String username) {
        attempts.invalidate(key(username));
    }

    private static String key(String username) {
        return username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
    }
}
