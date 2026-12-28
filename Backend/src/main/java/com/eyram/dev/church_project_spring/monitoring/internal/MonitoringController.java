package com.eyram.dev.church_project_spring.monitoring.internal;

import com.eyram.dev.church_project_spring.monitoring.*;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/monitoring")
@RequiredArgsConstructor
class MonitoringController {
    private static final String CONCEPTEUR = "hasAuthority('system:admin') and principal.isGlobal()";
    private final MonitoringService monitoring;

    @GetMapping
    @PreAuthorize(CONCEPTEUR)
    public ResponseEntity<MonitoringOverview> overview(@RequestParam(defaultValue = "24") int hours) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(monitoring.overview(hours));
    }

    @GetMapping("/incidents")
    @PreAuthorize(CONCEPTEUR)
    public ResponseEntity<List<MonitoringIncident>> incidents(@RequestParam(defaultValue = "false") boolean resolved,
            @RequestParam(required = false) UUID reference) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(monitoring.incidents(resolved, reference));
    }

    @PostMapping("/incidents/{id}/resolve")
    @PreAuthorize(CONCEPTEUR)
    public ResponseEntity<Void> resolve(@PathVariable UUID id, Authentication authentication) {
        return monitoring.resolve(id, authentication.getName())
                ? ResponseEntity.noContent().build() : ResponseEntity.notFound().build();
    }

    /** Public, limité par adresse : une page peut échouer avant toute connexion. */
    @PostMapping("/browser-errors")
    public ResponseEntity<Void> browserError(@Valid @RequestBody BrowserErrorReport report) {
        monitoring.browserError(report);
        return ResponseEntity.accepted().build();
    }
}
