package com.eyram.dev.church_project_spring.business.DTO.response;

import com.eyram.dev.church_project_spring.business.enums.StatutTenant;

import java.time.LocalDateTime;
import java.util.UUID;

public record ParoisseResponse(
        UUID publicId,
        String nom,
        String adresse,
        String email,
        boolean emailVerified,
        String telephone,
        Boolean isActive,
        Boolean isSystem,
        StatutTenant statutTenant,
        String nomBanque,
        String titulaireCompte,
        String ibanOrRib,
        /** Présence d'un logo personnalisé pour les reçus. */
        boolean logoPresent,
        LocalDateTime subscriptionExpiresAt,
        boolean liturgyFollowUp,
        boolean parishLife,
        boolean catechism,
        UUID doyennePublicId,
        String doyenneNom,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
