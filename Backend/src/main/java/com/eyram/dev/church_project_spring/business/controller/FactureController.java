package com.eyram.dev.church_project_spring.business.controller;

import com.eyram.dev.church_project_spring.business.DTO.request.FactureRequest;
import com.eyram.dev.church_project_spring.business.DTO.response.FacturePublicResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.FactureResponse;
import com.eyram.dev.church_project_spring.business.service.FactureService;
import com.eyram.dev.church_project_spring.business.service.PublicDemandeViewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/facture")
@RequiredArgsConstructor
public class FactureController {

    private final FactureService factureService;
    private final PublicDemandeViewService publicDemandeViewService;

    @PostMapping
    public FactureResponse create(@Valid @RequestBody FactureRequest request) {
        return factureService.create(request);
    }

    @GetMapping("/paroisse/{paroissePublicId}")
    public List<FactureResponse> getByParoisse(@PathVariable UUID paroissePublicId) {
        return factureService.getByParoisse(paroissePublicId);
    }

    @GetMapping("/paroisse/{paroissePublicId}/liste")
    public com.eyram.dev.church_project_spring.business.DTO.response.FacturePageResponse getPage(
            @PathVariable UUID paroissePublicId,
            @RequestParam(required = false) Boolean payees,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return factureService.getPage(paroissePublicId, payees, q, page, size);
    }

    @GetMapping("/code-suivie/{codeSuivie}")
    public FacturePublicResponse getByCodeSuivie(@PathVariable String codeSuivie) {
        return publicDemandeViewService.toPublic(factureService.getByCodeSuivie(codeSuivie));
    }

    @GetMapping("/{publicId}")
    public FactureResponse getByPublicId(@PathVariable UUID publicId) {
        return factureService.getByPublicId(publicId);
    }

    @PutMapping("/{publicId}")
    public FactureResponse update(@PathVariable UUID publicId,
                                  @Valid @RequestBody FactureRequest request) {
        return factureService.update(publicId, request);
    }

    @DeleteMapping("/{publicId}")
    public void delete(@PathVariable UUID publicId) {
        factureService.delete(publicId);
    }
}
