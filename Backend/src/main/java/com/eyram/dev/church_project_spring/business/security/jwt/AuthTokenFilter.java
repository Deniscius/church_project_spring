package com.eyram.dev.church_project_spring.business.security.jwt;

import com.eyram.dev.church_project_spring.shared.TenantContext;
import com.eyram.dev.church_project_spring.business.security.UserDetailsImpl;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Authentifie via cookie HttpOnly (prioritaire) puis en-tête Authorization Bearer
 * (outils / Swagger uniquement — le front navigateur n'envoie plus le JWT).
 */
public class AuthTokenFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AuthTokenFilter.class);

    private final JwtUtils jwtUtils;
    private final AuthCookieService authCookieService;
    private final UserDetailsService userDetailsService;
    private final com.eyram.dev.church_project_spring.business.security.AuthenticationStampService stamps;

    public AuthTokenFilter(
            JwtUtils jwtUtils,
            AuthCookieService authCookieService,
            UserDetailsService userDetailsService,
            com.eyram.dev.church_project_spring.business.security.AuthenticationStampService stamps
    ) {
        this.jwtUtils = jwtUtils;
        this.authCookieService = authCookieService;
        this.userDetailsService = userDetailsService;
        this.stamps = stamps;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        try {
            String token = resolveToken(request);

            if (token != null) {
                JwtUtils.JwtPrincipal jwtPrincipal = jwtUtils.parsePrincipal(token);
                UserDetailsImpl userDetails = (UserDetailsImpl) userDetailsService
                        .loadUserByUsername(jwtPrincipal.username());

                long currentVersion=stamps.currentVersion(userDetails.getPublicId(), jwtPrincipal.sessionId());
                if(jwtPrincipal.tokenVersion()!=currentVersion)
                    throw new CredentialsExpiredException("Session révoquée");
                if(userDetails.getTokenVersion()!=currentVersion) {
                    stamps.invalidate(jwtPrincipal.username());
                    userDetails=(UserDetailsImpl)userDetailsService.loadUserByUsername(jwtPrincipal.username());
                }

                /*
                 * Les informations d'accès proviennent du service utilisateur (cache court de 5 s).
                 * Les claims tenant/isGlobal du JWT peuvent être anciens après une
                 * révocation d'accès, une réaffectation de paroisse ou un changement
                 * de statut utilisateur ; ils ne doivent donc pas piloter l'isolation.
                 */
                if (!userDetails.isEnabled()) {
                    throw new DisabledException("Compte utilisateur désactivé");
                }
                if (jwtPrincipal.tokenVersion() != userDetails.getTokenVersion()) {
                    throw new CredentialsExpiredException("Session révoquée");
                }

                Long tenantId = userDetails.getTenantId();
                if (tenantId != null && !userDetails.isGlobal()) {
                    TenantContext.setCurrentTenant(tenantId);
                }

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(
                                userDetails, null, userDetails.getAuthorities()
                        );
                authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }

        } catch (JwtException | IllegalArgumentException | AuthenticationException e) {
            log.debug("Authentification JWT refusée : {}", e.getMessage());
            SecurityContextHolder.clearContext();
            TenantContext.clear();
        } catch (Exception e) {
            log.error("Erreur technique pendant l'authentification JWT", e);
            SecurityContextHolder.clearContext();
            TenantContext.clear();
            throw new ServletException("Erreur technique pendant l'authentification", e);
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private String resolveToken(HttpServletRequest request) {
        return authCookieService.readAccessToken(request)
                .filter(StringUtils::hasText)
                .orElseGet(() -> resolveBearer(request));
    }

    private static String resolveBearer(HttpServletRequest request) {
        String bearer = request.getHeader("Authorization");
        if (StringUtils.hasText(bearer) && bearer.startsWith("Bearer ")) {
            return bearer.substring(7);
        }
        return null;
    }
}
