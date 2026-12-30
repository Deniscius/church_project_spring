package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.business.config.JwtProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Refuse de démarrer en ligne avec une clé d'essai publiée dans l'historique du dépôt : n'importe qui
 * pourrait s'en servir pour se faire passer pour un administrateur.
 */
@Component
@Profile({"prod", "staging"})
class PublishedKeyGuard {
    private static final Set<String> PUBLISHED = Set.of(
            "c2VjcmV0S2V5c0hvdWxkQmVBdExlYXN0MjU2Qml0c0xvbmc=",
            "dGVzdFNlY3JldEtleUZvckp3dDI1NkJpdHNNb25seQ==",
            "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=");

    PublishedKeyGuard(JwtProperties properties) {
        if (properties.secret() != null && PUBLISHED.contains(properties.secret().strip())) {
            throw new IllegalStateException("JWT_SECRET est une clé d'essai connue de tous. "
                    + "Créez-en une nouvelle (openssl rand -base64 32), puis relancez le service.");
        }
    }
}
