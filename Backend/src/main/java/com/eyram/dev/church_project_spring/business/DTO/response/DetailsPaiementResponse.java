package com.eyram.dev.church_project_spring.business.DTO.response;

import com.eyram.dev.church_project_spring.business.enums.ModePaiement;
import com.eyram.dev.church_project_spring.business.enums.StatutPaiementEnum;

import java.time.LocalDateTime;
import java.util.UUID;

public record DetailsPaiementResponse(
        UUID publicId,
        LocalDateTime dateDetailsPaiement,
        Integer montant,
        Integer montantFrais,
        Integer montantFraisAgregeateur,
        Integer montantFraisPlateforme,
        Integer montantCharge,
        Integer montantNet,
        String provider,
        String paymentUrl,
        String idTransaction,
        StatutPaiementEnum statutPaiement,
        ModePaiement modePaiement,
        String numero,
        String encaisseurNom,
        UUID encaisseurUserPublicId,
        UUID typePaiementPublicId,
        String typePaiementLibelle,
        UUID facturePublicId,
        String refFacture,
        java.math.BigDecimal providerCharged,
        java.math.BigDecimal providerNet,
        java.math.BigDecimal providerFee
) {
}
