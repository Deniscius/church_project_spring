package com.eyram.dev.church_project_spring.monitoring.internal;

import com.eyram.dev.church_project_spring.shared.DatabaseRest;
import jakarta.annotation.PreDestroy;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Prend une mesure par minute et écrit les incidents en attente. Tout reste en mémoire tant que la
 * base dort ou reste injoignable : à son retour, les mesures sont écrites avec leurs vraies dates.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class MonitoringRecorder {
    /** Au-delà, les requêtes des visiteurs échouent aussi : la base compte comme injoignable. */
    private static final long DATABASE_TIMEOUT_MS = 5_000;
    private static final int MAX_WAITING = 24 * 60;
    private final MonitoringStore store;
    private final HttpMetrics http;
    private final IncidentBuffer buffer;
    private final ServerIdentity server;
    private final DatabaseRest rest;
    private final Deque<MonitoringStore.Snapshot> waiting = new ArrayDeque<>();
    private HttpMetrics.Totals previous = new HttpMetrics.Totals(0, 0, 0, 0);

    @Scheduled(fixedDelayString = "${app.monitoring.snapshot-ms:60000}", scheduler = "monitoringScheduler")
    synchronized void snapshot() {
        // Avant la vérification : une base absente peut faire attendre plusieurs secondes.
        Instant at = Instant.now();
        boolean databaseOk = true, awake = rest.awake();
        if (awake) try { if (store.ping() > DATABASE_TIMEOUT_MS) databaseOk = false; }
        catch (RuntimeException unavailable) { databaseOk = false; }
        if (!databaseOk) {
            buffer.add(new Incident(Incident.SERVER, "ERREUR", "Base de données injoignable", "Base de données",
                    "Database", null, "Aucune réponse de la base à la vérification automatique.", null, null, at, null));
        }
        var totals = http.totals();
        var runtime = Runtime.getRuntime();
        waiting.addLast(new MonitoringStore.Snapshot(at, server.instance, server.startedAt, server.version, databaseOk,
                Math.max(0, totals.requests() - previous.requests()),
                Math.max(0, totals.serverErrors() - previous.serverErrors()),
                Math.max(0, totals.durationMs() - previous.durationMs()), totals.maxMs(),
                mega(runtime.totalMemory() - runtime.freeMemory()), mega(runtime.maxMemory()),
                http.gauge("hikaricp.connections.active"), http.gauge("hikaricp.connections.max")));
        previous = totals;
        while (waiting.size() > MAX_WAITING) waiting.removeFirst();
        if (databaseOk && awake) write();
    }

    /** Un redémarrage ne doit pas ressembler à une panne : on écrit ce qui attendait. */
    @PreDestroy
    synchronized void write() {
        try {
            while (!waiting.isEmpty()) { store.save(waiting.peekFirst()); waiting.removeFirst(); }
        } catch (RuntimeException unavailable) {
            log.warn("Mesures conservées en mémoire : {}", unavailable.getClass().getSimpleName());
        }
    }

    @Scheduled(fixedDelayString = "${app.monitoring.flush-ms:10000}", scheduler = "monitoringScheduler")
    void flush() {
        List<Incident> incidents = buffer.drain();
        for (int n = 0; n < incidents.size(); n++) {
            try { store.save(incidents.get(n), server.version); }
            catch (RuntimeException unavailable) {
                buffer.restore(incidents.subList(n, incidents.size()));
                log.warn("Incidents conservés en mémoire : {}", unavailable.getClass().getSimpleName());
                return;
            }
        }
    }

    @Scheduled(cron = "50 0 3 * * *", scheduler = "monitoringScheduler")
    void purge() { store.purge(); }

    private static int mega(long bytes) { return (int) (bytes / 1_048_576); }
}
