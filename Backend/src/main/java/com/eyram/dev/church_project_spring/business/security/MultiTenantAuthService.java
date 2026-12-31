package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.entities.ParoisseAccess;
import com.eyram.dev.church_project_spring.business.entities.User;
import com.eyram.dev.church_project_spring.business.enums.UserRole;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseAccessRepository;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.business.security.dto.LoginRequest;
import com.eyram.dev.church_project_spring.business.security.dto.MultiTenantLoginResponse;
import com.eyram.dev.church_project_spring.business.security.jwt.JwtUtils;
import com.eyram.dev.church_project_spring.business.utils.exception.AccountDisabledException;
import com.eyram.dev.church_project_spring.business.utils.exception.InvalidCredentialsException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

/** Authentification tenant-aware avec validation stricte du périmètre global/local. */
@Slf4j
@Service
@RequiredArgsConstructor
public class MultiTenantAuthService {

    private static final String INVALID_LOCAL_ACCOUNT_MESSAGE =
            "Le compte doit être associé à une seule paroisse active. Contactez un administrateur.";

    private final AuthenticationStampService stamps;
    private final LoginAttempts attempts;
    private final AuthenticationManager authenticationManager;
    private final JwtUtils jwtUtils;
    private final UserRepository userRepository;
    private final ParoisseAccessRepository paroisseAccessRepository;

    @Transactional(readOnly = true)
    public MultiTenantLoginResponse loginMultiTenant(LoginRequest request) {
        if (request == null || request.username() == null || request.username().isBlank()) {
            throw new InvalidCredentialsException("Identifiants incorrects");
        }

        String username = request.username().strip().toLowerCase(Locale.ROOT);
        log.info("Authentication attempt for user: {}", maskIdentifier(username));

        attempts.begin(username);
        try {
            stamps.invalidate(request.username());
            Authentication authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(username, request.password())
            );
            UserDetailsImpl principal = (UserDetailsImpl) authentication.getPrincipal();

            User user = userRepository.findByUsernameIgnoreCaseAndStatusDelFalse(principal.getUsername())
                    .orElseThrow(() -> new InvalidCredentialsException("Identifiants incorrects"));

            validateAuthenticatedUser(user);

            List<ParoisseAccess> eligibleAccesses = findEligibleParoisseAccesses(user);
            List<ParoisseAccess> responseAccesses = resolveResponseAccesses(user, eligibleAccesses);
            List<MultiTenantLoginResponse.ParoisseAccessDto> paroissesDtos = responseAccesses.stream()
                    .map(this::mapParoisseAccess)
                    .toList();
            MultiTenantLoginResponse.ParoisseAccessDto selectedParoisse =
                    paroissesDtos.isEmpty() ? null : paroissesDtos.get(0);

            attempts.succeeded(username);
            String token = jwtUtils.generateToken(principal);

            return MultiTenantLoginResponse.builder()
                    .token(token)
                    .user(mapUser(user, responseAccesses))
                    .paroisses(paroissesDtos)
                    .selectedParoisse(selectedParoisse)
                    .build();

        } catch (BadCredentialsException ex) {
            log.warn("Failed authentication attempt for user: {} - Bad credentials", maskIdentifier(request.username()));
            throw new InvalidCredentialsException("Identifiants incorrects");
        } catch (DisabledException ex) {
            log.warn("Authentication attempt for disabled account: {}", maskIdentifier(request.username()));
            throw new AccountDisabledException("Compte désactivé. Contactez un administrateur.");
        } catch (InvalidCredentialsException | AccountDisabledException ex) {
            throw ex;
        } catch (AuthenticationServiceException ex) {
            log.error("Authentication provider failure for user: {}", maskIdentifier(request.username()), ex);
            throw ex;
        }
    }

    @Transactional(readOnly = true)
    public MultiTenantLoginResponse currentSession(UserDetailsImpl principal) {
        if (principal == null) {
            throw new InvalidCredentialsException("Session expirée");
        }
        User user = userRepository.findByUsernameIgnoreCaseAndStatusDelFalse(principal.getUsername())
                .orElseThrow(() -> new InvalidCredentialsException("Session expirée"));
        validateAuthenticatedUser(user);

        List<ParoisseAccess> eligibleAccesses = findEligibleParoisseAccesses(user);
        List<ParoisseAccess> responseAccesses = resolveResponseAccesses(user, eligibleAccesses);
        List<MultiTenantLoginResponse.ParoisseAccessDto> paroissesDtos = responseAccesses.stream()
                .map(this::mapParoisseAccess)
                .toList();
        MultiTenantLoginResponse.ParoisseAccessDto selectedParoisse =
                paroissesDtos.isEmpty() ? null : paroissesDtos.get(0);

        return MultiTenantLoginResponse.builder()
                .token(null)
                .user(mapUser(user, responseAccesses))
                .paroisses(paroissesDtos)
                .selectedParoisse(selectedParoisse)
                .build();
    }

    private MultiTenantLoginResponse.UserInfoDto mapUser(User user, List<ParoisseAccess> accesses) {
        return MultiTenantLoginResponse.UserInfoDto.builder()
                .publicId(user.getPublicId())
                .nom(user.getNom())
                .prenom(user.getPrenom())
                .username(user.getUsername())
                .role(user.getRole().name())
                .permissions(effectivePermissions(user, accesses))
                .isGlobal(user.getIsGlobal())
                .stageFin(user.getStageFin())
                .build();
    }

    /**
     * Une rubrique que la plateforme n'a pas ouverte à la paroisse ne donne aucun droit.
     * Sans le suivi des équipes, seuls ceux qui règlent les horaires tiennent le planning.
     */
    private static List<String> effectivePermissions(User user, List<ParoisseAccess> accesses) {
        var permissions = new java.util.TreeSet<>(RolePermissions.authoritiesFor(user.getRole()));
        boolean followUp = Boolean.TRUE.equals(user.getIsGlobal())
                || accesses.stream().anyMatch(access -> access.getParoisse().isLiturgyFollowUp());
        if (!followUp) {
            permissions.remove(Permission.LITURGY_VALIDATE.authority());
            if (!permissions.contains(Permission.SCHEDULE_MANAGE.authority())) {
                permissions.remove(Permission.LITURGY_MANAGE.authority());
            }
        }
        if (accesses.stream().noneMatch(access -> access.getParoisse().isParishLife())) {
            permissions.remove(Permission.AGENDA_READ.authority());
            permissions.remove(Permission.PROGRAM_VALIDATE.authority());
        }
        if (accesses.stream().noneMatch(access -> access.getParoisse().isCatechism())) {
            permissions.removeAll(List.of(Permission.CATECHISM_TEACH.authority(),
                    Permission.CATECHISM_MANAGE.authority(), Permission.CATECHISM_ADMIT.authority()));
        }
        return List.copyOf(permissions);
    }

    private void validateAuthenticatedUser(User user) {
        if (!Boolean.TRUE.equals(user.getIsActive())) {
            throw new AccountDisabledException("Compte désactivé. Contactez un administrateur.");
        }
        if (user.isStageTermine()) {
            throw new AccountDisabledException(user.getRole() == UserRole.SECRETAIRE
                    ? "Votre période de stage est terminée. Adressez-vous à l'administrateur de la paroisse."
                    : "Votre accès à cette paroisse est terminé. Adressez-vous à l'administrateur de la paroisse."
            );
        }
        if (user.getRole() == null) {
            throw new AccountDisabledException(
                    "Le compte ne possède aucun rôle valide. Contactez un administrateur."
            );
        }

        boolean platformRole = user.getRole() == UserRole.SUPER_ADMIN
                || user.getRole() == UserRole.COMPTABLE;
        boolean global = Boolean.TRUE.equals(user.getIsGlobal());
        if (platformRole != global) {
            log.error(
                    "Security configuration mismatch for user {}: role={}, isGlobal={}",
                    user.getUsername(), user.getRole(), user.getIsGlobal()
            );
            throw new AccountDisabledException(
                    "Configuration de sécurité du compte invalide. Contactez un administrateur."
            );
        }
    }

    private List<ParoisseAccess> findEligibleParoisseAccesses(User user) {
        return paroisseAccessRepository
                .findByUserAndActiveTrueAndStatusDelFalse(user)
                .stream()
                .filter(access -> access != null && access.getRoleParoisse() != null)
                .filter(access -> isActiveParoisse(access.getParoisse()))
                .toList();
    }

    private List<ParoisseAccess> resolveResponseAccesses(User user, List<ParoisseAccess> eligibleAccesses) {
        if (Boolean.TRUE.equals(user.getIsGlobal())) {
            if (!eligibleAccesses.isEmpty()) {
                log.warn(
                        "Global user {} has {} parish assignment(s); they are ignored during login",
                        user.getUsername(), eligibleAccesses.size()
                );
            }
            return List.of();
        }

        if (eligibleAccesses.size() != 1) {
            log.warn(
                    "Local user {} has {} eligible active parish assignment(s)",
                    user.getUsername(), eligibleAccesses.size()
            );
            throw new AccountDisabledException(INVALID_LOCAL_ACCOUNT_MESSAGE);
        }
        return eligibleAccesses;
    }

    private boolean isActiveParoisse(Paroisse paroisse) {
        return paroisse != null
                && Boolean.TRUE.equals(paroisse.getIsActive())
                && !Boolean.TRUE.equals(paroisse.getStatusDel());
    }

    private MultiTenantLoginResponse.ParoisseAccessDto mapParoisseAccess(ParoisseAccess access) {
        return MultiTenantLoginResponse.ParoisseAccessDto.builder()
                .paroisseId(access.getParoisse().getPublicId())
                .paroisseNom(access.getParoisse().getNom())
                .adresse(access.getParoisse().getAdresse())
                .liturgyFollowUp(access.getParoisse().isLiturgyFollowUp())
                .parishLife(access.getParoisse().isParishLife())
                .catechism(access.getParoisse().isCatechism())
                .roleParoisse(access.getRoleParoisse().name())
                .active(access.getActive())
                .subscriptionExpiresAt(access.getParoisse().getSubscriptionExpiresAt())
                .build();
    }
    private static String maskIdentifier(String value) {
        if (value == null || value.isBlank()) {
            return "[absent]";
        }
        String normalized = value.strip();
        int visible = Math.min(2, normalized.length());
        return normalized.substring(0, visible) + "***";
    }

}
