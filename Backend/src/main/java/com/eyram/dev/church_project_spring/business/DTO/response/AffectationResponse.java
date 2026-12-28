package com.eyram.dev.church_project_spring.business.DTO.response;

import com.eyram.dev.church_project_spring.business.entities.ParoisseAccess;
import com.eyram.dev.church_project_spring.business.enums.RoleParoisse;
import java.time.LocalDateTime;
import java.util.UUID;

/** Passage d'une personne dans une paroisse ; {@code au} est vide tant qu'elle y travaille. */
public record AffectationResponse(
        UUID publicId,
        String prenom,
        String nom,
        UUID paroissePublicId,
        String paroisseNom,
        RoleParoisse roleParoisse,
        LocalDateTime du,
        LocalDateTime au
) {
    public static AffectationResponse of(ParoisseAccess access) {
        return new AffectationResponse(
                access.getPublicId(),
                access.getUser().getPrenom(),
                access.getUser().getNom(),
                access.getParoisse().getPublicId(),
                access.getParoisse().getNom(),
                access.getRoleParoisse(),
                access.getCreatedAt(),
                ended(access) ? access.getUpdatedAt() : null
        );
    }

    public static boolean ended(ParoisseAccess access) {
        return Boolean.TRUE.equals(access.getStatusDel()) || !Boolean.TRUE.equals(access.getActive());
    }
}
