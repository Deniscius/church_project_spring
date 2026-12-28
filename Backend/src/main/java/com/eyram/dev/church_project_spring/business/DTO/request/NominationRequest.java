package com.eyram.dev.church_project_spring.business.DTO.request;

import com.eyram.dev.church_project_spring.business.enums.UserRole;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Nouvelle paroisse d'une personne et rôle qu'elle y tient. */
public record NominationRequest(
        @NotNull(message = "La paroisse est obligatoire") UUID paroisseId,
        @NotNull(message = "Le rôle est obligatoire") UserRole role
) {
}
