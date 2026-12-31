package com.eyram.dev.church_project_spring.business.service;

import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.business.DTO.request.ParoisseAssignmentRequest;
import com.eyram.dev.church_project_spring.business.DTO.request.UserRequest;
import com.eyram.dev.church_project_spring.business.DTO.response.UserResponse;
import com.eyram.dev.church_project_spring.business.config.CacheConfig;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.enums.UserRole;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * Opérations administratives qui ne font pas partie du CRUD canonique des
 * paroisses : affectation d'administrateurs et statistiques globales.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ParoisseManagementService {

    private final ParoisseRepository paroisseRepository;
    private final EnhancedUserService userService;
    private final AdministrativeAuditService auditService;

    public UserResponse assignAdminToParoisse(
            UUID paroissePublicId,
            UserRequest userRequest,
            UUID assignedBy
    ) {
        Paroisse paroisse = findActiveParoisse(paroissePublicId);

        ParoisseAssignmentRequest assignment = ParoisseAssignmentRequest.builder()
                .paroisseId(paroisse.getPublicId())
                .roleParoisse("ADMIN")
                .build();

        UserRequest adminRequest = new UserRequest(
                userRequest.nom(),
                userRequest.prenom(),
                userRequest.username(),
                userRequest.email(),
                userRequest.telephone(),
                userRequest.password(),
                false,
                true,
                UserRole.ADMIN,
                List.of(assignment),
                null
        );

        UserResponse createdUser = userService.createUser(adminRequest, assignedBy);
        log.info(
                "Administrateur {} affecté à la paroisse {}",
                createdUser.publicId(),
                paroisse.getPublicId()
        );
        return createdUser;
    }

    /** Ouvre ou referme le suivi des équipes et le clergé ; refermer ne supprime rien. */
    @CacheEvict(cacheNames = CacheConfig.HORAIRES_PUBLIC_ACTIVES, allEntries = true)
    public void setLiturgyFollowUp(UUID paroissePublicId, boolean open) {
        Paroisse paroisse = findActiveParoisse(paroissePublicId);
        if (Boolean.TRUE.equals(paroisse.getIsSystem())) {
            throw new BusinessRuleException("Le modèle de la plateforme n’a pas d’équipes liturgiques.");
        }
        if (paroisse.isLiturgyFollowUp() == open) return;
        paroisse.setLiturgyFollowUp(open);
        paroisseRepository.save(paroisse);
        auditService.record(AdministrativeAuditService.PARISH_LITURGY_FOLLOW_UP, "PAROISSE",
                paroissePublicId, paroissePublicId, open ? "Ouvert à la paroisse" : "Fermé à la paroisse");
    }

    @Transactional(readOnly = true)
    public List<UserResponse> getParoisseAdmins(UUID paroissePublicId) {
        Paroisse paroisse = findActiveParoisse(paroissePublicId);
        return userService.getUsersByParoisse(paroisse.getPublicId()).stream()
                .filter(user -> UserRole.ADMIN.name().equals(user.role()))
                .toList();
    }

    @Transactional(readOnly = true)
    public long getActiveParoisseCount() {
        return paroisseRepository.countByStatusDelFalseAndIsActiveTrue();
    }

    private Paroisse findActiveParoisse(UUID publicId) {
        if (publicId == null) {
            throw new IllegalArgumentException("L'identifiant de la paroisse est obligatoire");
        }
        return paroisseRepository.findByPublicIdAndStatusDelFalse(publicId)
                .filter(paroisse -> Boolean.TRUE.equals(paroisse.getIsActive()))
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse non trouvée"));
    }
}
