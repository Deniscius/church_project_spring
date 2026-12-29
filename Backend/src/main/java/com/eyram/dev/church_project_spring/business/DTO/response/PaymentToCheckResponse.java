package com.eyram.dev.church_project_spring.business.DTO.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** Paiement en ligne que Missanye n'a pas pu confirmer seul. */
public record PaymentToCheckResponse(
        UUID id,
        boolean subscription,
        String paroisse,
        String codeSuivie,
        String nom,
        String telephone,
        /** Montant demandé à SasPay, hors frais SasPay. */
        int montantAttendu,
        /** Montant annoncé par SasPay, absent si SasPay n'a pas répondu. */
        BigDecimal montantRecu,
        String referenceSaspay,
        LocalDateTime date
) {
}
