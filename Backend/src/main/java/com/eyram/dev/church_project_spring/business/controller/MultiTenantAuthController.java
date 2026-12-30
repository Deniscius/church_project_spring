package com.eyram.dev.church_project_spring.business.controller;

import io.jsonwebtoken.JwtException;
import com.eyram.dev.church_project_spring.business.security.AuthenticationStampService;
import com.eyram.dev.church_project_spring.business.security.jwt.JwtUtils;
import com.eyram.dev.church_project_spring.business.security.ClientAddress;
import com.eyram.dev.church_project_spring.business.security.MultiTenantAuthService;
import com.eyram.dev.church_project_spring.business.security.UserDetailsImpl;
import com.eyram.dev.church_project_spring.business.security.dto.LoginRequest;
import com.eyram.dev.church_project_spring.business.security.dto.MultiTenantLoginResponse;
import com.eyram.dev.church_project_spring.business.security.jwt.AuthCookieService;
import com.eyram.dev.church_project_spring.business.service.auth.PasswordResetService;
import com.eyram.dev.church_project_spring.business.DTO.request.ForgotPasswordRequest;
import com.eyram.dev.church_project_spring.business.DTO.request.ResetPasswordRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Authentification multi-tenant + réinitialisation de mot de passe.
 * Le JWT est livré uniquement via cookie HttpOnly chiffré (jamais dans le JSON).
 */
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class MultiTenantAuthController {

    private final MultiTenantAuthService multiTenantAuthService;
    private final PasswordResetService passwordResetService;
    private final AuthCookieService authCookieService;
    private final ClientAddress clientAddress;
    private final JwtUtils jwtUtils;
    private final AuthenticationStampService stamps;

    @PostMapping("/login-multi-tenant")
    public ResponseEntity<MultiTenantLoginResponse> loginMultiTenant(
            @Valid @RequestBody LoginRequest loginRequest,
            HttpServletResponse httpResponse
    ) {
        MultiTenantLoginResponse response = multiTenantAuthService.loginMultiTenant(loginRequest);
        String token = response.getToken();
        if (token != null && !token.isBlank()) {
            authCookieService.writeAccessCookie(httpResponse, token);
        }
        // Ne jamais exposer le JWT dans le corps JSON (DevTools / XSS).
        response.setToken(null);
        return ResponseEntity.ok(response);
    }

    /** Session courante (cookie) — sans renvoyer le jeton. */
    @GetMapping("/me")
    public ResponseEntity<MultiTenantLoginResponse> me(@AuthenticationPrincipal UserDetailsImpl principal) {
        return ResponseEntity.ok(multiTenantAuthService.currentSession(principal));
    }

    /** Efface le cookie et ferme la session : une copie du cookie ne sert plus à rien. */
    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        authCookieService.readAccessToken(httpRequest).ifPresent(token -> {
            try {
                JwtUtils.JwtPrincipal session = jwtUtils.parsePrincipal(token);
                stamps.close(session.sessionId(), session.expiresAt());
            } catch (JwtException | IllegalArgumentException alreadyInvalid) {
                // Session expirée ou illisible : rien à fermer.
            }
        });
        authCookieService.clearAccessCookie(httpResponse);
        return ResponseEntity.ok(Map.of("message", "Déconnexion effectuée"));
    }

    /** Toujours 200 + message générique (anti-énumération). */
    @PostMapping("/forgot-password")
    public ResponseEntity<Map<String, String>> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest body,
            HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(passwordResetService.requestReset(body, clientAddress.of(httpRequest)));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, String>> resetPassword(@Valid @RequestBody ResetPasswordRequest body) {
        return ResponseEntity.ok(passwordResetService.resetPassword(body));
    }
}
