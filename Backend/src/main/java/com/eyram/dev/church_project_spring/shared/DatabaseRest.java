package com.eyram.dev.church_project_spring.shared;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Laisse dormir la base quand personne n'utilise l'application. Une base facturée au temps d'éveil ne
 * s'endort qu'après cinq minutes sans requête : les tâches de fond travaillent donc pendant l'activité,
 * puis se retrouvent dans les trois premières minutes de chaque heure.
 */
@Component
public class DatabaseRest extends OncePerRequestFilter {
    static final Duration ACTIVE = Duration.ofMinutes(5);
    static final int HOURLY_MINUTES = 3;

    private final boolean enabled;
    private final Clock clock;
    private volatile Instant lastUse;

    @Autowired
    public DatabaseRest(@Value("${app.database.rest:true}") boolean enabled) {
        this(enabled, Clock.systemUTC());
    }

    public DatabaseRest(boolean enabled, Clock clock) {
        this.enabled = enabled;
        this.clock = clock;
        this.lastUse = clock.instant();
    }

    /** Vrai quand une tâche de fond peut interroger la base. */
    public boolean awake() {
        Instant now = clock.instant();
        return !enabled || now.isBefore(lastUse.plus(ACTIVE)) || now.atZone(ZoneOffset.UTC).getMinute() < HOURLY_MINUTES;
    }

    /** Un travail vient d'aboutir : il en reste peut-être. Un échec répété, lui, ne tient pas la base éveillée. */
    public void touch() {
        lastUse = clock.instant();
    }

    /** Les robots qui vérifient que le serveur répond ne comptent pas comme une visite. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String agent = request.getHeader("User-Agent");
        String path = request.getRequestURI();
        return path.equals("/") || path.startsWith("/actuator")
                || agent != null && agent.toLowerCase(java.util.Locale.ROOT).matches(".*(uptimerobot|go-http-client|render/).*");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        touch();
        chain.doFilter(request, response);
    }
}
