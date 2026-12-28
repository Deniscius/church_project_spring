package com.eyram.dev.church_project_spring.monitoring;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record MonitoringIncident(
        UUID id, String source, String severity, String title, String location, String component,
        String errorType, String message, String stack, String version, long occurrences,
        Instant firstSeen, Instant lastSeen, List<UUID> requestIds,
        Instant resolvedAt, String resolvedBy, int reopened) {}
