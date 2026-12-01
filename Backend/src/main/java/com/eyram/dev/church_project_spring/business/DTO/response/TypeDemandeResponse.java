package com.eyram.dev.church_project_spring.business.DTO.response;

import com.eyram.dev.church_project_spring.business.enums.JourSemaine;
import com.eyram.dev.church_project_spring.business.enums.TypeDemandeEnum;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.UUID;

public record TypeDemandeResponse(
        UUID publicId,
        String libelle,
        String description,
        TypeDemandeEnum typeDemandeEnum,
        Boolean isActive,
        Integer delaiMinimumHeures,
        Set<JourSemaine> joursCelebrationAutorises,
        UUID paroissePublicId,
        String paroisseNom,
        Boolean statusDel,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
