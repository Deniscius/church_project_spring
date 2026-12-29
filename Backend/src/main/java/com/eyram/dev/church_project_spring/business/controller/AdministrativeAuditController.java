package com.eyram.dev.church_project_spring.business.controller;

import com.eyram.dev.church_project_spring.audit.AuditCsv;
import com.eyram.dev.church_project_spring.shared.PageResponse;

import com.eyram.dev.church_project_spring.audit.AdministrativeAuditEventResponse;
import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/administrative-audit")
@RequiredArgsConstructor
public class AdministrativeAuditController {

    private final AdministrativeAuditService auditService;
    private final com.eyram.dev.church_project_spring.business.service.ParishHistoryService parishHistoryService;

    /** L'historique d'une paroisse, pour ses responsables. */
    @GetMapping("/paroisses/{parishId}")
    @PreAuthorize("hasAuthority('parish-history:read')")
    public PageResponse<com.eyram.dev.church_project_spring.business.DTO.response.ParishHistoryLine> parishHistory(
            @org.springframework.web.bind.annotation.PathVariable java.util.UUID parishId,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue="TOUT")
            com.eyram.dev.church_project_spring.business.service.ParishHistoryService.Theme theme,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue="0") int page,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue="25") int size) {
        return parishHistoryService.read(parishId, theme, page, size);
    }

    @GetMapping
    @PreAuthorize("hasAuthority('administrative-audit:read') and principal.isGlobal()")
    public ResponseEntity<List<AdministrativeAuditEventResponse>> listRecent() {
        return ResponseEntity.ok(auditService.listRecent());
    }
    @GetMapping("/search")
    @PreAuthorize("hasAuthority('administrative-audit:read') and principal.isGlobal()")
    public com.eyram.dev.church_project_spring.shared.PageResponse<AdministrativeAuditEventResponse> search(
            @org.springframework.web.bind.annotation.RequestParam(defaultValue="0") int page,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue="50") int size,
            @org.springframework.web.bind.annotation.RequestParam(required=false) String action,
            @org.springframework.web.bind.annotation.RequestParam(required=false) java.util.UUID parish,
            @org.springframework.web.bind.annotation.RequestParam(required=false) java.util.UUID actor,
            @org.springframework.web.bind.annotation.RequestParam(required=false) String outcome,
            @org.springframework.web.bind.annotation.RequestParam(required=false) java.time.LocalDateTime from,
            @org.springframework.web.bind.annotation.RequestParam(required=false) java.time.LocalDateTime until,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue="") String query) {
        if (size > 100) throw new IllegalArgumentException("Maximum 100 événements par page");
        return auditService.search(page,size,action,parish,actor,outcome,from,until,query);
    }

    @GetMapping(value="/export", produces="text/csv")
    @PreAuthorize("hasAuthority('administrative-audit:read') and principal.isGlobal()")
    public ResponseEntity<String> export(
            @org.springframework.web.bind.annotation.RequestParam(defaultValue="0") int page,
            @org.springframework.web.bind.annotation.RequestParam(required=false) String action,
            @org.springframework.web.bind.annotation.RequestParam(required=false) java.util.UUID parish,
            @org.springframework.web.bind.annotation.RequestParam(required=false) java.util.UUID actor,
            @org.springframework.web.bind.annotation.RequestParam(required=false) String outcome,
            @org.springframework.web.bind.annotation.RequestParam(required=false) java.time.LocalDateTime from,
            @org.springframework.web.bind.annotation.RequestParam(required=false) java.time.LocalDateTime until,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue="") String query) {
        var cutoff = until == null ? java.time.LocalDateTime.now() : until;
        var result = auditService.search(page,1000,action,parish,actor,outcome,from,cutoff,query);
        StringBuilder csv = new StringBuilder("eventId,date,action,outcome,actor,target,parish,requestId,details,changes\r\n");
        for (var e : result.content()) {
            csv.append(java.util.stream.Stream.of(e.publicId(),e.occurredAt(),e.action(),e.outcome(),e.actorUsername(),
                    e.targetPublicId(),e.paroissePublicId(),e.requestId(),e.details(),e.changes())
                    .map(com.eyram.dev.church_project_spring.audit.AuditCsv::cell)
                    .collect(java.util.stream.Collectors.joining(","))).append("\r\n");
        }
        auditService.record("AUDIT_EXPORTED","AUDIT_EXPORT",java.util.UUID.randomUUID(),null,
                "page=" + page + "; rows=" + result.content().size());
        return ResponseEntity.ok().contentType(org.springframework.http.MediaType.parseMediaType("text/csv;charset=UTF-8")).header("Content-Disposition", "attachment; filename=missanye-audit.csv")
                .header("Cache-Control", "no-store").header("X-Export-Until", cutoff.toString())
                .header("X-Export-Has-More", Boolean.toString(!result.last()))
                .body(csv.toString());
    }

}
