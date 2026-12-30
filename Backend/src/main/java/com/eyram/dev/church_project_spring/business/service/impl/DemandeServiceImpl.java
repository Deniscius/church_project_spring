package com.eyram.dev.church_project_spring.business.service.impl;

import com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope;
import com.eyram.dev.church_project_spring.business.DTO.request.DemandeRequest;
import com.eyram.dev.church_project_spring.business.DTO.request.DemandeIntentionRequest;
import com.eyram.dev.church_project_spring.business.DTO.request.DemandeValidationRequest;
import com.eyram.dev.church_project_spring.business.DTO.response.DemandeParoisseStatsResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.DemandeResponse;
import com.eyram.dev.church_project_spring.shared.PageResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.UnpaidApproachingResponse;
import com.eyram.dev.church_project_spring.business.entities.*;
import com.eyram.dev.church_project_spring.business.enums.ModePaiement;
import com.eyram.dev.church_project_spring.business.enums.NatureForfaitEnum;
import com.eyram.dev.church_project_spring.business.enums.StatutDemandeEnum;
import com.eyram.dev.church_project_spring.business.enums.StatutPaiementEnum;
import com.eyram.dev.church_project_spring.business.enums.StatutValidationEnum;
import com.eyram.dev.church_project_spring.business.enums.VueDemandesEnum;
import com.eyram.dev.church_project_spring.business.config.CacheConfig;
import com.eyram.dev.church_project_spring.business.service.cache.ParishResponseCache;
import com.eyram.dev.church_project_spring.business.config.DemandePaymentProperties;
import com.eyram.dev.church_project_spring.business.mappers.DemandeMapper;
import com.eyram.dev.church_project_spring.business.repositories.*;
import com.eyram.dev.church_project_spring.business.repositories.projection.DemandeParoisseStatsProjection;
import com.eyram.dev.church_project_spring.business.security.Permission;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.service.DemandePaymentEligibilityService;
import com.eyram.dev.church_project_spring.business.service.DemandeService;
import com.eyram.dev.church_project_spring.business.utils.BusinessCodeGenerator;
import com.eyram.dev.church_project_spring.business.utils.FideleNameUtils;
import com.eyram.dev.church_project_spring.business.utils.ForfaitDureeLabels;
import com.eyram.dev.church_project_spring.business.utils.IntentionTextUtils;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.business.utils.exception.TrackingIdNotFoundException;
import com.eyram.dev.church_project_spring.business.service.caisse.AuteurGuichet;
import com.eyram.dev.church_project_spring.business.service.caisse.AuteursGuichet;
import lombok.RequiredArgsConstructor;
import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class DemandeServiceImpl implements DemandeService {

    /** Identité anonyme lorsqu'un fidèle ne renseigne pas nom / prénom. */
    static final String DEFAULT_FIDELE_NAME = FideleNameUtils.DEFAULT;

    private static final String SYSTEM_UNPAID_CANCEL_ACTOR =
            "Système — impayé avant célébration";
    private static final String SYSTEM_AUTO_VALIDATION_ACTOR =
            "Système — validation non requise";


    /** Intervalle minimum entre deux rappels (le cron tourne toutes les 6 h). */
    private static final long REMINDER_MIN_HOURS = 5;

    /** Lettres Unicode, espaces, tirets et apostrophes uniquement. */
    private static final Pattern PERSON_NAME_PATTERN =
            Pattern.compile("^[\\p{L}]+(?:[\\s'\\-]+[\\p{L}]+)*$");

    private final AdministrativeAuditService auditService;
    private final DemandeRepository demandeRepository;
    private final ParoisseRepository paroisseRepository;
    private final TypeDemandeRepository typeDemandeRepository;
    private final ForfaitTarifRepository forfaitTarifRepository;
    private final HoraireRepository horaireRepository;
    private final UserRepository userRepository;
    private final DemandeMapper demandeMapper;
    private final TypePaiementRepository typePaiementRepository;
    private final FactureRepository factureRepository;
    private final DetailsPaiementRepository detailsPaiementRepository;
    private final DemandeDateRepository demandeDateRepository;
    private final DashboardUnpaidRepository dashboardUnpaidRepository;
    private final DemandeListeRepository demandeListeRepository;
    private final TenantAccessService tenantAccessService;
    private final DemandePaymentEligibilityService demandePaymentEligibilityService;
    private final DemandePaymentProperties demandePaymentProperties;
    private final Clock clock;
    private final com.eyram.dev.church_project_spring.business.service.DemandeNotifier notifier;
    private final ParishResponseCache responseCache;
    private final DemandeResponseAssembler assembler;
    private final DemandeDatesPlanner planner;
    private final DemandeEmails emails;
    private final AuteursGuichet auteursGuichet;

    @Override
    @com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope
    public DemandeResponse create(DemandeRequest request) {
        return create(request, null);
    }

    @Override
    @com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope
    public DemandeResponse create(DemandeRequest request, AuteurGuichet auteur) {
        try (LecturesDepot lectures = LecturesDepot.ouvrir()) {
            return deposer(request, auteur);
        }
    }

    private static UUID currentUserId() {
        var authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return authentication != null
                && authentication.getPrincipal() instanceof com.eyram.dev.church_project_spring.business.security.UserDetailsImpl user
                ? user.getPublicId() : null;
    }

    private DemandeResponse deposer(DemandeRequest request, AuteurGuichet transmis) {

        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(request.paroissePublicId())
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        requireActive(Boolean.TRUE.equals(paroisse.getIsActive()), "Cette paroisse n'accepte plus de nouvelles demandes");

        TypeDemande typeDemande = typeDemandeRepository.findByPublicIdAndStatusDelFalse(request.typeDemandePublicId())
                .orElseThrow(() -> new ResourceNotFoundException("Type de demande introuvable"));
        requireActive(Boolean.TRUE.equals(typeDemande.getIsActive()), "Ce type de demande n'est plus disponible");

        validateTypeDemandeParoisse(typeDemande, paroisse);

        ForfaitTarif forfaitTarif = forfaitTarifRepository.findByPublicIdAndStatusDelFalse(request.forfaitTarifPublicId())
                .orElseThrow(() -> new ResourceNotFoundException("Forfait tarif introuvable"));
        requireActive(Boolean.TRUE.equals(forfaitTarif.getIsActive()), "Ce forfait n'est plus disponible");

        if (!forfaitTarif.getTypeDemande().getPublicId().equals(typeDemande.getPublicId())) {
            throw new IllegalArgumentException("Le forfait ne correspond pas au type de demande");
        }

        Horaire horaire = null;
        if (request.horairePublicId() != null) {
            horaire = horaireRepository.findByPublicIdAndStatusDelFalse(request.horairePublicId())
                    .orElseThrow(() -> new ResourceNotFoundException("Horaire introuvable"));
            requireActive(Boolean.TRUE.equals(horaire.getIsActive()), "Cet horaire n'est plus disponible");

            if (!horaire.getParoisse().getPublicId().equals(paroisse.getPublicId())) {
                throw new IllegalArgumentException("L'horaire ne correspond pas à la paroisse choisie");
            }
        }

        // Tarif selon le jour / nature d'honoraire du créneau (NORMALE vs DOMINICALE…).
        forfaitTarif = planner.resolveForfaitForCelebrationDay(typeDemande, forfaitTarif, request, horaire);

        // Le compte vient de la session, jamais de ce qu'écrit le visiteur.
        User user = request.userPublicId() == null || !request.userPublicId().equals(currentUserId()) ? null
                : userRepository.findByPublicIdAndStatusDelFalse(request.userPublicId()).orElse(null);

        validateSpecialeContact(request, forfaitTarif);
        planner.validateDates(request, forfaitTarif);
        if (ForfaitDureeLabels.isMultiCelebration(forfaitTarif.getNombreCelebration())) {
            if (!planner.hasCelebrationSlots(request)) {
                throw new BusinessRuleException(
                        "Chaque date du "
                                + ForfaitDureeLabels.labelFor(forfaitTarif.getNombreCelebration())
                                + " doit avoir un créneau adapté au jour de célébration"
                );
            }
            planner.validateCelebrationSlots(request, paroisse, typeDemande, forfaitTarif);
            // Horaire « principal » = 1er créneau (compat affichages legacy).
            horaire = planner.resolveFirstSlotHoraire(request, paroisse);
        } else {
            planner.validateHoraire(request.heurePersonnalisee(), horaire, forfaitTarif);
            planner.validateCelebrationSchedule(request, horaire, typeDemande, forfaitTarif);
        }

        TypePaiement typePaiement = typePaiementRepository.findByPublicIdAndStatusDelFalse(request.typePaiementPublicId())
                .orElseThrow(() -> new ResourceNotFoundException("Type de paiement introuvable"));
        requireCashAtParish(typePaiement, paroisse);

        String intention = IntentionTextUtils.requireValid(request.intention());

        Demande demande = demandeMapper.dtoToModel(request);
        demande.setIntention(intention);
        applyFideleIdentity(demande, request);
        demande.setParoisse(paroisse);
        demande.setTypeDemande(typeDemande);
        demande.setForfaitTarif(forfaitTarif);
        demande.setHoraire(horaire);
        demande.setUser(user);
        AuteurGuichet auteur = transmis != null ? transmis : auteursGuichet.auGuichet(paroisse).orElse(null);
        if (auteur != null) {
            demande.setEnregistreParPublicId(auteur.publicId());
            demande.setEnregistreParNom(auteur.nom());
        }
        demande.setTypePaiement(typePaiement);
        demande.setMontant(forfaitTarif.getMontantForfait());
        demande.setCodeSuivie(generateTrackingCode(paroisse));

        applyInitialStatuses(demande, forfaitTarif);

        Demande savedDemande = demandeRepository.save(demande);

        planner.generateDemandeDates(savedDemande, request, typeDemande, forfaitTarif);

        Facture facture = new Facture();
        facture.setDemande(savedDemande);
        facture.setMontant(toFactureMontant(savedDemande.getMontant()));
        facture.setStatutPaiement(savedDemande.getStatutPaiement());
        facture.setDatePaiement(null);
        facture.setRefFacture(generateFactureReference(paroisse));

        factureRepository.save(facture);

        auditDemand("DEMAND_CREATED", savedDemande);
        notifier.created(savedDemande, savedDemande.getStatutValidation() == StatutValidationEnum.EN_ATTENTE);
        return assembler.toResponse(savedDemande);
    }

    @Override
    public DemandeResponse update(UUID publicId, DemandeRequest request) {

        Demande existingDemande = demandeRepository.findByPublicIdAndStatusDelFalse(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande introuvable"));

        tenantAccessService.checkParoisseAccess(existingDemande.getParoisse());

        if (existingDemande.getStatutDemande() == StatutDemandeEnum.ANNULEE
                || existingDemande.getStatutDemande() == StatutDemandeEnum.REJETEE
                || existingDemande.getStatutDemande() == StatutDemandeEnum.TERMINEE) {
            throw new BusinessRuleException(
                    "Cette demande est dans un état définitif et ne peut plus être restructurée"
            );
        }
        if (existingDemande.getStatutPaiement() == StatutPaiementEnum.PAYE) {
            throw new BusinessRuleException(
                    "Une demande payée ne peut plus changer de paroisse, forfait, montant ou dates"
            );
        }
        if (existingDemande.getStatutPaiement() == StatutPaiementEnum.EN_ATTENTE) {
            throw new BusinessRuleException(
                    "Une session de paiement est en cours. Attendez son expiration avant de modifier la demande"
            );
        }
        boolean hasCelebratedSlot = demandeDateRepository
                .findByDemande_IdAndStatusDelFalse(existingDemande.getId())
                .stream()
                .anyMatch(date -> Boolean.TRUE.equals(date.getCelebre()));
        if (hasCelebratedSlot) {
            throw new BusinessRuleException(
                    "Une demande comportant une célébration confirmée ne peut plus être restructurée"
            );
        }

        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(request.paroissePublicId())
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        requireActive(Boolean.TRUE.equals(paroisse.getIsActive()),
                "Cette paroisse n'accepte plus de modifications de demandes");

        tenantAccessService.checkParoisseAccess(paroisse);

        if (!existingDemande.getParoisse().getPublicId().equals(paroisse.getPublicId())) {
            throw new BusinessRuleException(
                    "Une demande ne peut pas être transférée vers une autre paroisse"
            );
        }

        TypeDemande typeDemande = typeDemandeRepository.findByPublicIdAndStatusDelFalse(request.typeDemandePublicId())
                .orElseThrow(() -> new ResourceNotFoundException("Type de demande introuvable"));
        requireActive(Boolean.TRUE.equals(typeDemande.getIsActive()),
                "Ce type de demande n'est plus disponible");

        validateTypeDemandeParoisse(typeDemande, paroisse);

        ForfaitTarif forfaitTarif = forfaitTarifRepository.findByPublicIdAndStatusDelFalse(request.forfaitTarifPublicId())
                .orElseThrow(() -> new ResourceNotFoundException("Forfait tarif introuvable"));
        requireActive(Boolean.TRUE.equals(forfaitTarif.getIsActive()),
                "Ce forfait n'est plus disponible");

        if (!forfaitTarif.getTypeDemande().getPublicId().equals(typeDemande.getPublicId())) {
            throw new IllegalArgumentException("Le forfait ne correspond pas au type de demande");
        }

        Horaire horaire = null;
        if (request.horairePublicId() != null) {
            horaire = horaireRepository.findByPublicIdAndStatusDelFalse(request.horairePublicId())
                    .orElseThrow(() -> new ResourceNotFoundException("Horaire introuvable"));
            requireActive(Boolean.TRUE.equals(horaire.getIsActive()),
                    "Cet horaire n'est plus disponible");

            if (!horaire.getParoisse().getPublicId().equals(paroisse.getPublicId())) {
                throw new IllegalArgumentException("L'horaire ne correspond pas à la paroisse choisie");
            }
        }

        forfaitTarif = planner.resolveForfaitForCelebrationDay(typeDemande, forfaitTarif, request, horaire);

        User user = existingDemande.getUser();

        validateSpecialeContact(request, forfaitTarif);
        planner.validateDates(request, forfaitTarif);
        if (ForfaitDureeLabels.isMultiCelebration(forfaitTarif.getNombreCelebration())) {
            if (!planner.hasCelebrationSlots(request)) {
                throw new BusinessRuleException(
                        "Chaque date du "
                                + ForfaitDureeLabels.labelFor(forfaitTarif.getNombreCelebration())
                                + " doit avoir un créneau adapté au jour de célébration"
                );
            }
            planner.validateCelebrationSlots(request, paroisse, typeDemande, forfaitTarif);
            horaire = planner.resolveFirstSlotHoraire(request, paroisse);
        } else {
            planner.validateHoraire(request.heurePersonnalisee(), horaire, forfaitTarif);
            planner.validateCelebrationSchedule(request, horaire, typeDemande, forfaitTarif);
        }

        TypePaiement typePaiement = typePaiementRepository.findByPublicIdAndStatusDelFalse(request.typePaiementPublicId())
                .orElseThrow(() -> new ResourceNotFoundException("Type de paiement introuvable"));

        NatureForfaitEnum previousNature = existingDemande.getForfaitTarif() != null
                ? existingDemande.getForfaitTarif().getNatureForfait()
                : null;

        String intention = IntentionTextUtils.requireValid(request.intention());

        demandeMapper.updateEntityFromDto(request, existingDemande);
        existingDemande.setIntention(intention);
        applyFideleIdentity(existingDemande, request);
        existingDemande.setParoisse(paroisse);
        existingDemande.setTypeDemande(typeDemande);
        existingDemande.setForfaitTarif(forfaitTarif);
        existingDemande.setHoraire(horaire);
        existingDemande.setUser(user);
        existingDemande.setTypePaiement(typePaiement);
        existingDemande.setMontant(forfaitTarif.getMontantForfait());

        // Ne jamais réinitialiser le statut de paiement à la mise à jour.
        // Recalculer uniquement la validation si la nature du forfait change.
        if (previousNature != forfaitTarif.getNatureForfait()) {
            applyValidationStatuses(existingDemande, forfaitTarif);
        }

        Demande updatedDemande = demandeRepository.save(existingDemande);

        planner.refreshDemandeDates(updatedDemande, request, typeDemande, forfaitTarif);

        Facture facture = factureRepository.findByDemandePublicIdAndStatusDelFalse(publicId)
                .orElse(null);

        if (facture != null) {
            facture.setMontant(toFactureMontant(updatedDemande.getMontant()));
            factureRepository.save(facture);
        }

        auditDemand("DEMAND_UPDATED", updatedDemande);
        return assembler.toResponse(updatedDemande);
    }

    @Override
    public DemandeResponse updateIntention(UUID publicId, DemandeIntentionRequest request) {
        String intention = IntentionTextUtils.requireValid(request == null ? null : request.intention());

        Demande demande = demandeRepository.findByPublicIdAndStatusDelFalse(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande introuvable"));
        tenantAccessService.checkParoisseAccess(demande.getParoisse());

        demande.setIntention(intention);
        Demande saved = demandeRepository.save(demande);
        auditDemand("DEMAND_INTENTION_UPDATED", saved);
        return assembler.toResponse(saved);
    }

    @Override
    @com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope
    public DemandeResponse updateTypePaiementByCodeSuivie(String codeSuivie, UUID typePaiementPublicId) {
        if (codeSuivie == null || codeSuivie.isBlank()) {
            throw new BusinessRuleException("Le code de suivi est obligatoire");
        }
        if (typePaiementPublicId == null) {
            throw new BusinessRuleException("Le type de paiement est obligatoire");
        }

        String code = BusinessCodeGenerator.normalizeDemandeTrackingCode(codeSuivie);
        Demande demande = demandeRepository.findByCodeSuivieAndStatusDelFalse(code)
                .or(() -> demandeRepository.findByCodeSuivieAndStatusDelFalse(codeSuivie.trim()))
                .orElseThrow(() -> new TrackingIdNotFoundException("Demande introuvable pour ce code de suivi"));

        if (demande.getStatutPaiement() == StatutPaiementEnum.PAYE) {
            throw new BusinessRuleException("Le mode de paiement ne peut plus être modifié : la demande est déjà payée");
        }
        if (demande.getStatutDemande() == StatutDemandeEnum.ANNULEE
                || demande.getStatutDemande() == StatutDemandeEnum.REJETEE) {
            throw new BusinessRuleException("Cette demande n'accepte plus de changement de paiement");
        }

        TypePaiement typePaiement = typePaiementRepository.findByPublicIdAndStatusDelFalse(typePaiementPublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Type de paiement introuvable"));

        // Suivi public : uniquement les modes en ligne (pas d'espèces / comptant).
        if (typePaiement.getMode() == ModePaiement.ESPECES) {
            throw new BusinessRuleException(
                    "Le paiement au comptant n'est pas disponible via le suivi en ligne. "
                            + "Choisissez TMoney, Flooz ou carte."
            );
        }

        demande.setTypePaiement(typePaiement);
        // Le changement de mode remet le statut local en attente de nouveau règlement.
        if (demande.getStatutPaiement() == StatutPaiementEnum.EN_ATTENTE) {
            demande.setStatutPaiement(StatutPaiementEnum.NON_PAYE);
        }

        Demande saved = demandeRepository.save(demande);
        auditDemand("DEMAND_PAYMENT_MODE_CHANGED", saved);
        return assembler.toResponse(saved);
    }

    @Override
    public DemandeResponse updateValidation(UUID publicId, DemandeValidationRequest request) {
        if (request == null || request.statut() == null) {
            throw new BusinessRuleException("Le statut de validation est obligatoire");
        }
        if (request.statut() == StatutValidationEnum.EN_ATTENTE) {
            throw new BusinessRuleException(
                    "Une validation doit être acceptée ou rejetée"
            );
        }

        Demande demande = demandeRepository.findByPublicIdAndStatusDelFalse(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande introuvable"));
        tenantAccessService.checkParoisseAccess(demande.getParoisse());

        if (!demandePaymentEligibilityService.requiresValidation(demande)) {
            throw new BusinessRuleException(
                    "La validation manuelle est réservée aux demandes spéciales"
            );
        }

        if (demande.getStatutDemande() == StatutDemandeEnum.ANNULEE) {
            throw new BusinessRuleException("Une demande annulée ne peut plus être validée ou rejetée");
        }
        if (demande.getStatutDemande() == StatutDemandeEnum.TERMINEE) {
            throw new BusinessRuleException("Une demande terminée ne peut plus changer de validation");
        }
        if (request.statut() == StatutValidationEnum.REJETEE
                && demande.getStatutPaiement() == StatutPaiementEnum.PAYE) {
            throw new BusinessRuleException(
                    "Une demande payée ne peut pas être rejetée sans procédure de remboursement"
            );
        }

        User validator = tenantAccessService.getCurrentUser();
        boolean nouvelleReponse = demande.getStatutValidation() != request.statut();
        demande.setStatutValidation(request.statut());
        demande.setStatutDemande(
                request.statut() == StatutValidationEnum.VALIDEE
                        ? StatutDemandeEnum.VALIDEE
                        : StatutDemandeEnum.REJETEE
        );
        demande.setValidateBy(validator.getFullName());

        Demande saved = demandeRepository.save(demande);
        auditDemand("DEMAND_VALIDATION_UPDATED", saved);
        if (nouvelleReponse) {
            emails.sendAnswer(saved);
        }
        return assembler.toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public DemandeResponse getByPublicId(UUID publicId) {
        Demande demande = demandeRepository.findByPublicIdWithAssociationsIncludingDeleted(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande introuvable"));

        tenantAccessService.checkParoisseAccess(demande.getParoisse());

        return assembler.toResponse(demande);
    }

    @Override
    @Transactional(readOnly = true)
    @com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope
    public DemandeResponse getByCodeSuivie(String codeSuivie) {
        String code = BusinessCodeGenerator.normalizeDemandeTrackingCode(codeSuivie);
        Demande demande = demandeRepository.findByCodeSuivieWithAssociations(code)
                .or(() -> demandeRepository.findByCodeSuivieWithAssociations(
                        codeSuivie == null ? "" : codeSuivie.trim()))
                .orElseThrow(() -> new TrackingIdNotFoundException("Code de suivi introuvable"));

        return assembler.toResponse(demande);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<DemandeResponse> getAllPaged(int page, int size, boolean includeDeleted, String recherche) {
        if (!tenantAccessService.isGlobalUser()) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Réservé à l’équipe plateforme (comptable / super admin)"
            );
        }
        if (includeDeleted) {
            tenantAccessService.requireIncludeDeletedDemandes();
        }

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        if (org.springframework.util.StringUtils.hasText(recherche)) {
            PageResponse<UUID> ids = demandeListeRepository.findPlatform(recherche, includeDeleted, safePage, safeSize);
            return PageResponse.of(
                    dansLOrdre(ids.content(), demandeRepository::findForPlatformAudit),
                    safePage, safeSize, ids.totalElements());
        }
        PageRequest pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Demande> demandePage = includeDeleted
                ? demandeRepository.findAllForPlatformAudit(pageable)
                : demandeRepository.findActiveForPlatformAudit(pageable);
        return PageResponse.of(
                assembler.toResponses(demandePage.getContent()),
                safePage,
                safeSize,
                demandePage.getTotalElements()
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<DemandeResponse> getByParoisse(UUID paroissePublicId) {
        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(paroissePublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));

        tenantAccessService.checkParoisseAccess(paroisse);

        return assembler.toResponses(demandeRepository.findByParoisseWithAssociations(paroisse));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<DemandeResponse> getByParoissePaged(UUID paroissePublicId, int page, int size) {
        return getByParoissePaged(paroissePublicId, page, size, false);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<DemandeResponse> getByParoissePaged(
            UUID paroissePublicId,
            int page,
            int size,
            boolean includeDeleted
    ) {
        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(paroissePublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        tenantAccessService.checkParoisseAccess(paroisse);

        if (includeDeleted) {
            tenantAccessService.requireIncludeDeletedDemandes();
        }

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);

        // Les archives restent toujours lues directement : elles sont réservées à l'audit
        // et ne doivent pas partager le cache des données actives.
        if (includeDeleted) {
            return buildParoissePage(paroisse, safePage, safeSize, true);
        }

        return responseCache.get(CacheConfig.DEMANDE_PAGES, paroisse,
                "page:" + safePage + ":" + safeSize,
                () -> buildParoissePage(paroisse, safePage, safeSize, false));
    }

    private PageResponse<DemandeResponse> buildParoissePage(
            Paroisse paroisse,
            int page,
            int size,
            boolean includeDeleted
    ) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Demande> demandePage = includeDeleted
                ? demandeRepository.findByParoisse(paroisse, pageable)
                : demandeRepository.findByParoisseAndStatusDelFalse(paroisse, pageable);
        List<DemandeResponse> content = assembler.toResponses(demandePage.getContent());
        return PageResponse.of(content, page, size, demandePage.getTotalElements());
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<DemandeResponse> getListe(
            UUID paroissePublicId, DemandeListeRepository.Filtre filtre, int page, int size) {
        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(paroissePublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        tenantAccessService.checkParoisseAccess(paroisse);
        if (filtre.vue() == VueDemandesEnum.ARCHIVEES) {
            tenantAccessService.requireIncludeDeletedDemandes();
        }

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        PageResponse<UUID> ids = demandeListeRepository.find(
                paroisse.getId(), filtre, LocalDateTime.now(clock), limiteRappelImpaye(), safePage, safeSize);
        return PageResponse.of(
                dansLOrdre(ids.content(), publicIds -> demandeRepository.findByParoisseAndPublicIdIn(paroisse, publicIds)),
                safePage, safeSize, ids.totalElements());
    }

    /** Charge les demandes d'une page et garde l'ordre choisi par la base. */
    private List<DemandeResponse> dansLOrdre(
            List<UUID> ids, java.util.function.Function<List<UUID>, List<Demande>> lecture) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<UUID, DemandeResponse> parId = assembler.toResponses(lecture.apply(ids))
                .stream().collect(Collectors.toMap(DemandeResponse::publicId, demande -> demande));
        return ids.stream().map(parId::get).filter(Objects::nonNull).toList();
    }

    private LocalDateTime limiteRappelImpaye() {
        return LocalDateTime.now(clock)
                .plusDays(Math.max(1, demandePaymentProperties.getUnpaidReminderDaysBefore()));
    }

    @Override
    @Transactional(readOnly = true)
    public DemandeParoisseStatsResponse getParoisseStats(UUID paroissePublicId) {
        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(paroissePublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        // Le contrôle tenant reste exécuté à chaque requête, y compris sur un cache hit.
        tenantAccessService.checkParoisseAccess(paroisse);

        return responseCache.get(CacheConfig.DASHBOARD_STATS, paroisse, "stats",
                () -> buildParoisseStats(paroisse));
    }

    private DemandeParoisseStatsResponse buildParoisseStats(Paroisse paroisse) {
        DemandeParoisseStatsProjection stats = demandeRepository.aggregateStatsByParoisse(
                paroisse,
                StatutDemandeEnum.EN_ATTENTE,
                StatutDemandeEnum.VALIDEE
        );

        // Pas de Page ici : Top5 évite le COUNT(*) automatique inutile au dashboard.
        List<Demande> recentesEntities =
                demandeRepository.findTop5ByParoisseAndStatusDelFalseOrderByCreatedAtDesc(paroisse);
        // Preserve the legacy preview for existing clients, but never enrich the full backlog.
        PageResponse<UnpaidApproachingResponse> unpaid = buildUnpaidApproachingPage(paroisse, 0, 5);
        List<UUID> unpaidIds = unpaid.content().stream().map(UnpaidApproachingResponse::publicId).toList();
        Map<UUID, Demande> unpaidById = unpaidIds.isEmpty() ? Map.of()
                : demandeRepository.findByParoisseAndPublicIdInAndStatusDelFalse(paroisse, unpaidIds)
                    .stream().collect(Collectors.toMap(Demande::getPublicId, demande -> demande));
        List<Demande> impayeesEntities = unpaidIds.stream().map(unpaidById::get)
                .filter(Objects::nonNull).toList();

        // Les deux widgets partagent le même enrichissement batch (dates, factures, paiements).
        List<Demande> demandesAEnrichir = new ArrayList<>(recentesEntities);
        Set<Long> demandeIds = recentesEntities.stream()
                .map(Demande::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        impayeesEntities.stream()
                .filter(demande -> demande.getId() == null || demandeIds.add(demande.getId()))
                .forEach(demandesAEnrichir::add);

        Map<UUID, DemandeResponse> responsesByPublicId = assembler.toResponses(demandesAEnrichir)
                .stream()
                .collect(Collectors.toMap(
                        DemandeResponse::publicId,
                        response -> response,
                        (left, right) -> left
                ));

        List<DemandeResponse> recentes = recentesEntities.stream()
                .map(demande -> responsesByPublicId.get(demande.getPublicId()))
                .filter(Objects::nonNull)
                .toList();
        List<DemandeResponse> impayeesProches = impayeesEntities.stream()
                .map(demande -> responsesByPublicId.get(demande.getPublicId()))
                .filter(Objects::nonNull)
                .toList();

        return new DemandeParoisseStatsResponse(
                stats.getTotal() != null ? stats.getTotal() : 0L,
                stats.getEnAttente() != null ? stats.getEnAttente() : 0L,
                stats.getValidees() != null ? stats.getValidees() : 0L,
                stats.getVolumeMontant() != null ? stats.getVolumeMontant() : BigDecimal.ZERO,
                recentes,
                unpaid.totalElements(),
                impayeesProches,
                demandeListeRepository.count(paroisse.getId(),
                        DemandeListeRepository.Filtre.vue(VueDemandesEnum.A_TRAITER),
                        LocalDateTime.now(clock), limiteRappelImpaye())
        );
    }

    @Override
    public void deleteByPublicId(UUID publicId) {
        Demande demande = demandeRepository.findByPublicIdAndStatusDelFalse(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Demande introuvable"));

        tenantAccessService.checkParoisseAccess(demande.getParoisse());

        if (demande.getStatutPaiement() == StatutPaiementEnum.PAYE) {
            throw new BusinessRuleException(
                    "Une demande payée ne peut pas être supprimée sans procédure de remboursement"
            );
        }
        boolean hasCelebratedSlot = demandeDateRepository
                .findByDemande_IdAndStatusDelFalse(demande.getId())
                .stream()
                .anyMatch(date -> Boolean.TRUE.equals(date.getCelebre()));
        if (hasCelebratedSlot) {
            throw new BusinessRuleException(
                    "Une demande comportant une célébration confirmée ne peut pas être supprimée"
            );
        }

        User actor = tenantAccessService.getCurrentUser();
        cancelDemande(demande, actor != null ? actor.getFullName() : "Système");
    }

    /**
     * Politique produit : rappel e-mail dès J-3 (toutes les 6 h), puis
     * annulation automatique si toujours impayé à l'approche (H-6).
     */
    @Override
    public int cancelUnpaidApproachingCelebrations() {
        if (!demandePaymentProperties.isUnpaidAutoCancelEnabled()) {
            return 0;
        }

        int hoursBefore = Math.max(0, demandePaymentProperties.getUnpaidCancelHoursBefore());
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime threshold = now.plusHours(hoursBefore);
        LocalDate maxDate = threshold.toLocalDate();

        List<DemandeDate> candidates = demandeDateRepository.findFirstCelebrationsUnpaidForCancel(
                maxDate,
                StatutPaiementEnum.PAYE,
                EnumSet.of(StatutDemandeEnum.EN_ATTENTE, StatutDemandeEnum.VALIDEE)
        );

        int cancelled = 0;
        for (DemandeDate firstDate : candidates) {
            Demande demande = firstDate.getDemande();
            if (demande == null || Boolean.TRUE.equals(demande.getStatusDel())) {
                continue;
            }
            if (demande.getStatutPaiement() == StatutPaiementEnum.PAYE) {
                continue;
            }

            LocalDateTime celebrationAt = resolveCelebrationAt(demande, firstDate);

            // Annule si la célébration est dans la fenêtre (ou déjà commencée).
            if (!celebrationAt.isAfter(threshold)) {
                cancelDemande(demande, SYSTEM_UNPAID_CANCEL_ACTOR);
                cancelled++;
                log.info(
                        "Demande {} annulée (impayé, 1ère célébration {})",
                        demande.getCodeSuivie(),
                        celebrationAt
                );
            }
        }
        return cancelled;
    }

    @Override
    public int remindUnpaidApproachingCelebrations() {
        if (!demandePaymentProperties.isUnpaidReminderEnabled()) {
            return 0;
        }

        LocalDateTime now = LocalDateTime.now(clock);
        int daysBefore = Math.max(1, demandePaymentProperties.getUnpaidReminderDaysBefore());
        LocalDateTime windowEnd = now.plusDays(daysBefore);
        LocalDate minDate = now.toLocalDate();
        LocalDate maxDate = windowEnd.toLocalDate();

        List<DemandeDate> candidates = demandeDateRepository.findFirstCelebrationsUnpaidForReminder(
                minDate,
                maxDate,
                StatutPaiementEnum.PAYE,
                EnumSet.of(StatutDemandeEnum.EN_ATTENTE, StatutDemandeEnum.VALIDEE)
        );

        int sent = 0;
        for (DemandeDate firstDate : candidates) {
            Demande demande = firstDate.getDemande();
            if (demande == null || Boolean.TRUE.equals(demande.getStatusDel())) {
                continue;
            }
            if (demande.getStatutPaiement() == StatutPaiementEnum.PAYE) {
                continue;
            }
            if (!StringUtils.hasText(demande.getEmailFidele())) {
                continue;
            }

            LocalDateTime celebrationAt = resolveCelebrationAt(demande, firstDate);
            if (celebrationAt.isBefore(now) || celebrationAt.isAfter(windowEnd)) {
                continue;
            }

            LocalDateTime last = demande.getLastUnpaidReminderAt();
            if (last != null && ChronoUnit.HOURS.between(last, now) < REMINDER_MIN_HOURS) {
                continue;
            }

            emails.sendUnpaidReminder(demande, celebrationAt);
            demande.setLastUnpaidReminderAt(now);
            demandeRepository.save(demande);
            sent++;
        }
        return sent;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UnpaidApproachingResponse> getUnpaidApproachingPage(
            UUID paroissePublicId, int page, int size) {
        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(paroissePublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        // Check on every request, including a warm cache hit.
        tenantAccessService.checkParoisseAccess(paroisse);
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        return responseCache.get(CacheConfig.DASHBOARD_STATS, paroisse,
                "unpaid:" + safePage + ":" + safeSize,
                () -> buildUnpaidApproachingPage(paroisse, safePage, safeSize));
    }

    private PageResponse<UnpaidApproachingResponse> buildUnpaidApproachingPage(
            Paroisse paroisse, int page, int size) {
        LocalDateTime now = LocalDateTime.now(clock);
        return dashboardUnpaidRepository.findUpcoming(paroisse.getId(), now, limiteRappelImpaye(), page, size);
    }

    private LocalDateTime resolveCelebrationAt(Demande demande, DemandeDate firstDate) {
        LocalTime celebrationTime = firstDate.getHeurePersonnalisee();
        if (celebrationTime == null && firstDate.getHoraire() != null) {
            celebrationTime = firstDate.getHoraire().getHeureCelebration();
        }
        if (celebrationTime == null) {
            celebrationTime = demande.getHeurePersonnalisee();
        }
        if (celebrationTime == null && demande.getHoraire() != null) {
            celebrationTime = demande.getHoraire().getHeureCelebration();
        }
        if (celebrationTime == null) {
            celebrationTime = LocalTime.MIDNIGHT;
        }
        return LocalDateTime.of(firstDate.getDateCelebration(), celebrationTime);
    }

    private void auditDemand(String action, Demande demande) {
        auditService.record(action,"DEMAND",demande.getPublicId(),demande.getParoisse().getPublicId(),
                "statut=" + demande.getStatutDemande() + "; validation=" + demande.getStatutValidation()
                        + "; paiement=" + demande.getStatutPaiement() + "; montant=" + demande.getMontant());
    }

    private void cancelDemande(Demande demande, String deletedByNom) {
        notifier.cancelled(demande, SYSTEM_UNPAID_CANCEL_ACTOR.equals(deletedByNom));
        softDeleteRelatedEntities(demande);
        demande.setStatusDel(true);
        demande.setStatutDemande(StatutDemandeEnum.ANNULEE);
        demande.setDeletedAt(LocalDateTime.now(clock));
        demande.setDeletedByNom(deletedByNom);
        demandeRepository.save(demande);
        auditService.record(AdministrativeAuditService.DEMAND_CANCELLED,
                "DEMAND", demande.getPublicId(), demande.getParoisse().getPublicId(),
                "Suppression logique ; statut=ANNULEE");
    }

    @Override
    @Transactional(readOnly = true)
    public List<DemandeResponse> getDeletedByParoisse(UUID paroissePublicId) {
        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(paroissePublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        tenantAccessService.checkParoisseAccess(paroisse);
        return assembler.toResponses(demandeRepository.findDeletedByParoisseWithAssociations(paroisse));
    }

    private void validateTypeDemandeParoisse(TypeDemande typeDemande, Paroisse paroisse) {
        UUID typeParoissePublicId = typeDemande.getParoisse() != null
                ? typeDemande.getParoisse().getPublicId()
                : null;

        if (!Objects.equals(typeParoissePublicId, paroisse.getPublicId())) {
            throw new BusinessRuleException(
                    "Le type de demande ne correspond pas à la paroisse choisie"
            );
        }
    }

    /**
     * Nom / prénom optionnels :
     * prénom seul, nom seul, les deux, ou rien → {@link FideleNameUtils#DEFAULT}.
     */
    private void applyFideleIdentity(Demande demande, DemandeRequest request) {
        String nom = normalizeOptionalPersonName(request.nomFidele(), "nom");
        String prenom = normalizeOptionalPersonName(request.prenomFidele(), "prénom");

        if (nom == null && prenom == null) {
            demande.setPrenomFidele(FideleNameUtils.DEFAULT);
            demande.setNomFidele("");
        } else if (nom == null) {
            demande.setPrenomFidele(prenom);
            demande.setNomFidele("");
        } else if (prenom == null) {
            demande.setPrenomFidele("");
            demande.setNomFidele(nom);
        } else {
            demande.setPrenomFidele(prenom);
            demande.setNomFidele(nom);
        }
    }

    /** @return valeur normalisée, ou {@code null} si vide */
    private String normalizeOptionalPersonName(String raw, String label) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        // Apostrophes typographiques (’ ‘ ʻ ` ´) → ASCII pour O'Brien, D'Almeida, etc.
        String trimmed = raw.trim()
                .replace('\u2018', '\'')
                .replace('\u2019', '\'')
                .replace('\u02BC', '\'')
                .replace('`', '\'')
                .replace('\u00B4', '\'')
                .replaceAll("\\s+", " ");
        if (!PERSON_NAME_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException(
                    "Le " + label + " du fidèle ne doit contenir que des lettres "
                            + "(espaces, tirets et apostrophes autorisés)."
            );
        }
        return trimmed;
    }

    static void requireActive(boolean active, String message) {
        if (!active) {
            throw new BusinessRuleException(message);
        }
    }

    /**
     * Espèces : reçues à la paroisse seulement. La demande est alors enregistrée
     * par son secrétariat, jamais par le site public.
     */
    private void requireCashAtParish(TypePaiement typePaiement, Paroisse paroisse) {
        if (typePaiement.getMode() != ModePaiement.ESPECES) {
            return;
        }
        if (!tenantAccessService.isAuthenticated()
                || !tenantAccessService.hasPermission(Permission.DEMAND_EDIT)) {
            throw new BusinessRuleException(
                    "Le paiement en espèces se fait à la paroisse, auprès du secrétariat. "
                            + "Pour demander en ligne, choisissez TMoney, Flooz ou carte."
            );
        }
        tenantAccessService.checkParoisseAccess(paroisse);
    }

    private void applyInitialStatuses(Demande demande, ForfaitTarif forfaitTarif) {
        applyValidationStatuses(demande, forfaitTarif);
        demande.setStatutPaiement(StatutPaiementEnum.NON_PAYE);
    }

    private void applyValidationStatuses(Demande demande, ForfaitTarif forfaitTarif) {
        boolean isSpecialRequest = forfaitTarif.getNatureForfait() == NatureForfaitEnum.SPECIALE;

        if (isSpecialRequest) {
            demande.setStatutValidation(StatutValidationEnum.EN_ATTENTE);
            demande.setStatutDemande(StatutDemandeEnum.EN_ATTENTE);
            demande.setValidateBy(null);
        } else {
            demande.setStatutValidation(StatutValidationEnum.VALIDEE);
            demande.setStatutDemande(StatutDemandeEnum.VALIDEE);
            demande.setValidateBy(SYSTEM_AUTO_VALIDATION_ACTOR);
        }
    }

    /**
     * Demande spéciale : téléphone et e-mail valides obligatoires (contact pour validation).
     */
    private void validateSpecialeContact(DemandeRequest request, ForfaitTarif forfaitTarif) {
        if (forfaitTarif == null || forfaitTarif.getNatureForfait() != NatureForfaitEnum.SPECIALE) {
            return;
        }
        if (!StringUtils.hasText(request.telFidele())) {
            throw new BusinessRuleException(
                    "Pour une messe spéciale, un numéro de téléphone valide est obligatoire."
            );
        }
        String email = request.emailFidele() != null ? request.emailFidele().trim() : "";
        if (!StringUtils.hasText(email)) {
            throw new BusinessRuleException(
                    "Pour une messe spéciale, une adresse e-mail valide est obligatoire."
            );
        }
        if (!email.contains("@") || email.length() > 150) {
            throw new BusinessRuleException(
                    "Pour une messe spéciale, l'adresse e-mail fournie n'est pas valide."
            );
        }
    }

    private void softDeleteRelatedEntities(Demande demande) {
        List<DemandeDate> dates = demandeDateRepository.findByDemande_IdAndStatusDelFalse(demande.getId());
        if (!dates.isEmpty()) {
            dates.forEach(date -> date.setStatusDel(true));
            demandeDateRepository.saveAll(dates);
        }

        Facture facture = factureRepository.findByDemandePublicIdAndStatusDelFalse(demande.getPublicId())
                .orElse(null);
        if (facture != null) {
            detailsPaiementRepository.findByFacturePublicIdAndStatusDelFalse(facture.getPublicId())
                    .ifPresent(details -> {
                        details.setStatusDel(true);
                        detailsPaiementRepository.save(details);
                    });
            facture.setStatusDel(true);
            factureRepository.save(facture);
        }
    }

    private int toFactureMontant(java.math.BigDecimal montant) {
        if (montant == null) {
            throw new BusinessRuleException("Le montant de la demande est obligatoire");
        }
        return montant.setScale(0, java.math.RoundingMode.HALF_UP).intValue();
    }

    /**
     * Enrichit une liste de demandes en 3 requêtes batch (dates, factures, détails)
     * au lieu de 3×N requêtes individuelles.
     */
    @Override
    @Transactional(readOnly = true)
    public List<DemandeResponse> getSyncChanges(UUID parishId, java.util.Collection<UUID> publicIds) {
        var parish = paroisseRepository.findByPublicIdAndStatusDelFalse(parishId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        tenantAccessService.checkParoisseAccess(parish);
        if (publicIds.isEmpty()) return List.of();
        if (publicIds.size() > 100) throw new IllegalArgumentException("Lot trop important");
        return assembler.toResponses(demandeRepository.findByParoisseAndPublicIdInAndStatusDelFalse(parish, publicIds));
    }

    private String generateTrackingCode(Paroisse paroisse) {
        String parishName = paroisse != null ? paroisse.getNom() : null;
        String code = BusinessCodeGenerator.unique(
                BusinessCodeGenerator.demandeCode(parishName),
                demandeRepository::existsByCodeSuivieAndStatusDelFalse
        );
        log.debug("Code de suivi généré pour « {} » : {}", parishName, code);
        return code;
    }

    private String generateFactureReference(Paroisse paroisse) {
        String parishName = paroisse != null ? paroisse.getNom() : null;
        return BusinessCodeGenerator.unique(
                BusinessCodeGenerator.factureCode(parishName),
                ref -> factureRepository.findByRefFactureAndStatusDelFalse(ref).isPresent()
        );
    }
}
