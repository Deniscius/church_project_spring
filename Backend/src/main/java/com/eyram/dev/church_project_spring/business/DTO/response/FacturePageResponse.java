package com.eyram.dev.church_project_spring.business.DTO.response;

import com.eyram.dev.church_project_spring.shared.PageResponse;

/** Une page de factures et les deux totaux de la paroisse, calculés sur toutes ses factures. */
public record FacturePageResponse(
        PageResponse<FactureResponse> factures,
        long revientParoisse,
        long resteAPayer
) {
}
