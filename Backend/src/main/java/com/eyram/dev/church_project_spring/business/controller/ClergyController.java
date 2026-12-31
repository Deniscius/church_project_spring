package com.eyram.dev.church_project_spring.business.controller;

import static com.eyram.dev.church_project_spring.business.service.liturgy.ClergyModels.*;

import com.eyram.dev.church_project_spring.business.service.liturgy.ClergyService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class ClergyController {
    private final ClergyService service;

    @GetMapping("/paroisses/{parishId}/clerge")
    public Clergy list(@PathVariable UUID parishId) {
        return service.list(parishId);
    }

    @PostMapping("/paroisses/{parishId}/clerge")
    @ResponseStatus(HttpStatus.CREATED)
    public UUID add(@PathVariable UUID parishId, @Valid @RequestBody MemberInput input) {
        return service.add(parishId, input);
    }

    @PutMapping("/paroisses/{parishId}/clerge/{id}")
    public void update(@PathVariable UUID parishId, @PathVariable UUID id, @Valid @RequestBody MemberInput input) {
        service.update(parishId, id, input);
    }

    @PutMapping("/paroisses/{parishId}/clerge/{id}/depart")
    public DepartureResult depart(@PathVariable UUID parishId, @PathVariable UUID id, @Valid @RequestBody DepartureInput input) {
        return service.depart(parishId, id, input);
    }

    @PutMapping("/paroisses/{parishId}/clerge/visibilite")
    public void visibility(@PathVariable UUID parishId, @Valid @RequestBody VisibilityInput input) {
        service.visibility(parishId, input.visible());
    }

    @DeleteMapping("/paroisses/{parishId}/clerge/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID parishId, @PathVariable UUID id) {
        service.remove(parishId, id);
    }

    @GetMapping("/paroisses/public/{parishId}/clerge")
    public List<PublicMember> publicList(@PathVariable UUID parishId) {
        return service.publicList(parishId);
    }
}
