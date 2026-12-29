package com.eyram.dev.church_project_spring.business.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

/**
 * Garde en mémoire les pages que tous les fidèles lisent à l'identique (paroisses, horaires, types, tarifs).
 * Quand une annonce envoie beaucoup de monde en même temps, la base n'est lue qu'une fois.
 * Le personnel connecté lit toujours la base, et chacune de ses modifications vide cette mémoire.
 * Le dépôt revérifie tout : une page vieille de quelques secondes ne peut pas créer une demande fausse.
 */
@Component
public class PublicCatalogueCache extends OncePerRequestFilter {
    private static final Pattern PATHS = Pattern.compile("/doyennes|/type-paiement|/paroisses/(public|annuaire)"
            + "|/horaires/public/paroisses-actives|/horaires/paroisse/[0-9a-fA-F-]{36}(/programme)?"
            + "|/type-demandes/paroisse/[0-9a-fA-F-]{36}|/forfait-tarifs/type-demande/[0-9a-fA-F-]{36}/actifs");
    private static final int MAX_BYTES = 4 * 1024 * 1024;

    private record Page(String contentType, byte[] body) {
    }

    private final Cache<String, Page> pages;
    private final Object[] locks = new Object[64];
    private final boolean enabled;

    public PublicCatalogueCache(@Value("${app.public-cache.seconds:30}") int seconds) {
        enabled = seconds > 0;
        pages = Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofSeconds(Math.max(seconds, 1)))
                .maximumWeight(MAX_BYTES)
                .weigher((String key, Page page) -> 2 * key.length() + page.body().length + 100)
                .build();
        for (int i = 0; i < locks.length; i++) locks[i] = new Object();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean reading = "GET".equals(request.getMethod());
        if (!enabled || reading && (!anonymous() || !PATHS.matcher(request.getRequestURI()).matches())
                || !reading && anonymous()) {
            chain.doFilter(request, response);
            return;
        }
        if (!reading) {
            try {
                chain.doFilter(request, response);
            } finally {
                pages.invalidateAll();
            }
            return;
        }
        String query = request.getQueryString();
        String key = query == null ? request.getRequestURI() : request.getRequestURI() + "?" + query;
        Page page = pages.getIfPresent(key);
        if (page == null) {
            // Les visiteurs arrivés ensemble attendent la première lecture au lieu de la refaire chacun.
            synchronized (locks[Math.floorMod(key.hashCode(), locks.length)]) {
                page = pages.getIfPresent(key);
                if (page == null) {
                    var copy = new ContentCachingResponseWrapper(response);
                    chain.doFilter(request, copy);
                    if (copy.getStatus() == HttpServletResponse.SC_OK && !request.isAsyncStarted()) {
                        pages.put(key, new Page(copy.getContentType(), copy.getContentAsByteArray()));
                    }
                    copy.copyBodyToResponse();
                    return;
                }
            }
        }
        response.setContentType(page.contentType());
        response.setContentLength(page.body().length);
        response.getOutputStream().write(page.body());
    }

    private static boolean anonymous() {
        Authentication user = SecurityContextHolder.getContext().getAuthentication();
        return user == null || user instanceof AnonymousAuthenticationToken;
    }
}
