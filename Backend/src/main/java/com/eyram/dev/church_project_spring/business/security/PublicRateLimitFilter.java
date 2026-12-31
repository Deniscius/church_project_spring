package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.business.config.RateLimitProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Rate limiting léger en mémoire (fenêtre 1 minute / IP).
 * Adresse du visiteur : voir {@link ClientAddress}.
 * Pour multi-pods : Redis / API Gateway.
 */
@Component
public class PublicRateLimitFilter extends OncePerRequestFilter {

    private final RateLimitProperties properties;
    private final ClientAddress clientAddress;
    private final ConcurrentHashMap<String, WindowCounter> counters = new ConcurrentHashMap<>();

    public PublicRateLimitFilter(RateLimitProperties properties, ClientAddress clientAddress) {
        this.properties = properties;
        this.clientAddress = clientAddress;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        if (!properties.enabled()) {
            filterChain.doFilter(request, response);
            return;
        }

        Integer limit = resolveLimit(request);
        if (limit == null) {
            filterChain.doFilter(request, response);
            return;
        }

        String address = clientAddress.of(request);
        String bucket = bucketName(request);
        long now = System.currentTimeMillis();
        int used = increment(address + "|" + bucket, now);
        boolean byCode = bucket.equals("code-lookup") || bucket.equals("payment") || bucket.equals("group-program");
        if (byCode && current(address + "|unknown-code", now) >= properties.unknownCodePerMinute()) {
            used = limit + 1;
        }
        response.setHeader("X-RateLimit-Limit", String.valueOf(limit));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(Math.max(0, limit - used)));

        if (used > limit) {
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.setHeader("Retry-After", "60");
            response.getWriter().write("{\"message\":\"Trop de requêtes. Réessayez dans une minute.\"}");
            return;
        }

        if (counters.size() > 20_000) {
            counters.entrySet().removeIf(e -> now - e.getValue().windowStartMs > 120_000L);
        }

        filterChain.doFilter(request, response);
        if (byCode && response.getStatus() == HttpStatus.NOT_FOUND.value()) {
            increment(address + "|unknown-code", now);
        }
    }

    private int increment(String key, long now) {
        return counters.compute(key, (k, existing) -> {
            if (existing == null || now - existing.windowStartMs >= 60_000L) {
                return new WindowCounter(now, new AtomicInteger(1));
            }
            existing.count.incrementAndGet();
            return existing;
        }).count.get();
    }

    private int current(String key, long now) {
        WindowCounter counter = counters.get(key);
        return counter == null || now - counter.windowStartMs >= 60_000L ? 0 : counter.count.get();
    }

    private Integer resolveLimit(HttpServletRequest request) {
        String path = path(request);
        String method = request.getMethod() == null ? "" : request.getMethod().toUpperCase();

        if ("POST".equals(method) && path.contains("/webhooks/saspay")) {
            return properties.webhookPerMinute();
        }
        if ("POST".equals(method) && path.endsWith("/monitoring/browser-errors")) {
            return properties.demandeCreatePerMinute();
        }
        if ("POST".equals(method) && (path.endsWith("/demandes") || path.endsWith("/demandes/"))) {
            return properties.demandeCreatePerMinute();
        }
        if ("POST".equals(method) && path.contains("/inscriptions-paroisse")
                && !path.contains("/otp")) {
            return properties.demandeCreatePerMinute();
        }
        if (path.contains("/programmes-groupes")) {
            return properties.codeLookupPerMinute();
        }
        if (payment(method, path)) {
            return properties.paymentPerMinute();
        }
        if (("POST".equals(method) || "PATCH".equals(method)) && (
                path.contains("/auth/forgot-password")
                        || path.contains("/auth/reset-password")
                        || path.contains("/auth/login")
                        || path.contains("/integrations/chorale-management/invitations/")
                        || path.contains("/demandes/suivi/par-telephone")
                        || path.contains("/inscriptions-paroisse/otp")
        )) {
            return properties.authSensitivePerMinute();
        }
        if (("GET".equals(method) || "PATCH".equals(method)) && (
                path.contains("/demandes/code/")
                        || path.contains("/facture/code-suivie/")
                        || path.contains("/details-paiement/code-suivie/")
                        || path.contains("/paiements/quote/")
        )) {
            return properties.codeLookupPerMinute();
        }
        if ("GET".equals(method) && (
                path.contains("/horaires/public")
                        || path.contains("/paroisses/public")
                        || path.contains("/paroisses/annuaire")
                        || path.contains("/doyennes")
                        || path.contains("/type-paiement")
                        || path.endsWith("/paiements/frais")
        )) {
            return properties.publicPerMinute();
        }
        return null;
    }

    private static boolean payment(String method, String path) {
        return "POST".equals(method) && (path.contains("/paiements/checkout")
                        || path.contains("/paiements/retour")
                        || path.contains("/paiements/reconcile"))
                || "PATCH".equals(method) && path.contains("/demandes/code/") && path.contains("/type-paiement");
    }

    private static String bucketName(HttpServletRequest request) {
        String path = path(request);
        String method = request.getMethod() == null ? "GET" : request.getMethod();
        if (path.contains("/webhooks/saspay")) return "webhook";
        if (path.endsWith("/monitoring/browser-errors")) return "browser-errors";
        if (path.contains("/programmes-groupes")) return "group-program";
        if (payment(method.toUpperCase(), path)) return "payment";
        if (path.contains("/demandes") && "POST".equalsIgnoreCase(method) && !path.contains("/suivi")) {
            return "demande-create";
        }
        if (path.contains("/code/") || path.contains("/code-suivie/") || path.contains("/quote/")) {
            return "code-lookup";
        }
        if (path.contains("/forgot-password") || path.contains("/reset-password") || path.contains("/login")
                || path.contains("/integrations/chorale-management/invitations/")) {
            return "auth";
        }
        if (path.contains("/otp") || path.contains("/suivi/par-telephone")) {
            return "sensitive";
        }
        return "public-read";
    }

    /** Chemin décodé, comme le lit Spring : une lettre écrite « %6f » ne contourne pas la limite. */
    private static String path(HttpServletRequest request) {
        return request.getRequestURI() == null ? "" : UrlPathHelper.defaultInstance.getPathWithinApplication(request);
    }

    private record WindowCounter(long windowStartMs, AtomicInteger count) {
    }
}
