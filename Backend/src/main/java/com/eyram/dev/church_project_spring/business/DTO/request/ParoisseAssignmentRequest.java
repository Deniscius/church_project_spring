package com.eyram.dev.church_project_spring.business.DTO.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.util.UUID;

/**
 * Request pour assigner une paroisse à un utilisateur.
 * Utilisé lors de la création ou modification d'accès.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ParoisseAssignmentRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonProperty("paroisseId")
    @NotNull(message = "L'ID de la paroisse est obligatoire")
    private UUID paroisseId;

    @JsonProperty("roleParoisse")
    @NotBlank(message = "Le rôle de la paroisse est obligatoire")
    @Pattern(
            regexp = "(?i)ADMIN|GESTIONNAIRE|VICAIRE|CATECHISTE|SECRETAIRE|CONSULTATION",
            message = "Le rôle de la paroisse est invalide"
    )
    private String roleParoisse;  // ADMIN, GESTIONNAIRE, VICAIRE, SECRETAIRE, CONSULTATION
}
