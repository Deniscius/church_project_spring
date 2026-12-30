package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.business.config.CacheConfig;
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
        var versions=jdbc.query("SELECT token_version FROM users WHERE public_id=? AND is_active=true AND status_del=false"
                + " AND (stage_fin IS NULL OR stage_fin >= (now() AT TIME ZONE 'Africa/Lome')::date)",
                (row,n)->row.getLong(1),user);
        if(versions.size()!=1) throw new CredentialsExpiredException("Session révoquée");
        return versions.get(0);
    }
    public void invalidate(String login) {
        var cache=caches.getCache(CacheConfig.AUTH_USER_DETAILS);
        if(cache!=null) cache.evict(login==null ? "" : login.strip().toLowerCase(Locale.ROOT));
    }
}
