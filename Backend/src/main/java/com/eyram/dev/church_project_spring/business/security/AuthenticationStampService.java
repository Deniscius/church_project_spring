package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.business.config.CacheConfig;
import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.stereotype.Service;

/** One indexed, uncached read per authenticated request; never trust a stale permission cache. */
@Service
@RequiredArgsConstructor
public class AuthenticationStampService {
    private final JdbcTemplate jdbc;
    private final CacheManager caches;
    public long currentVersion(UUID user) {
        return currentVersion(user, null);
    }
    /** La même lecture vérifie aussi que la session n'a pas été fermée. */
    public long currentVersion(UUID user, UUID session) {
        var versions=jdbc.query("SELECT token_version FROM users WHERE public_id=? AND is_active=true AND status_del=false"
                + " AND (stage_fin IS NULL OR stage_fin >= (now() AT TIME ZONE 'Africa/Lome')::date)"
                + " AND NOT EXISTS (SELECT 1 FROM session_fermee WHERE id=CAST(? AS uuid))",
                (row,n)->row.getLong(1),user,session);
        if(versions.size()!=1) throw new CredentialsExpiredException("Session révoquée");
        return versions.get(0);
    }
    /** Déconnexion : seule cette session s'arrête, les autres appareils de la personne restent connectés. */
    @Transactional
    public void close(UUID session, Instant expiresAt) {
        jdbc.update("DELETE FROM session_fermee WHERE expire_at < now()");
        jdbc.update("INSERT INTO session_fermee(id,expire_at) VALUES (?,?) ON CONFLICT DO NOTHING",
                session, Timestamp.from(expiresAt));
    }
    public void invalidate(String login) {
        var cache=caches.getCache(CacheConfig.AUTH_USER_DETAILS);
        if(cache!=null) cache.evict(login==null ? "" : login.strip().toLowerCase(Locale.ROOT));
    }
}
