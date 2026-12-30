package com.eyram.dev.church_project_spring.business.config;

import com.eyram.dev.church_project_spring.shared.DatabaseRest;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Remplace le contrôle « db » de Spring : un robot qui surveille le serveur ne doit pas réveiller la base. */
@Component("dbHealthIndicator")
@RequiredArgsConstructor
public class RestingDatabaseHealthIndicator implements HealthIndicator {
    private final JdbcTemplate jdbc;
    private final DatabaseRest rest;
    private volatile Health last;

    @Override
    public Health health() {
        if (last == null || rest.awake()) last = check();
        return last;
    }

    private Health check() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            return Health.up().build();
        } catch (RuntimeException unavailable) {
            return Health.down().build();
        }
    }
}
