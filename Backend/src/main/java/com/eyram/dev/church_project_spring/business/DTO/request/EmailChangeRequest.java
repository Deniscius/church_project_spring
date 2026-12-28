package com.eyram.dev.church_project_spring.business.DTO.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Nouvelle adresse e-mail, à confirmer par le code qui y est envoyé. */
public record EmailChangeRequest(
        @NotBlank(message = "Écrivez l'adresse e-mail.")
        @Size(max = 150, message = "L'adresse e-mail ne doit pas dépasser 150 caractères")
        String email
) {
}
