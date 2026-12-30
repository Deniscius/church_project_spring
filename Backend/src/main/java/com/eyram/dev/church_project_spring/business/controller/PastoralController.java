package com.eyram.dev.church_project_spring.business.controller;

import static com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.*;
import com.eyram.dev.church_project_spring.business.service.pastoral.PastoralService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @RequiredArgsConstructor @RequestMapping("/paroisses/{parishId}/pastorale")
public class PastoralController {
    private final PastoralService service;
    private final com.eyram.dev.church_project_spring.business.service.email.EmailAddressService emails;
    @GetMapping public ResponseEntity<Map<String,Object>> snapshot(@PathVariable UUID parishId,
        @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,
        @RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.snapshot(parishId,from,to));
    }
    @PostMapping("/operations") public Saved command(@PathVariable UUID parishId,@Valid @RequestBody Command command){
        // Vérifiée à la saisie en ligne ; une reprise hors connexion ne passe pas par ici.
        if(command.values()!=null)emails.requireReachable(command.values().path("email").asString(null));
        return service.command(parishId,command);
    }
    @PostMapping(value="/import/apercu",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> preview(@PathVariable UUID parishId,@RequestParam("file") org.springframework.web.multipart.MultipartFile file)throws java.io.IOException{
        if(file.getSize()>2_000_000)throw new com.eyram.dev.church_project_spring.shared.BusinessRuleException("Choisissez un DOCX de 2 Mo maximum.");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.preview(parishId,file.getBytes()));
    }
    @PostMapping("/import/confirmer") public List<Saved> importDrafts(@PathVariable UUID parishId,@RequestBody List<@Valid Command> commands){return service.importDrafts(parishId,commands);}
    public record Transition(@NotNull @PositiveOrZero Long version,@NotNull State state) {}
    @PutMapping("/activites/{id}/statut") public void transition(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody Transition input){service.transition(parishId,id,input.version(),input.state());}
}
