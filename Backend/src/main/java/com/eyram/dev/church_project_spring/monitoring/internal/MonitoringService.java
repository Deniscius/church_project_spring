package com.eyram.dev.church_project_spring.monitoring.internal;

import com.eyram.dev.church_project_spring.monitoring.*;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
class MonitoringService {
    /** Durée affichée (heures) et finesse des points (minutes). */
    private static final Map<Integer, Integer> PERIODS = Map.of(1, 1, 24, 15, 168, 120);
    private final MonitoringStore store;
    private final ServiceChecks checks;
    private final HttpMetrics http;
    private final IncidentBuffer buffer;
    private final ServerIdentity server;

    MonitoringOverview overview(int hours) {
        Integer minutes = PERIODS.get(hours);
        if (minutes == null) throw new IllegalArgumentException("Période invalide : 1, 24 ou 168 heures");
        Instant now = Instant.now(), since = now.minus(Duration.ofHours(hours));
        var incidents = store.latestByComponent(now.minus(Duration.ofDays(7)));
        return new MonitoringOverview(now, server.startedAt, server.version, store.openCount(),
                checks.services(incidents), checks.tasks(incidents), store.totals(since), minutes,
                store.points(since, now, minutes), store.interruptions(since, now), http.routes(8));
    }

    List<MonitoringIncident> incidents(boolean resolved, UUID reference) {
        return store.incidents(resolved, reference, 100);
    }

    /** Faux si l'incident n'existe pas ; répéter l'action est sans effet. */
    boolean resolve(UUID id, String by) {
        String name = by == null ? "inconnu" : by.length() > 100 ? by.substring(0, 100) : by;
        return store.resolve(id, name) || store.exists(id);
    }

    void browserError(BrowserErrorReport report) {
        String type = report.type().matches("[A-Za-z]{1,60}") ? report.type() : "Error";
        String stack = report.stack() == null ? null : report.stack().lines().limit(12)
                .map(line -> Redactor.clean(line, 200)).filter(Objects::nonNull).reduce((a, b) -> a + "\n" + b).orElse(null);
        String message = Redactor.clean(report.message(), 300);
        buffer.add(new Incident(Incident.BROWSER, "ERREUR",
                message == null ? "Erreur d’affichage dans le navigateur" : message,
                Redactor.path(report.page()), "Navigateur", type, message, stack, null, Instant.now(), null));
    }
}
