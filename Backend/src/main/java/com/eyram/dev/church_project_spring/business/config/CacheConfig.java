package com.eyram.dev.church_project_spring.business.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.core.Ordered;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Cache applicatif à TTL (Caffeine).
 * Les réponses paroissiales utilisent des clés versionnées par les compteurs PostgreSQL.
 */
@Configuration
// Le cache répond avant l'ouverture d'une transaction : sinon chaque clic paie deux allers-retours vers la base pour rien.
// Les transactions passent en HIGHEST_PRECEDENCE + 1. Ne pas mettre en cache une méthode protégée par @PreAuthorize.
@EnableCaching(order = Ordered.HIGHEST_PRECEDENCE)
public class CacheConfig {

    public static final String DOYENNES = "doyennes";
    public static final String TYPE_PAIEMENTS = "typePaiements";
    public static final String HORAIRES_PUBLIC_ACTIVES = "horairesPublicActives";
    public static final String DASHBOARD_STATS = "dashboardStats";
    public static final String DASHBOARD_PROGRAMMES = "dashboardProgrammes";
    public static final String AUTH_USER_DETAILS = "authUserDetails";
    public static final String DEMANDE_PAGES = "demandePages";

    @Bean
    public CacheManager cacheManager() {
        SimpleCacheManager manager = new SimpleCacheManager();
        manager.setCaches(List.of(
                caffeine(DOYENNES, 60, 32),
                caffeine(TYPE_PAIEMENTS, 60, 32),
                // Programme public : TTL court pour limiter la charge sans données trop figées.
                caffeine(HORAIRES_PUBLIC_ACTIVES, 5, 8),
                caffeineSeconds(DASHBOARD_STATS, 20, 128),
                caffeineSeconds(DASHBOARD_PROGRAMMES, 30, 256),
                // Réduit une lecture PostgreSQL par requête JWT ; révocation retardée de 5 s max.
                caffeineSeconds(AUTH_USER_DETAILS, 5, 1_000),
                caffeineSeconds(DEMANDE_PAGES, 10, 256)
        ));
        return manager;
    }

    private static CaffeineCache caffeineSeconds(String name, long expireSeconds, long maxSize) {
        return new CaffeineCache(
                name,
                Caffeine.newBuilder()
                        .expireAfterWrite(expireSeconds, TimeUnit.SECONDS)
                        .maximumSize(maxSize)
                        .recordStats()
                        .build()
        );
    }

    private static CaffeineCache caffeine(String name, long expireMinutes, long maxSize) {
        return new CaffeineCache(
                name,
                Caffeine.newBuilder()
                        .expireAfterWrite(expireMinutes, TimeUnit.MINUTES)
                        .maximumSize(maxSize)
                        .recordStats()
                        .build()
        );
    }
}
