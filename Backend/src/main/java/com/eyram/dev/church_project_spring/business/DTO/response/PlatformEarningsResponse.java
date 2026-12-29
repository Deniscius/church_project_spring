package com.eyram.dev.church_project_spring.business.DTO.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Part de la plateforme sur les demandes payées en ligne, en F CFA. */
public record PlatformEarningsResponse(
        String mois,
        LocalDate dateDuJour,
        Total aujourdhui,
        Total duMois,
        Total depuisLeDebut,
        List<Jour> jours,
        List<ParParoisse> paroisses,
        Sms sms) {

    public record Total(long montant, long nombre) {}

    /** SMS envoyés dans le mois affiché, avec leur coût estimé. */
    public record Sms(long nombre, long coutEstime) {}

    public record Jour(LocalDate date, long montant, long nombre) {}

    public record ParParoisse(UUID paroissePublicId, String nom, long montant, long nombre) {}
}
