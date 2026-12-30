package com.eyram.dev.church_project_spring.business.controller;

import com.eyram.dev.church_project_spring.business.service.caisse.CaisseClotureService;
import com.eyram.dev.church_project_spring.business.service.caisse.CaisseModels;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Clôture de la caisse du secrétariat et remise des espèces au comptable. Les droits sont vérifiés par le service. */
@RestController
@RequestMapping("/caisse")
@RequiredArgsConstructor
public class CaisseController {
    private final CaisseClotureService service;

    @GetMapping("/paroisse/{paroisseId}")
    public CaisseModels.Page page(@PathVariable UUID paroisseId, @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        return service.page(paroisseId, page, size);
    }

    @PostMapping("/paroisse/{paroisseId}/clotures")
    @ResponseStatus(HttpStatus.CREATED)
    public CaisseModels.Cloture cloturer(@PathVariable UUID paroisseId, @Valid @RequestBody CaisseModels.Comptage comptage) {
        return service.cloturer(paroisseId, comptage);
    }

    @PostMapping("/paroisse/{paroisseId}/clotures/{clotureId}/recevoir")
    public CaisseModels.Cloture recevoir(@PathVariable UUID paroisseId, @PathVariable UUID clotureId) {
        return service.recevoir(paroisseId, clotureId);
    }

    @PostMapping("/paroisse/{paroisseId}/clotures/{clotureId}/renvoyer")
    public CaisseModels.Cloture renvoyer(@PathVariable UUID paroisseId, @PathVariable UUID clotureId,
                                         @Valid @RequestBody CaisseModels.Motif motif) {
        return service.renvoyer(paroisseId, clotureId, motif);
    }

    @PostMapping("/demandes/{demandeId}/annuler-encaissement")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void annulerEncaissement(@PathVariable UUID demandeId, @Valid @RequestBody CaisseModels.Motif motif) {
        service.annulerEncaissement(demandeId, motif);
    }
}
