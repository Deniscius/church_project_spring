package com.eyram.dev.church_project_spring.business.controller;

import static com.eyram.dev.church_project_spring.business.service.catechism.CatechismModels.*;

import com.eyram.dev.church_project_spring.business.service.catechism.CatechismService;
import com.eyram.dev.church_project_spring.business.service.catechism.RollCallService;
import com.eyram.dev.church_project_spring.business.service.catechism.SacramentService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/paroisses/{parishId}/catechese")
public class CatechismController {
    private final CatechismService catechism;
    private final SacramentService sacraments;
    private final RollCallService rollCalls;

    @GetMapping
    public Overview overview(@PathVariable UUID parishId, @RequestParam(required = false) Integer annee) {
        return catechism.overview(parishId, annee);
    }

    @PutMapping("/reglages")
    public void settings(@PathVariable UUID parishId, @RequestParam(required = false) Integer annee, @Valid @RequestBody SettingsInput input) {
        catechism.saveSettings(parishId, annee, input);
    }

    @PostMapping("/groupes")
    @ResponseStatus(HttpStatus.CREATED)
    public UUID addGroup(@PathVariable UUID parishId, @RequestParam(required = false) Integer annee, @Valid @RequestBody GroupInput input) {
        return catechism.addGroup(parishId, annee, input);
    }

    @GetMapping("/groupes/{id}")
    public GroupPage group(@PathVariable UUID parishId, @PathVariable UUID id) {
        return catechism.group(parishId, id);
    }

    @PutMapping("/groupes/{id}")
    public void updateGroup(@PathVariable UUID parishId, @PathVariable UUID id, @Valid @RequestBody GroupInput input) {
        catechism.updateGroup(parishId, id, input);
    }

    @DeleteMapping("/groupes/{id}")
    public void removeGroup(@PathVariable UUID parishId, @PathVariable UUID id) {
        catechism.removeGroup(parishId, id);
    }

    @GetMapping("/personnes")
    public List<PersonLine> people(@PathVariable UUID parishId, @RequestParam(required = false) String nom, @RequestParam(required = false) Integer annee) {
        return nom == null ? catechism.enrolled(parishId, annee) : catechism.search(parishId, nom);
    }

    @PostMapping("/personnes")
    public Enrolled enrol(@PathVariable UUID parishId, @Valid @RequestBody EnrolmentInput input) {
        return catechism.enrol(parishId, input);
    }

    @GetMapping("/personnes/{id}")
    public Person person(@PathVariable UUID parishId, @PathVariable UUID id) {
        return catechism.person(parishId, id);
    }

    @PutMapping("/personnes/{id}")
    public void updatePerson(@PathVariable UUID parishId, @PathVariable UUID id, @Valid @RequestBody PersonInput input) {
        catechism.updatePerson(parishId, id, input);
    }

    @DeleteMapping("/personnes/{id}")
    public void removePerson(@PathVariable UUID parishId, @PathVariable UUID id) {
        catechism.removePerson(parishId, id);
    }

    @PutMapping("/personnes/{id}/groupe")
    public void move(@PathVariable UUID parishId, @PathVariable UUID id, @Valid @RequestBody MoveInput input) {
        catechism.move(parishId, id, input.groupId());
    }

    @PutMapping("/personnes/{id}/depart")
    public void leave(@PathVariable UUID parishId, @PathVariable UUID id, @Valid @RequestBody LeaveInput input) {
        catechism.leave(parishId, id, input);
    }

    @GetMapping("/annee-suivante")
    public NextYear nextYear(@PathVariable UUID parishId, @RequestParam(required = false) Integer annee) {
        return catechism.nextYear(parishId, annee);
    }

    @PostMapping("/annee-suivante")
    public void openNextYear(@PathVariable UUID parishId, @Valid @RequestBody NextYearInput input) {
        catechism.openNextYear(parishId, input);
    }

    @GetMapping("/sacrements/{kind}")
    public SacramentPage candidates(@PathVariable UUID parishId, @PathVariable Sacrament kind, @RequestParam(required = false) Integer annee) {
        return sacraments.candidates(parishId, annee, kind);
    }

    @PostMapping("/admissions")
    public void admit(@PathVariable UUID parishId, @Valid @RequestBody AdmissionInput input) {
        sacraments.admit(parishId, input);
    }

    @PostMapping("/admissions/retrait")
    public void withdraw(@PathVariable UUID parishId, @Valid @RequestBody WithdrawalInput input) {
        sacraments.withdraw(parishId, input);
    }

    @PostMapping("/celebrations")
    public void receive(@PathVariable UUID parishId, @Valid @RequestBody ReceptionInput input) {
        sacraments.receive(parishId, input);
    }

    @GetMapping("/catechistes")
    public List<Teacher> teachers(@PathVariable UUID parishId) {
        return catechism.teachers(parishId);
    }

    @PostMapping("/catechistes")
    @ResponseStatus(HttpStatus.CREATED)
    public UUID addTeacher(@PathVariable UUID parishId, @Valid @RequestBody TeacherInput input) {
        return catechism.addTeacher(parishId, input);
    }

    @PutMapping("/catechistes/{id}")
    public void updateTeacher(@PathVariable UUID parishId, @PathVariable UUID id, @Valid @RequestBody TeacherInput input) {
        catechism.updateTeacher(parishId, id, input);
    }

    @GetMapping("/mes-groupes")
    public List<Group> myGroups(@PathVariable UUID parishId) {
        return rollCalls.myGroups(parishId);
    }

    @GetMapping("/appel/{groupId}")
    public RollCall rollCall(@PathVariable UUID parishId, @PathVariable UUID groupId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return rollCalls.read(parishId, groupId, date);
    }

    @PutMapping("/appel/{groupId}")
    public void saveRollCall(@PathVariable UUID parishId, @PathVariable UUID groupId, @Valid @RequestBody RollCallInput input) {
        rollCalls.save(parishId, groupId, input);
    }
}
