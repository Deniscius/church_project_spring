package com.eyram.dev.church_project_spring.business.controller;

import static com.eyram.dev.church_project_spring.business.service.collections.CollectionModels.*;
import com.eyram.dev.church_project_spring.business.service.collections.CollectionService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/paroisses/{parishId}/quetes")
@RequiredArgsConstructor
public class CollectionController {
    private final CollectionService service;
    @GetMapping public ResponseEntity<Page> page(@PathVariable UUID parishId,@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate month,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="30") int size){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.page(parishId,month,page,size));}
    @PostMapping public Map<String,UUID> create(@PathVariable UUID parishId,@Valid @RequestBody Draft draft){return Map.of("id",service.create(parishId,draft));}
    @PutMapping("/{id}") public void update(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody Draft draft){service.update(parishId,id,draft);}
    @PostMapping("/{id}/soumettre") public void submit(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody Decision d){service.submit(parishId,id,d);}
    @PostMapping("/{id}/valider") public void validate(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody Decision d){service.validate(parishId,id,d);}
    @PostMapping("/{id}/retour") public void returnDraft(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody Decision d){service.returnDraft(parishId,id,d);}
    @PostMapping("/{id}/annuler") public void cancel(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody Decision d){service.cancel(parishId,id,d);}
    @PostMapping("/{id}/contre-ecriture") public Map<String,UUID> reverse(@PathVariable UUID parishId,@PathVariable UUID id,@Valid @RequestBody Reversal r){return Map.of("id",service.reverse(parishId,id,r));}
    @PutMapping("/categories") public void category(@PathVariable UUID parishId,@Valid @RequestBody Category c){service.category(parishId,c);}
    @PutMapping("/types") public List<Category> categories(@PathVariable UUID parishId,@Valid @RequestBody Categories changes){return service.categories(parishId,changes.categories());}
    @PostMapping("/cloture") public void close(@PathVariable UUID parishId,@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate month){service.close(parishId,month);}
    @GetMapping("/rapport") public ResponseEntity<Report> report(@PathVariable UUID parishId,@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.report(parishId,from,to));}
    @GetMapping(value="/rapport.csv",produces="text/csv")
    public ResponseEntity<byte[]> csv(@PathVariable UUID parishId,@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate from,@RequestParam @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate to){
        var report=service.report(parishId,from,to);var text=new StringBuilder("\uFEFFMois;Catégorie;Heure;Lieu;Montant;Devise\r\n");
        for(var r:report.rows())text.append(com.eyram.dev.church_project_spring.audit.AuditCsv.cell(r.month())).append(';').append(com.eyram.dev.church_project_spring.audit.AuditCsv.cell(r.category())).append(';').append(com.eyram.dev.church_project_spring.audit.AuditCsv.cell(r.celebrationTime())).append(';').append(com.eyram.dev.church_project_spring.audit.AuditCsv.cell(r.place())).append(';').append(r.total()).append(";XOF\r\n");
        text.append(";TOTAL VALIDÉ;;;"+report.total()+";XOF\r\n");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=quetes-"+from+"-"+to+".csv").contentType(MediaType.parseMediaType("text/csv;charset=UTF-8")).body(text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
