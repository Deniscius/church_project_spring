package com.eyram.dev.church_project_spring.audit;

import java.util.UUID;

/** Identity contract consumed by audit; authentication owns the principal implementation. */
public interface AuditPrincipal {
    UUID getPublicId();
    String getUsername();
    String getFullName();
}
