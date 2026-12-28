package com.eyram.dev.church_project_spring.business.DTO.response;

import com.eyram.dev.church_project_spring.business.enums.FeePayer;
import com.eyram.dev.church_project_spring.business.enums.ModePaiement;

import java.math.BigDecimal;

/**
 * Répartition d'un paiement messe :
 * - montantFacture / montantNetParoisse : part fixe paroisse (prix messe)
 * - montantFraisPlateforme : part développeur / plateforme
 * - montantFraisAgregeateur : part du prestataire
 * - montantCharge : total débité au fidèle (compte marchand)
 */
public record PaymentFeeBreakdown(
        ModePaiement mode,
        FeePayer feePayer,
        BigDecimal feePercentAgregeateur,
        BigDecimal feePercentPlateforme,
        int fixedFeeAgregeateurXof,
        int fixedFeePlateformeXof,
        int montantFacture,
        int montantFraisAgregeateur,
        int montantFraisPlateforme,
        int montantFrais,
        int montantCharge,
        int montantNetParoisse,
        int montantNetPlateforme
) {
    @com.fasterxml.jackson.annotation.JsonProperty("providerFeesPending")
    public boolean providerFeesPending(){return feePercentAgregeateur==null;}

    /** Ajoute les frais du prestataire au total débité. Les parts paroisse et plateforme ne bougent pas. */
    public PaymentFeeBreakdown withProviderFee(int fee) {
        BigDecimal percent = montantCharge == 0
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(fee).movePointRight(2)
                        .divide(BigDecimal.valueOf(montantCharge), 2, java.math.RoundingMode.HALF_UP);
        return new PaymentFeeBreakdown(mode, feePayer, percent, feePercentPlateforme,
                fixedFeeAgregeateurXof, fixedFeePlateformeXof, montantFacture, fee, montantFraisPlateforme,
                Math.addExact(montantFrais, fee), Math.addExact(montantCharge, fee),
                montantNetParoisse, montantNetPlateforme);
    }

    /** Compat : ancien champ montantNet = net paroisse. */
    public int montantNet() {
        return montantNetParoisse;
    }
}
