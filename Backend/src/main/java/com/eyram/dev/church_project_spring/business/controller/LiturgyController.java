package com.eyram.dev.church_project_spring.business.controller;

import static com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyModels.*;
import com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/paroisses/{parishId}/liturgie")
@RequiredArgsConstructor
public class LiturgyController {
    private final LiturgyService service;
    @GetMapping public ResponseEntity<Snapshot> snapshot(@PathVariable UUID parishId,
        @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.snapshot(parishId,from,to));
    }
    @PostMapping("/intervenants") public Map<String,UUID> participant(@PathVariable UUID parishId,@Valid @RequestBody ParticipantInput input){return Map.of("id",service.participant(parishId,input));}
    @PutMapping("/intervenants/{id}") public void updateParticipant(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody ParticipantUpdate input){service.updateParticipant(parishId,id,input);}
    @PutMapping("/intervenants/{id}/activation") public void activateParticipant(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody ParticipantActivation input){service.activateParticipant(parishId,id,input);}
    @PutMapping("/roles") public void role(@PathVariable UUID parishId,@Valid @RequestBody Role role){service.role(parishId,role);}
    @PostMapping("/evenements") public Map<String,UUID> create(@PathVariable UUID parishId,@Valid @RequestBody EventInput input){return Map.of("id",service.create(parishId,input));}
    @PutMapping("/evenements/{id}") public void update(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody EventInput input){service.update(parishId,id,input);}
    @PutMapping("/evenements/{id}/affectations") public void assign(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody AssignmentsInput input){service.assign(parishId,id,input);}
    @PutMapping("/evenements/{id}/statut") public void transition(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody Transition input){service.transition(parishId,id,input);}
    @PutMapping("/evenements/{id}/reponse") public void answer(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody AnswerInput input){service.answer(parishId,id,input);}
    @PutMapping("/evenements/{id}/psaume") public void psalm(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody PsalmInput input){service.psalm(parishId,id,input);}
    @PutMapping("/evenements/{id}/deroulement") public void attendance(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody AttendanceInput input){service.attendance(parishId,id,input);}
    @PostMapping("/indisponibilites") public Map<String,UUID> absence(@PathVariable UUID parishId,@Valid @RequestBody AbsenceInput input){return Map.of("id",service.absence(parishId,input));}
    @GetMapping("/evenements/{id}/historique") public ResponseEntity<java.util.List<Map<String,Object>>> history(@PathVariable UUID parishId,@PathVariable UUID id){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.history(parishId,id));}
    @DeleteMapping("/indisponibilites/{id}") public void removeAbsence(@PathVariable UUID parishId,@PathVariable UUID id){service.removeAbsence(parishId,id);}
}
