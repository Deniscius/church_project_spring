package com.eyram.dev.church_project_spring.monitoring.internal;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Tampon borné : enregistrer une erreur ne ralentit jamais la requête et fonctionne même quand la
 * base est injoignable. Les incidents attendent alors ici et sont écrits à son retour.
 */
@Component
class IncidentBuffer {
    private static final int MAX_CAUSES = 200;
    private static final int MAX_BROWSER_CAUSES = 40;
    private final Map<String, Incident> pending = new LinkedHashMap<>();

    synchronized void add(Incident incident) {
        Incident known = pending.get(incident.fingerprint);
        if (known != null) {
            known.merge(incident);
            return;
        }
        // Les signalements du navigateur sont publics : ils ne doivent pas évincer ceux du serveur.
        if (Incident.BROWSER.equals(incident.source)
                && pending.values().stream().filter(i -> Incident.BROWSER.equals(i.source)).count() >= MAX_BROWSER_CAUSES) {
            return;
        }
        if (pending.size() < MAX_CAUSES) pending.put(incident.fingerprint, incident);
    }

    synchronized List<Incident> drain() {
        List<Incident> all = new ArrayList<>(pending.values());
        pending.clear();
        return all;
    }

    /** Après un échec d'écriture : les occurrences plus récentes sont ajoutées aux anciennes. */
    synchronized void restore(List<Incident> failed) {
        List<Incident> recent = drain();
        failed.forEach(this::add);
        recent.forEach(this::add);
    }
}
