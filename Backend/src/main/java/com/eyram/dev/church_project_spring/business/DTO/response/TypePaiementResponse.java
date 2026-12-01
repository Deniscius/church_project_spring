package com.eyram.dev.church_project_spring.business.DTO.response;

import com.eyram.dev.church_project_spring.business.enums.ModePaiement;

import java.util.UUID;

public record TypePaiementResponse(
        UUID publicId,
        String libelle,
        ModePaiement mode
) {
}