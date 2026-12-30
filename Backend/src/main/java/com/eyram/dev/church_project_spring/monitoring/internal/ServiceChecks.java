package com.eyram.dev.church_project_spring.monitoring.internal;

import com.eyram.dev.church_project_spring.monitoring.MonitoringOverview.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.health.contributor.*;
import org.springframework.boot.health.registry.HealthContributorRegistry;
import org.springframework.core.env.Environment;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.scheduling.config.TaskExecutionOutcome;
import org.springframework.stereotype.Component;

/** Traduit l'état de chaque élément en une phrase simple. Une vérification qui échoue n'arrête pas les autres. */
@Component
@RequiredArgsConstructor
class ServiceChecks {
    private static final Duration RECENT = Duration.ofMinutes(30);
    private final MonitoringStore store;
    private final HttpMetrics http;
    private final Environment environment;
    private final ObjectProvider<JavaMailSender> mail;
    private final ObjectProvider<HealthContributorRegistry> health;
    private final ObjectProvider<ScheduledTaskHolder> holders;

    List<Service> services(Map<String, Instant> incidents) {
        return List.of(database(), dataProtection(), payments(incidents), mail(), storage(), memory());
    }

    private Service database() {
        long ms = store.ping();
        Integer active = http.gauge("hikaricp.connections.active"), max = http.gauge("hikaricp.connections.max");
        String use = active == null || max == null ? "" : " ; " + active + " connexion(s) utilisée(s) sur " + max;
        boolean busy = active != null && max != null && max > 0 && active >= max;
        return new Service("DATABASE", ms > 500 || busy ? State.ATTENTION : State.OK, "Répond en " + ms + " ms" + use + ".");
    }

    private Service dataProtection() {
        var registry = health.getIfAvailable();
        if (registry == null || !(registry.getContributor("auditIntegrity") instanceof HealthIndicator indicator)) {
            return new Service("DATA_PROTECTION", State.INACTIF, "Contrôle indisponible.");
        }
        boolean up = Status.UP.equals(indicator.health().getStatus());
        return new Service("DATA_PROTECTION", up ? State.OK : State.PANNE, up
                ? "Séparation des paroisses et journal protégés."
                : "Une protection de la base est absente ou modifiée. Vérifiez les migrations et les droits du compte de base.");
    }

    private Service payments(Map<String, Instant> incidents) {
        boolean ready = environment.getProperty("saspay.enabled", Boolean.class, false)
                && !environment.getProperty("saspay.api-key", "").isBlank();
        if (!ready) return new Service("PAYMENTS", State.INACTIF, "SasPay n’est pas configuré : seul le paiement en espèces fonctionne.");
        Instant last = incidents.entrySet().stream().filter(e -> e.getKey().startsWith("SasPay"))
                .map(Map.Entry::getValue).max(Comparator.naturalOrder()).orElse(null);
        boolean failing = last != null && last.isAfter(Instant.now().minus(RECENT));
        return new Service("PAYMENTS", failing ? State.ATTENTION : State.OK, failing
                ? "SasPay a renvoyé des erreurs dans les 30 dernières minutes. Voir les incidents."
                : "Aucune erreur SasPay dans les 30 dernières minutes.");
    }

    private Service mail() {
        if (mail.getIfAvailable() == null) {
            return new Service("MAIL", State.INACTIF, "L’envoi d’e-mails n’est pas configuré : aucun message ne part.");
        }
        var queue = store.mail();
        if (queue.lost() > 0) return new Service("MAIL", State.PANNE,
                queue.lost() + " e-mail(s) abandonné(s) en 24 heures. Vérifiez le compte SMTP.");
        if (queue.waitingTooLong() > 0) return new Service("MAIL", State.ATTENTION,
                queue.waitingTooLong() + " e-mail(s) en attente depuis plus de 10 minutes.");
        return new Service("MAIL", State.OK, "Aucun e-mail en retard.");
    }

    private Service storage() {
        try {
            Path path = Path.of(environment.getProperty("app.storage.root", "./uploads")).toAbsolutePath();
            while (path != null && !Files.exists(path)) path = path.getParent();
            if (path == null || !Files.isWritable(path)) return new Service("STORAGE", State.PANNE,
                    "Le serveur ne peut pas enregistrer de fichier (logos, pièces d’inscription).");
            long free = Files.getFileStore(path).getUsableSpace() / 1_048_576;
            return new Service("STORAGE", free < 100 ? State.ATTENTION : State.OK, "Espace libre : "
                    + (free >= 1024 ? free / 1024 + " Go" : free + " Mo") + ".");
        } catch (java.io.IOException | RuntimeException unreadable) {
            return new Service("STORAGE", State.PANNE, "Le dossier des fichiers est illisible.");
        }
    }

    private Service memory() {
        var runtime = Runtime.getRuntime();
        long percent = (runtime.totalMemory() - runtime.freeMemory()) * 100 / runtime.maxMemory();
        return new Service("MEMORY", percent >= 90 ? State.ATTENTION : State.OK, percent + " % de la mémoire du serveur utilisée.");
    }

    /** Une tâche qui a intercepté son erreur paraît réussie : l'incident enregistré la signale quand même. */
    List<Task> tasks(Map<String, Instant> incidents) {
        return holders.orderedStream().flatMap(holder -> holder.getScheduledTasks().stream())
                // Les minuteries internes des bibliothèques n'intéressent pas le suivi.
                .filter(scheduled -> scheduled.getTask().toString().startsWith("com.eyram.")).map(scheduled -> {
            var task = scheduled.getTask();
            String[] parts = task.toString().split("\\.");
            String component = parts.length > 1 ? parts[parts.length - 2] : task.toString();
            var outcome = task.getLastExecutionOutcome();
            Instant last = outcome == null ? null : outcome.executionTime();
            Instant incident = incidents.get(component);
            boolean failed = outcome != null && outcome.status() == TaskExecutionOutcome.Status.ERROR
                    || last != null && incident != null && !incident.isBefore(last);
            return new Task(component + "." + parts[parts.length - 1], last, scheduled.nextExecution(),
                    failed ? State.PANNE : last == null ? State.INACTIF : State.OK);
        }).filter(task -> !task.code().startsWith("MonitoringRecorder.")).distinct()
                .sorted(Comparator.comparing(Task::code)).toList();
    }
}
