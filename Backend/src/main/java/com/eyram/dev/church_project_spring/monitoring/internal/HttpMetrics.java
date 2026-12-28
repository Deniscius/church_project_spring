package com.eyram.dev.church_project_spring.monitoring.internal;

import com.eyram.dev.church_project_spring.monitoring.MonitoringOverview.Route;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/** Lit les compteurs HTTP déjà tenus par Spring Boot ; rien n'est ajouté au traitement des requêtes. */
@Component
class HttpMetrics {
    record Totals(long requests, long serverErrors, long durationMs, int maxMs) {}

    private final MeterRegistry meters;
    HttpMetrics(MeterRegistry meters) { this.meters = meters; }

    Totals totals() {
        long requests = 0, errors = 0, max = 0;
        double duration = 0;
        for (Timer timer : timers()) {
            requests += timer.count();
            duration += timer.totalTime(TimeUnit.MILLISECONDS);
            max = Math.max(max, (long) timer.max(TimeUnit.MILLISECONDS));
            if (isServerError(timer)) errors += timer.count();
        }
        return new Totals(requests, errors, (long) duration, (int) Math.min(max, Integer.MAX_VALUE));
    }

    /** Routes en erreur d'abord, puis les plus lentes. Les adresses sont des modèles, sans identifiant réel. */
    List<Route> routes(int limit) {
        record Sum(long count, long errors, double ms) {
            Sum plus(Sum o) { return new Sum(count + o.count, errors + o.errors, ms + o.ms); }
        }
        Map<String, Sum> sums = new HashMap<>();
        for (Timer timer : timers()) {
            if (timer.count() == 0) continue;
            sums.merge(timer.getId().getTag("method") + " " + timer.getId().getTag("uri"),
                    new Sum(timer.count(), isServerError(timer) ? timer.count() : 0, timer.totalTime(TimeUnit.MILLISECONDS)),
                    Sum::plus);
        }
        return sums.entrySet().stream()
                .map(e -> new Route(e.getKey(), e.getValue().count(), e.getValue().errors(),
                        Math.round(e.getValue().ms() / e.getValue().count())))
                .sorted(Comparator.comparingLong(Route::errors).reversed()
                        .thenComparing(Comparator.comparingLong(Route::averageMs).reversed()))
                .limit(limit).toList();
    }

    Integer gauge(String name) {
        var gauge = meters.find(name).gauge();
        return gauge == null || Double.isNaN(gauge.value()) ? null : (int) gauge.value();
    }

    /** Sans les sondes de l'hébergeur ni les flux ouverts en continu, qui fausseraient les durées. */
    private List<Timer> timers() {
        return meters.find("http.server.requests").timers().stream().filter(timer -> {
            String uri = timer.getId().getTag("uri");
            return uri != null && !uri.contains("/actuator") && !uri.endsWith("/events") && !uri.contains("/monitoring");
        }).toList();
    }

    private static boolean isServerError(Timer timer) {
        String status = timer.getId().getTag("status");
        return status != null && status.startsWith("5");
    }
}
