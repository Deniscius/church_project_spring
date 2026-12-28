package com.eyram.dev.church_project_spring.business.DTO.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EmailCodeRequest(
        @NotBlank(message = "Écrivez le code reçu par e-mail.")
        @Size(max = 20, message = "Le code contient 6 chiffres.")
        String code
) {
}
