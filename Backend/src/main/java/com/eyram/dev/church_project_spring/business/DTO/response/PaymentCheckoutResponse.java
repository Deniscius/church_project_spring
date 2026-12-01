package com.eyram.dev.church_project_spring.business.DTO.response;

import com.eyram.dev.church_project_spring.business.enums.ModePaiement;
import com.eyram.dev.church_project_spring.business.enums.StatutPaiementEnum;

import java.math.BigDecimal;

public record PaymentCheckoutResponse(
        String codeSuivie,
        StatutPaiementEnum statutPaiement,
        ModePaiement modePaiement,
        boolean onlinePaymentRequired,
        String paymentUrl,
        String providerTransactionId,
        int montantFacture,
        int montantFraisAgregeateur,
        int montantFraisPlateforme,
        int montantFrais,
        int montantCharge,
        int montantNetParoisse,
        int montantNetPlateforme,
        BigDecimal feePercentAgregeateur,
        BigDecimal feePercentPlateforme,
        String feePayer,
        String message
) {
    @com.fasterxml.jackson.annotation.JsonProperty("providerFeesPending")
    public boolean providerFeesPending(){return feePercentAgregeateur==null;}

}
