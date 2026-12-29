package com.eyram.dev.church_project_spring.business.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Limites de débit sur les endpoints publics (anti-abus / montée en charge).
 * Au Togo, beaucoup d'abonnés mobiles sortent par la même adresse IP, comme tous ceux qui utilisent
 * le wifi de la paroisse : une limite calculée pour une seule personne bloquerait une assemblée.
 */
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(
        @DefaultValue("true") boolean enabled,
        /** Requêtes / minute par IP sur les routes publiques sensibles. */
        @DefaultValue("300") int publicPerMinute,
        /** Création de demandes / minute par IP. */
        @DefaultValue("60") int demandeCreatePerMinute,
        /** Connexion / OTP / forgot-password / suivi téléphone / minute par IP. */
        @DefaultValue("8") int authSensitivePerMinute,
        /** Webhooks SasPay / minute par IP. */
        @DefaultValue("120") int webhookPerMinute,
        /** Lecture publique par code (demande / facture / PDF) / minute par IP. */
        @DefaultValue("120") int codeLookupPerMinute,
        /** Lancer ou vérifier un paiement / minute par IP. */
        @DefaultValue("60") int paymentPerMinute,
        /** Codes de suivi inconnus / minute par IP : au-delà, quelqu'un les devine au hasard. */
        @DefaultValue("10") int unknownCodePerMinute
) {
}
