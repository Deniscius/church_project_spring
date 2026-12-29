package com.eyram.dev.church_project_spring.business.service.impl;

import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.business.service.accounting.ReversementMailNotifier;
import com.eyram.dev.church_project_spring.business.DTO.request.ParoisseCoordonneesRequest;
import com.eyram.dev.church_project_spring.business.DTO.request.ParoisseRequest;
import com.eyram.dev.church_project_spring.business.DTO.response.AnnuaireParoisseResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.ParoissePublicResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.ParoisseResponse;
import com.eyram.dev.church_project_spring.business.entities.Doyenne;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.entities.ParoisseAccess;
import com.eyram.dev.church_project_spring.business.entities.User;
import com.eyram.dev.church_project_spring.business.enums.StatutTenant;
import com.eyram.dev.church_project_spring.business.mappers.ParoisseMapper;
import com.eyram.dev.church_project_spring.business.repositories.DoyenneRepository;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseAccessRepository;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.service.ParoisseService;
import com.eyram.dev.church_project_spring.business.service.email.EmailAddressService;
import com.eyram.dev.church_project_spring.documents.StoredFileService;
import com.eyram.dev.church_project_spring.business.utils.RibTogoValidator;
import com.eyram.dev.church_project_spring.business.utils.exception.AlreadyExistException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class ParoisseServiceImpl implements ParoisseService {

    private final ParoisseRepository paroisseRepository;
    private final ParoisseAccessRepository paroisseAccessRepository;
    private final DoyenneRepository doyenneRepository;
    private final ParoisseMapper paroisseMapper;
    private final TenantAccessService tenantAccessService;
    private final EmailAddressService emailAddressService;
    private final StoredFileService storedFileService;
    private final AdministrativeAuditService auditService;
    private final ReversementMailNotifier reversementMailNotifier;

    @Override
    public ParoisseResponse create(ParoisseRequest request) {
        ParoisseRequest normalizedRequest = normalize(request);

        if (!tenantAccessService.isGlobalUser()) {
            throw new AccessDeniedException("Seul un utilisateur global peut créer une paroisse");
        }

        Doyenne doyenne = findActiveDoyenne(normalizedRequest.doyennePublicId());

        boolean exists = paroisseRepository.existsByNomIgnoreCaseAndDoyenne_PublicIdAndStatusDelFalse(
                normalizedRequest.nom(),
                normalizedRequest.doyennePublicId()
        );

        if (exists) {
            throw new AlreadyExistException("Cette paroisse existe déjà dans ce doyenné");
        }

        Paroisse paroisse = paroisseMapper.dtoToModel(normalizedRequest);
        paroisse.setPublicId(UUID.randomUUID());
        paroisse.setStatusDel(false);
        // Entrée d'annuaire : la paroisse existe dans le doyenné mais n'est pas
        // encore cliente. L'inscription publique (ou l'activation comptable) la
        // fera passer en EN_ATTENTE_PAIEMENT puis ACTIVE — sans créer de tenant
        // gratuit, et sans cloner un catalogue pour une fiche encore inactive.
        paroisse.appliquerStatut(StatutTenant.PROSPECT);
        paroisse.setDoyenne(doyenne);
        paroisse.setEmail(emailAddressService.requireReachable(normalizedRequest.email()));

        return paroisseMapper.modelToDto(paroisseRepository.save(paroisse));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ParoisseResponse> getAll() {
        // Global : catalogue complet. Local : uniquement les paroisses auxquelles l'utilisateur a accès
        // (évite la fuite cross-tenant des RIB / contacts).
        if (tenantAccessService.isGlobalUser()) {
            return paroisseRepository.findAllByStatusDelFalseAndIsSystemFalseOrderByNomAsc()
                    .stream()
                    .map(paroisseMapper::modelToDto)
                    .toList();
        }
        User currentUser = tenantAccessService.getCurrentUser();
        return paroisseAccessRepository.findByUserAndActiveTrueAndStatusDelFalse(currentUser)
                .stream()
                .map(ParoisseAccess::getParoisse)
                .filter(p -> p != null && !Boolean.TRUE.equals(p.getStatusDel()))
                .sorted((a, b) -> String.CASE_INSENSITIVE_ORDER.compare(
                        a.getNom() != null ? a.getNom() : "",
                        b.getNom() != null ? b.getNom() : ""
                ))
                .map(paroisseMapper::modelToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ParoissePublicResponse> listPublicActives() {
        return paroisseRepository.findAllByStatusDelFalseAndIsActiveTrueAndIsSystemFalseOrderByNomAsc()
                .stream()
                .map(p -> new ParoissePublicResponse(
                        p.getPublicId(),
                        p.getNom(),
                        p.getAdresse(),
                        p.getIsActive(),
                        p.getDoyenne() != null ? p.getDoyenne().getPublicId() : null,
                        p.getDoyenne() != null ? p.getDoyenne().getNom() : null
                ))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AnnuaireParoisseResponse> getAnnuaireDisponible(UUID doyennePublicId) {
        if (doyennePublicId == null) {
            throw new IllegalArgumentException("Le doyenné est obligatoire");
        }
        return paroisseRepository
                .findAllByStatutTenantAndDoyenne_PublicIdAndStatusDelFalseAndIsSystemFalseOrderByNomAsc(
                        StatutTenant.PROSPECT, doyennePublicId)
                .stream()
                .map(p -> new AnnuaireParoisseResponse(p.getPublicId(), p.getNom(), p.getAdresse()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ParoisseResponse getByPublicId(UUID publicId) {
        Paroisse paroisse = findActiveParoisse(publicId);
        tenantAccessService.checkParoisseAccess(paroisse);
        return paroisseMapper.modelToDto(paroisse);
    }

    @Override
    public ParoisseResponse update(UUID publicId, ParoisseRequest request) {
        ParoisseRequest normalizedRequest = normalize(request);
        Paroisse paroisse = findActiveParoisse(publicId);

        tenantAccessService.checkParoisseAccess(paroisse);

        Doyenne doyenne = findActiveDoyenne(normalizedRequest.doyennePublicId());

        boolean exists = paroisseRepository
                .existsByNomIgnoreCaseAndDoyenne_PublicIdAndStatusDelFalseAndPublicIdNot(
                        normalizedRequest.nom(),
                        normalizedRequest.doyennePublicId(),
                        publicId
        );

        if (exists) {
            throw new AlreadyExistException("Une autre paroisse avec ce nom existe déjà dans ce doyenné");
        }

        String previousAccount = paroisse.getIbanOrRib();
        paroisseMapper.updateEntityFromDto(normalizedRequest, paroisse);
        paroisse.setDoyenne(doyenne);
        String email = normalizedRequest.email();
        if (!Objects.equals(email, normalizeEmail(paroisse.getEmail()))) {
            paroisse.setEmail(emailAddressService.requireReachable(email));
            paroisse.setEmailVerifiedAt(null);
        }

        Paroisse updatedParoisse = paroisseRepository.save(paroisse);
        reportBankAccountChange(updatedParoisse, previousAccount);
        return paroisseMapper.modelToDto(updatedParoisse);
    }

    @Override
    public ParoisseResponse updateCoordonnees(UUID publicId, ParoisseCoordonneesRequest request) {
        Paroisse paroisse = findActiveParoisse(publicId);
        tenantAccessService.checkParoisseAccess(paroisse);

        String email = normalizeEmail(request.email());
        if (email != null && !email.equalsIgnoreCase(paroisse.getEmail())) {
            throw new BusinessRuleException(
                    "Pour changer l'adresse e-mail de la paroisse, confirmez la nouvelle avec le code que nous y envoyons."
            );
        }
        String previousAccount = paroisse.getIbanOrRib();
        paroisse.setTelephone(blankToNull(request.telephone()));
        paroisse.setNomBanque(blankToNull(request.nomBanque()));
        paroisse.setTitulaireCompte(blankToNull(request.titulaireCompte()));
        paroisse.setIbanOrRib(requireValidRib(request.ibanOrRib(), request.nomBanque()));

        Paroisse updated = paroisseRepository.save(paroisse);
        reportBankAccountChange(updated, previousAccount);
        return paroisseMapper.modelToDto(updated);
    }

    /** Un changement de compte est inscrit au journal, sans le numéro, et signalé à la paroisse. */
    private void reportBankAccountChange(Paroisse paroisse, String previousAccount) {
        if (Objects.equals(blankToNull(previousAccount), blankToNull(paroisse.getIbanOrRib()))) {
            return;
        }
        auditService.record(AdministrativeAuditService.PARISH_BANK_ACCOUNT_CHANGED, "PAROISSE",
                paroisse.getPublicId(), paroisse.getPublicId(), "banque=" + paroisse.getNomBanque());
        reversementMailNotifier.notifyCompteBancaireModifie(paroisse);
    }

    @Override
    public ParoisseResponse updateLogo(UUID publicId, MultipartFile logo) {
        Paroisse paroisse = findActiveParoisse(publicId);
        tenantAccessService.checkParoisseAccess(paroisse);
        requireReceiptCustomizationAllowed(paroisse);

        String previous = paroisse.getLogoPath();
        String stored = storedFileService.storeParishLogo(logo, paroisse.getPublicId());
        paroisse.setLogoPath(stored);
        ParoisseResponse response = paroisseMapper.modelToDto(paroisseRepository.save(paroisse));
        if (StringUtils.hasText(previous) && !previous.equals(stored)) {
            storedFileService.deleteQuietly(previous);
        }
        return response;
    }

    @Override
    public ParoisseResponse removeLogo(UUID publicId) {
        Paroisse paroisse = findActiveParoisse(publicId);
        tenantAccessService.checkParoisseAccess(paroisse);
        requireReceiptCustomizationAllowed(paroisse);

        String previous = paroisse.getLogoPath();
        paroisse.setLogoPath(null);
        ParoisseResponse response = paroisseMapper.modelToDto(paroisseRepository.save(paroisse));
        storedFileService.deleteQuietly(previous);
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public Resource loadLogo(UUID publicId) {
        Paroisse paroisse = findActiveParoisse(publicId);
        tenantAccessService.checkParoisseAccess(paroisse);
        if (!StringUtils.hasText(paroisse.getLogoPath())) {
            throw new ResourceNotFoundException("Aucun logo configuré pour cette paroisse");
        }
        return storedFileService.loadAsResource(paroisse.getLogoPath());
    }

    @Override
    @Transactional(readOnly = true)
    public String logoContentType(UUID publicId) {
        Paroisse paroisse = findActiveParoisse(publicId);
        tenantAccessService.checkParoisseAccess(paroisse);
        if (!StringUtils.hasText(paroisse.getLogoPath())) {
            throw new ResourceNotFoundException("Aucun logo configuré pour cette paroisse");
        }
        return storedFileService.detectContentType(paroisse.getLogoPath());
    }

    /**
     * Personnalisation du reçu (logo) uniquement après validation / activation
     * du compte paroisse sur la plateforme.
     */
    private void requireReceiptCustomizationAllowed(Paroisse paroisse) {
        StatutTenant statut = paroisse.getStatutTenant();
        if (statut != StatutTenant.ACTIVE && statut != StatutTenant.EN_TOLERANCE) {
            throw new BusinessRuleException(
                    "La personnalisation du reçu est disponible après validation et activation du compte"
            );
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    @Override
    public void deleteByPublicId(UUID publicId) {
        Paroisse paroisse = findActiveParoisse(publicId);

        tenantAccessService.checkParoisseAccess(paroisse);

        paroisseAccessRepository.findByParoisseAndStatusDelFalse(paroisse)
                .forEach(access -> {
                    access.setActive(false);
                    access.setStatusDel(true);
                });
        paroisse.appliquerStatut(StatutTenant.RESILIEE);
        paroisse.setStatusDel(true);
        paroisseRepository.save(paroisse);
    }

    private Paroisse findActiveParoisse(UUID publicId) {
        if (publicId == null) {
            throw new IllegalArgumentException("L'identifiant de la paroisse est obligatoire");
        }
        return paroisseRepository.findByPublicIdAndStatusDelFalse(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse non trouvée"));
    }

    private Doyenne findActiveDoyenne(UUID publicId) {
        if (publicId == null) {
            throw new IllegalArgumentException("Le doyenné est obligatoire");
        }
        return doyenneRepository.findByPublicIdAndStatusDelFalse(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Doyenné non trouvé"));
    }

    private ParoisseRequest normalize(ParoisseRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("La requête paroisse est obligatoire");
        }

        return new ParoisseRequest(
                normalizeRequired(request.nom(), 2, 100,
                        "Le nom est obligatoire",
                        "Le nom doit contenir entre 2 et 100 caractères"),
                normalizeRequired(request.adresse(), 3, 200,
                        "L'adresse est obligatoire",
                        "L'adresse doit contenir entre 3 et 200 caractères"),
                normalizeEmail(request.email()),
                normalizeOptional(request.telephone(), 3, 50,
                        "Le téléphone doit contenir entre 3 et 50 caractères"),
                normalizeOptional(request.nomBanque(), 2, 120,
                        "Le nom de banque doit contenir entre 2 et 120 caractères"),
                normalizeOptional(request.titulaireCompte(), 2, 150,
                        "Le titulaire doit contenir entre 2 et 150 caractères"),
                normalizeOptionalRib(request.ibanOrRib(), request.nomBanque()),
                request.doyennePublicId()
        );
    }

    private String normalizeOptionalRib(String raw, String nomBanque) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return requireValidRib(raw, nomBanque);
    }

    private String requireValidRib(String raw, String nomBanque) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        RibTogoValidator.Result result = RibTogoValidator.validate(raw, nomBanque);
        if (!result.valid()) {
            throw new BusinessRuleException(result.message());
        }
        return result.normalized();
    }

    private String normalizeRequired(
            String value,
            int minLength,
            int maxLength,
            String requiredMessage,
            String lengthMessage
    ) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(requiredMessage);
        }
        String normalized = value.strip().replaceAll("\\s+", " ");
        validateLength(normalized, minLength, maxLength, lengthMessage);
        return normalized;
    }

    private String normalizeOptional(String value, int minLength, int maxLength, String lengthMessage) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.strip().replaceAll("\\s+", " ");
        validateLength(normalized, minLength, maxLength, lengthMessage);
        return normalized;
    }

    private String normalizeEmail(String email) {
        return emailAddressService.normalize(email);
    }

    private void validateLength(String value, int minLength, int maxLength, String message) {
        if (value.length() < minLength || value.length() > maxLength) {
            throw new IllegalArgumentException(message);
        }
    }
}
