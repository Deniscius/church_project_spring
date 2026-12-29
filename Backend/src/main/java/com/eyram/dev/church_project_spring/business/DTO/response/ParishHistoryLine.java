package com.eyram.dev.church_project_spring.business.DTO.response;

import java.time.LocalDateTime;
import java.util.UUID;

/** Une ligne de l'historique. auteur est vide quand personne n'était connecté (paiement en ligne, tâche automatique). */
public record ParishHistoryLine(
        UUID publicId,
        String action,
        LocalDateTime date,
        String auteur,
        UUID element,
        String membre,
        Long montant,
        Long ancienMontant
) {
}
