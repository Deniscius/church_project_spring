package com.eyram.dev.church_project_spring.monitoring.internal;

import java.time.Instant;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Identifie un démarrage du serveur, pour reconnaître les redémarrages et la version en service. */
@Component
class ServerIdentity {
    final UUID instance = UUID.randomUUID();
    final Instant startedAt = Instant.now();
    final String version;

    ServerIdentity(@Value("${app.monitoring.version:${RENDER_GIT_COMMIT:}}") String version) {
        String value = version == null ? "" : version.strip();
        this.version = value.isEmpty() ? null : value.length() > 40 ? value.substring(0, 40) : value;
    }
}
