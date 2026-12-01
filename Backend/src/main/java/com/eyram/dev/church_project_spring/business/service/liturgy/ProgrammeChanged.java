package com.eyram.dev.church_project_spring.business.service.liturgy;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/** Synchronous transaction-local notification. A date-specific replacement never affects other days. */
public record ProgrammeChanged(UUID parishId,LocalDate date,Map<UUID,UUID> replacements) {
    public ProgrammeChanged(UUID parishId){this(parishId,null,Map.of());}
}
