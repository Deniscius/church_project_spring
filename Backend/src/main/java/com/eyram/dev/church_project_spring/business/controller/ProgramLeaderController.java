package com.eyram.dev.church_project_spring.business.controller;

import static com.eyram.dev.church_project_spring.business.service.pastoral.ProgramModels.*;

import com.eyram.dev.church_project_spring.business.service.pastoral.ProgramLeaderService;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Page du responsable d'un groupe. Son lien voyage dans un en-tête, jamais dans l'adresse. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/programmes-groupes")
public class ProgramLeaderController {
    public static final String LINK_HEADER = "X-Lien-Programme";

    private final ProgramLeaderService service;

    @GetMapping
    public ResponseEntity<LeaderProgram> program(@RequestHeader(name = LINK_HEADER, required = false) String link) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.program(link));
    }

    @PostMapping("/lignes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@RequestHeader(name = LINK_HEADER, required = false) String link, @Valid @RequestBody LinesInput input) {
        service.add(link, input.lines());
    }

    @PutMapping("/lignes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@RequestHeader(name = LINK_HEADER, required = false) String link, @PathVariable UUID id, @Valid @RequestBody LineInput input) {
        service.update(link, id, input);
    }

    @DeleteMapping("/lignes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@RequestHeader(name = LINK_HEADER, required = false) String link, @PathVariable UUID id) {
        service.remove(link, id);
    }

    @PostMapping("/remise")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void submit(@RequestHeader(name = LINK_HEADER, required = false) String link) {
        service.submit(link);
    }

    @PostMapping(value = "/fichier", consumes = "multipart/form-data")
    public List<FileLine> readFile(@RequestHeader(name = LINK_HEADER, required = false) String link, @RequestParam("file") MultipartFile file) throws IOException {
        return service.readFile(link, file.getOriginalFilename(), file.getBytes());
    }
}
