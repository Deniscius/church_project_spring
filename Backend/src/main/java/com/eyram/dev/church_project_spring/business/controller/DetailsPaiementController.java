package com.eyram.dev.church_project_spring.business.controller;

import com.eyram.dev.church_project_spring.business.DTO.request.DetailsPaiementRequest;
import com.eyram.dev.church_project_spring.business.DTO.response.CaissePageResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.CaisseResumeResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.DetailsPaiementResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.FacturePublicResponse;
import com.eyram.dev.church_project_spring.business.service.DetailsPaiementService;
import com.eyram.dev.church_project_spring.business.service.FactureService;
import com.eyram.dev.church_project_spring.business.service.PublicDemandeViewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/details-paiement")
@RequiredArgsConstructor
public class DetailsPaiementController {

    private final DetailsPaiementService detailsPaiementService;
    private final FactureService factureService;
    private final PublicDemandeViewService publicDemandeViewService;

    @PostMapping
    public DetailsPaiementResponse create(@Valid @RequestBody DetailsPaiementRequest request) {
        return detailsPaiementService.create(request);
    }

    /**
     * Déclaré avant {@code /{publicId}} : segment littéral prioritaire pour Spring.
     */
    @PostMapping("/caisse/{demandePublicId}")
    public DetailsPaiementResponse encaisserCaisse(@PathVariable UUID demandePublicId) {
        return detailsPaiementService.encaisserCaisse(demandePublicId);
    }

    @GetMapping("/caisse/paroisse/{paroissePublicId}")
    public CaisseResumeResponse resumeCaisse(@PathVariable UUID paroissePublicId) {
        return detailsPaiementService.resumeCaisse(paroissePublicId);
    }

    @GetMapping("/caisse/paroisse/{paroissePublicId}/liste")
    public CaissePageResponse pageCaisse(@PathVariable UUID paroissePublicId,
                                         @RequestParam(required = false) String q,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size) {
        return detailsPaiementService.pageCaisse(paroissePublicId, q, page, size);
    }

    @GetMapping("/{publicId}")
    public DetailsPaiementResponse getByPublicId(@PathVariable UUID publicId) {
        return detailsPaiementService.getByPublicId(publicId);
    }

    @PutMapping("/{publicId}")
    public DetailsPaiementResponse update(@PathVariable UUID publicId,
                                          @Valid @RequestBody DetailsPaiementRequest request) {
        return detailsPaiementService.update(publicId, request);
    }

    @DeleteMapping("/{publicId}")
    public void delete(@PathVariable UUID publicId) {
        detailsPaiementService.delete(publicId);
    }


    @GetMapping("/code-suivie/{codeSuivie}")
    public FacturePublicResponse getByCodeSuivie(@PathVariable String codeSuivie) {
        return publicDemandeViewService.toPublic(factureService.getByCodeSuivie(codeSuivie));
    }
}