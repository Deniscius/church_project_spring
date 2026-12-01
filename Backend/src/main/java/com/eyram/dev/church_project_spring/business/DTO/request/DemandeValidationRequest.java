package com.eyram.dev.church_project_spring.business.DTO.request;

import com.eyram.dev.church_project_spring.business.enums.StatutValidationEnum;
import jakarta.validation.constraints.NotNull;

public record DemandeValidationRequest(
        @NotNull(message = "Le statut de validation est obligatoire")
        StatutValidationEnum statut
) {
}
