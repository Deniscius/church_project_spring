package com.eyram.dev.church_project_spring.business.DTO.response;

import java.math.BigDecimal;
import java.util.List;

public record DemandeParoisseStatsResponse(
        long total,
        long enAttente,
        long validees,
        BigDecimal volumeMontant,
        List<DemandeResponse> recentes,
        /** Demandes non payées dont la 1ère célébration est dans les 3 jours. */
        long impayeesProchesCelebration,
        /** Aperçu borné aux 5 demandes les plus urgentes ; total dans impayeesProchesCelebration. */
        List<DemandeResponse> impayeesProches,
        /** Taille de la liste « À traiter » : réponses attendues et messes proches impayées. */
        long aTraiter
) {
}
