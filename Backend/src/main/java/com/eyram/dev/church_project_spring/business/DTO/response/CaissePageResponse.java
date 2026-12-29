package com.eyram.dev.church_project_spring.business.DTO.response;

import com.eyram.dev.church_project_spring.shared.PageResponse;

/** Une page de la caisse locale ; {@code nombre} compte tous les encaissements, recherche ignorée. */
public record CaissePageResponse(
        int total,
        int totalDuJour,
        int totalDuMois,
        int nombre,
        PageResponse<CaisseEncaissementResponse> encaissements
) {
}
