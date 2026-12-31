package com.eyram.dev.church_project_spring.business.controller;

import static com.eyram.dev.church_project_spring.business.service.pastoral.ProgramModels.*;

import com.eyram.dev.church_project_spring.business.service.pastoral.AgendaService;
import com.eyram.dev.church_project_spring.business.service.pastoral.ProgramService;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Groupes, programmes, agenda et bilan. Dans une adresse, « paroisse » remplace le groupe pour ce qui concerne tout le monde. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/paroisses/{parishId}/vie")
public class ProgramController {
    private static final String WHOLE_PARISH = "paroisse";

    private final ProgramService programs;
    private final AgendaService agenda;

    private static UUID group(String value) {
        return WHOLE_PARISH.equals(value) ? null : UUID.fromString(value);
    }

    @GetMapping("/groupes")
    public List<Group> groups(@PathVariable UUID parishId) {
        return programs.groups(parishId);
    }

    @PostMapping("/groupes")
    @ResponseStatus(HttpStatus.CREATED)
    public UUID addGroup(@PathVariable UUID parishId, @Valid @RequestBody GroupInput input) {
        return programs.addGroup(parishId, input);
    }

    @PutMapping("/groupes/{id}")
    public void updateGroup(@PathVariable UUID parishId, @PathVariable UUID id, @Valid @RequestBody GroupInput input) {
        programs.updateGroup(parishId, id, input);
    }

    @PostMapping("/annees")
    @ResponseStatus(HttpStatus.CREATED)
    public UUID addYear(@PathVariable UUID parishId, @Valid @RequestBody YearInput input) {
        return programs.saveYear(parishId, null, input);
    }

    @PutMapping("/annees/{id}")
    public void updateYear(@PathVariable UUID parishId, @PathVariable UUID id, @Valid @RequestBody YearInput input) {
        programs.saveYear(parishId, id, input);
    }

    @GetMapping("/programmes")
    public Programs programs(@PathVariable UUID parishId, @RequestParam(required = false) UUID annee) {
        return programs.programs(parishId, annee);
    }

    @GetMapping("/programmes/{group}")
    public Program program(@PathVariable UUID parishId, @PathVariable String group, @RequestParam(required = false) UUID annee) {
        return programs.program(parishId, group(group), annee);
    }

    @PostMapping("/programmes/{group}/lignes")
    @ResponseStatus(HttpStatus.CREATED)
    public List<Line> addLines(@PathVariable UUID parishId, @PathVariable String group, @RequestParam(required = false) UUID annee, @Valid @RequestBody LinesInput input) {
        return programs.addLines(parishId, group(group), annee, input.lines());
    }

    @PutMapping("/programmes/{group}/lignes/{id}")
    public List<Line> updateLine(@PathVariable UUID parishId, @PathVariable String group, @PathVariable UUID id, @RequestParam UUID annee, @Valid @RequestBody LineInput input) {
        return programs.updateLine(parishId, group(group), annee, id, input);
    }

    @DeleteMapping("/programmes/{group}/lignes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeLine(@PathVariable UUID parishId, @PathVariable String group, @PathVariable UUID id, @RequestParam UUID annee) {
        programs.removeLine(parishId, group(group), annee, id);
    }

    @PostMapping("/programmes/{group}/lignes/{id}/renvoi")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sendBack(@PathVariable UUID parishId, @PathVariable String group, @PathVariable UUID id, @RequestParam UUID annee, @Valid @RequestBody ReturnInput input) {
        programs.sendBack(parishId, group(group), annee, id, input);
    }

    @PostMapping("/programmes/{group}/remise")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void submit(@PathVariable UUID parishId, @PathVariable String group, @RequestParam UUID annee) {
        programs.submit(parishId, group(group), annee);
    }

    @PostMapping("/programmes/{group}/validation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void validate(@PathVariable UUID parishId, @PathVariable String group, @RequestParam UUID annee, @Valid @RequestBody ValidationInput input) {
        programs.validate(parishId, group(group), annee, input);
    }

    @PostMapping("/programmes/{group}/lien")
    public Link link(@PathVariable UUID parishId, @PathVariable UUID group, @RequestParam UUID annee, @RequestBody LinkInput input) {
        return programs.link(parishId, group, annee, input.renew());
    }

    @PostMapping(value = "/programmes/fichier", consumes = "multipart/form-data")
    public List<FileLine> readFile(@PathVariable UUID parishId, @RequestParam UUID annee, @RequestParam("file") MultipartFile file) throws IOException {
        return programs.readFile(parishId, annee, file.getOriginalFilename(), file.getBytes());
    }

    @GetMapping("/agenda")
    public Agenda agenda(@PathVariable UUID parishId, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return agenda.agenda(parishId, from, to);
    }

    @PutMapping("/agenda/{activityId}/{date}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void note(@PathVariable UUID parishId, @PathVariable UUID activityId, @PathVariable LocalDate date, @Valid @RequestBody OutcomeInput input) {
        agenda.note(parishId, activityId, date, input);
    }

    @GetMapping("/bilan")
    public Report report(@PathVariable UUID parishId, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return agenda.report(parishId, from, to);
    }
}
