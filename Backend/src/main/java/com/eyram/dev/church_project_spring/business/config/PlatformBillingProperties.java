package com.eyram.dev.church_project_spring.business.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

@Getter
@Setter
@ConfigurationProperties(prefix = "platform")
public class PlatformBillingProperties {

    /**
     * Part plateforme proportionnelle au prix de la messe, payée en plus par le fidèle.
     * Ex. 5.00 = 5 % ; 0 = aucune.
     */
    private BigDecimal commissionPercent = BigDecimal.ZERO;

    /** Part plateforme fixe (XOF), une fois par demande payée en ligne, quel que soit le nombre de messes. */
    private int commissionFixedXof = 150;

    /**
     * Tolérance après l'échéance : la paroisse reste opérationnelle mais son
     * abonnement est marqué expiré, le temps qu'elle règle le renouvellement.
     * Passé ce délai, l'accès est coupé.
     */
    private int subscriptionGraceDays = 7;

    /** Fenêtre d'alerte « échéance proche » présentée au comptable. */
    private int subscriptionWarningDays = 15;

    /** Passage quotidien qui fait tomber les échéances. Lu par {@code SubscriptionExpiryJob}. */
    private String subscriptionSweepCron = "0 15 2 * * *";
}
