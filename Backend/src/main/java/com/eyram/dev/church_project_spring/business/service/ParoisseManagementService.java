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

    /** Une nouveauté se montre d'abord à une paroisse, puis aux autres. */
    public enum Feature {
        LITURGY_FOLLOW_UP(AdministrativeAuditService.PARISH_LITURGY_FOLLOW_UP, Paroisse::isLiturgyFollowUp, Paroisse::setLiturgyFollowUp),
        PARISH_LIFE(AdministrativeAuditService.PARISH_LIFE_OPENED, Paroisse::isParishLife, Paroisse::setParishLife),
        CATECHISM(AdministrativeAuditService.PARISH_CATECHISM_OPENED, Paroisse::isCatechism, Paroisse::setCatechism);

        private final String action;
        private final java.util.function.Predicate<Paroisse> opened;
        private final java.util.function.BiConsumer<Paroisse, Boolean> change;

        Feature(String action, java.util.function.Predicate<Paroisse> opened, java.util.function.BiConsumer<Paroisse, Boolean> change) {
            this.action = action;
            this.opened = opened;
            this.change = change;
        }
    }

    /** Ouvre ou referme une rubrique ; refermer ne supprime rien. */
    @CacheEvict(cacheNames = CacheConfig.HORAIRES_PUBLIC_ACTIVES, allEntries = true)
    public void setFeature(UUID paroissePublicId, Feature feature, boolean open) {
        Paroisse paroisse = findActiveParoisse(paroissePublicId);
        if (Boolean.TRUE.equals(paroisse.getIsSystem())) {
            throw new BusinessRuleException("Ce réglage ne concerne pas le modèle de la plateforme.");
        }
        if (feature.opened.test(paroisse) == open) return;
        feature.change.accept(paroisse, open);
        paroisseRepository.save(paroisse);
        auditService.record(feature.action, "PAROISSE",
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
