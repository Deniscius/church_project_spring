package com.eyram.dev.church_project_spring.monitoring.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HexFormat;
import java.util.UUID;

/** Occurrences identiques, regroupées en mémoire jusqu'à leur écriture en base. */
final class Incident {
    static final int MAX_REFERENCES = 20;
    static final String SERVER = "SERVEUR", TASK = "TACHE", BROWSER = "NAVIGATEUR";

    final String fingerprint, source, severity, title, location, component, errorType, message, stack;
    final Instant firstSeen;
    Instant lastSeen;
    long occurrences = 1;
    /** Plus récente en premier. */
    final Deque<UUID> requestIds = new ArrayDeque<>();

    Incident(String source, String severity, String title, String location, String component,
            String errorType, String message, String stack, String topFrame, Instant at, UUID requestId) {
        this.source = source;
        this.severity = severity;
        this.title = cut(title, 250);
        this.location = cut(location, 200);
        this.component = cut(component, 120);
        this.errorType = cut(errorType, 160);
        this.message = cut(message, 500);
        this.stack = cut(stack, 6000);
        this.firstSeen = this.lastSeen = at;
        if (requestId != null) requestIds.add(requestId);
        this.fingerprint = hash(String.join("|", source, severity, this.title, this.location, this.component,
                String.valueOf(errorType), String.valueOf(topFrame)));
    }

    void merge(Incident other) {
        occurrences += other.occurrences;
        if (other.lastSeen.isAfter(lastSeen)) lastSeen = other.lastSeen;
        other.requestIds.descendingIterator().forEachRemaining(requestIds::addFirst);
        while (requestIds.size() > MAX_REFERENCES) requestIds.removeLast();
    }

    private static String cut(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
