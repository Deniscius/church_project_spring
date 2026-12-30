package com.eyram.dev.church_project_spring.business.service;

import com.eyram.dev.church_project_spring.business.DTO.request.DetailsPaiementRequest;
import com.eyram.dev.church_project_spring.business.DTO.response.CaissePageResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.CaisseResumeResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.DetailsPaiementResponse;

import java.util.List;
import java.util.UUID;

public interface DetailsPaiementService {

    DetailsPaiementResponse create(DetailsPaiementRequest request);

    DetailsPaiementResponse getByPublicId(UUID publicId);

    DetailsPaiementResponse update(UUID publicId, DetailsPaiementRequest request);

    void delete(UUID publicId);

    /**
     * Encaissement espèces au secrétariat : marque la demande payée sans créditer
     * le solde de reversement plateforme — l'argent reste en caisse locale.
     */
    DetailsPaiementResponse encaisserCaisse(UUID demandePublicId);

    /** Espèces reçues sans connexion par {@code auteur}, puis transmises. */
    DetailsPaiementResponse encaisserCaisse(UUID demandePublicId, com.eyram.dev.church_project_spring.business.service.caisse.AuteurGuichet auteur);

    /** Tout l'historique : utilisé par l'application Windows, qui le garde hors connexion. */
    CaisseResumeResponse resumeCaisse(UUID paroissePublicId);

    CaissePageResponse pageCaisse(UUID paroissePublicId, String recherche, int page, int size);
}