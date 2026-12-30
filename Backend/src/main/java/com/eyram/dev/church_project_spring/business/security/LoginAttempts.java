package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.business.utils.exception.TooManyAttemptsException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Limite les essais de mot de passe par compte. Chaque endroit a ses propres essais, et les endroits inconnus
 * ont en plus un total commun : un inconnu ne peut ni essayer sans fin en changeant d'adresse, ni bloquer
 * volontairement une personne sur l'appareil qu'elle utilise déjà.
 * Un identifiant inconnu est compté de la même façon : la réponse ne révèle pas quels comptes existent.
 */
@Component
@RequiredArgsConstructor
public class LoginAttempts {
    static final int MAX = 10;
    static final int MAX_STRANGERS = 30;
    private static final Duration WINDOW = Duration.ofMinutes(15);

    private final LoginOrigin origins;
    private final Cache<String, Account> attempts =
            Caffeine.newBuilder().expireAfterWrite(WINDOW).maximumSize(20_000).build();

    private static final class Account {
        private final Map<String, Integer> byOrigin = new HashMap<>();
        private int strangers;
    }

    /** À appeler avant de vérifier le mot de passe : des essais simultanés ne dépassent pas la limite. */
    public void begin(String username) {
        String name = key(username);
        LoginOrigin.Origin origin = origins.current(name);
        Account account = attempts.get(name, k -> new Account());
        synchronized (account) {
            int mine = account.byOrigin.getOrDefault(origin.id(), 0);
            if (mine >= MAX || !origin.known() && account.strangers >= MAX_STRANGERS) {
                throw new TooManyAttemptsException(
                        "Trop d'essais pour ce compte. Réessayez dans 15 minutes, ou choisissez un nouveau mot de passe.");
            }
            account.byOrigin.put(origin.id(), mine + 1);
            if (!origin.known()) account.strangers++;
        }
    }

    /** Connexion réussie : cet endroit repart de zéro et l'appareil est reconnu la prochaine fois. */
    public void succeeded(String username) {
        String name = key(username);
        LoginOrigin.Origin origin = origins.current(name);
        Account account = attempts.getIfPresent(name);
        if (account != null) {
            synchronized (account) {
                Integer mine = account.byOrigin.remove(origin.id());
                if (mine != null && !origin.known()) account.strangers -= mine;
            }
        }
        origins.remember(name);
    }

    /** Mot de passe changé : tous les essais sont oubliés. */
    public void clear(String username) {
        attempts.invalidate(key(username));
    }

    private static String key(String username) {
        return username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
    }
}
