package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.business.security.dto.JwtResponse;
import com.eyram.dev.church_project_spring.business.security.dto.LoginRequest;
import com.eyram.dev.church_project_spring.business.security.jwt.JwtUtils;
import com.eyram.dev.church_project_spring.business.utils.exception.AccountDisabledException;
import com.eyram.dev.church_project_spring.business.utils.exception.InvalidCredentialsException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationStampService stamps;
    private final LoginAttempts attempts;
    private final AuthenticationManager authenticationManager;
    private final JwtUtils jwtUtils;

    public JwtResponse login(LoginRequest request) {
        attempts.begin(request.username());
        try {
            stamps.invalidate(request.username());
            Authentication authentication =
                    authenticationManager.authenticate(
                            new UsernamePasswordAuthenticationToken(
                                    request.username(),
                                    request.password()
                            )
                    );

            UserDetailsImpl principal =
                    (UserDetailsImpl) authentication.getPrincipal();

            attempts.succeeded(request.username());
            String token = jwtUtils.generateToken(principal);

            return JwtResponse.from(token, principal);

        } catch (TenantAccessException ex) {

            throw new AccountDisabledException(ex.getMessage());

        } catch (UsernameNotFoundException | BadCredentialsException ex) {

            // Message volontairement générique.
            throw new InvalidCredentialsException(
                    "Identifiants incorrects"
            );

        } catch (DisabledException ex) {

            throw new AccountDisabledException(
                    "Compte désactivé. Contactez un administrateur."
            );
        }
    }
}
