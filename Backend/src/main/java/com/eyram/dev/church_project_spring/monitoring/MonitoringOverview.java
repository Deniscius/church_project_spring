package com.eyram.dev.church_project_spring.monitoring;

import java.time.Instant;
import java.util.List;

/** État technique complet affiché au concepteur. Aucun nom, téléphone, intention ou secret. */
public record MonitoringOverview(
        Instant generatedAt, Instant startedAt, String version, long openIncidents,
        List<Service> services, List<Task> tasks, Totals totals, int bucketMinutes, List<Point> points,
        List<Interruption> interruptions, List<Route> routes) {

    public enum State { OK, ATTENTION, PANNE, INACTIF }

    /** {@code code} est stable ; {@code detail} se lit tel quel. */
    public record Service(String code, State state, String detail) {}

    public record Task(String code, Instant lastRun, Instant nextRun, State state) {}

    public record Totals(long requests, long serverErrors, Long averageMs, Long maxMs) {}

    /** Champs vides quand le serveur n'a rien mesuré : le graphique montre alors un trou. */
    public record Point(Instant at, Long requests, Long serverErrors, Long averageMs, Integer memoryPercent, Integer databaseActive) {}

    /** ARRET : aucune mesure ; BASE : serveur actif, base injoignable ; REDEMARRAGE : relance rapide. */
    public record Interruption(String kind, Instant from, Instant until, String version) {}

    public record Route(String name, long requests, long errors, long averageMs) {}
}
