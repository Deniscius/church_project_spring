package com.eyram.dev.church_project_spring.business.service.caisse;

import com.eyram.dev.church_project_spring.business.entities.User;
import com.eyram.dev.church_project_spring.business.utils.FideleNameUtils;
import java.util.UUID;

/** Personne du secrétariat au nom de qui une demande ou un encaissement est enregistré. */
public record AuteurGuichet(UUID publicId, String nom) {

    static AuteurGuichet de(User user) {
        String nom = FideleNameUtils.format(user.getPrenom(), user.getNom());
        String affiche = nom == null || nom.isBlank() ? user.getUsername() : nom.trim();
        return new AuteurGuichet(user.getPublicId(), affiche.length() > 150 ? affiche.substring(0, 150) : affiche);
    }
}
