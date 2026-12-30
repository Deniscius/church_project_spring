package com.eyram.dev.church_project_spring.business.service.billing;

import com.eyram.dev.church_project_spring.business.DTO.request.ParoisseInscriptionRequest;
import com.eyram.dev.church_project_spring.business.DTO.response.ParoisseInscriptionResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.PlanSaasResponse;
import com.eyram.dev.church_project_spring.business.entities.Doyenne;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.entities.ParoisseAccess;
import com.eyram.dev.church_project_spring.business.entities.ParoisseInscription;
import com.eyram.dev.church_project_spring.business.entities.ParoisseInscriptionMembre;
import com.eyram.dev.church_project_spring.business.entities.PlanSaas;
import com.eyram.dev.church_project_spring.business.entities.User;
import com.eyram.dev.church_project_spring.business.enums.RoleParoisse;
import com.eyram.dev.church_project_spring.business.enums.StatutInscription;
import com.eyram.dev.church_project_spring.business.enums.StatutTenant;
import com.eyram.dev.church_project_spring.business.enums.UserRole;
import com.eyram.dev.church_project_spring.business.repositories.DoyenneRepository;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseAccessRepository;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseInscriptionRepository;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.business.service.PlanSaasService;
import com.eyram.dev.church_project_spring.business.service.email.EmailAddressService;
import com.eyram.dev.church_project_spring.business.service.accounting.ParishLedgerService;
import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.notifications.AppMailService;
import com.eyram.dev.church_project_spring.documents.StoredFileService;
import com.eyram.dev.church_project_spring.business.service.tenant.TenantCatalogBootstrapService;
import com.eyram.dev.church_project_spring.business.utils.exception.AlreadyExistException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Objects;
import java.time.LocalDateTime;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ParoisseInscriptionService {

    private final ParoisseInscriptionRepository inscriptionRepository;
    private final DoyenneRepository doyenneRepository;
    private final ParoisseRepository paroisseRepository;
    private final UserRepository userRepository;
    private final ParoisseAccessRepository paroisseAccessRepository;
    private final PasswordEncoder passwordEncoder;
    private final ParishLedgerService parishLedgerService;
    private final SubscriptionBillingService subscriptionBillingService;
    private final PlanSaasService planSaasService;
    private final TenantCatalogBootstrapService tenantCatalogBootstrapService;
    private final EmailAddressService emailAddressService;
    private final InscriptionOtpService inscriptionOtpService;
    private final StoredFileService storedFileService;
    private final AppMailService appMailService;
    private final TransactionTemplate transactionTemplate;
    private final AdministrativeAuditService administrativeAuditService;

    /** Chaque dossier garde deux documents en base : au-delà, ce ne sont plus des paroisses qui s'inscrivent. */
    private static final int MAX_DOSSIERS_PER_DAY = 25;

    @Value("${app.demande.public-base-url:http://localhost:5173}")
    private String publicBaseUrl;

    @Transactional
    public ParoisseInscriptionResponse soumettre(
            ParoisseInscriptionRequest request,
            MultipartFile mandatCure,
            MultipartFile adminCni
    ) {
        doyenneRepository.findByPublicIdAndStatusDelFalse(request.doyennePublicId())
                .orElseThrow(() -> new ResourceNotFoundException("Doyenné introuvable"));

        if (inscriptionRepository.countByCreatedAtAfter(LocalDateTime.now().minusDays(1)) >= MAX_DOSSIERS_PER_DAY) {
            throw new BusinessRuleException("Beaucoup de paroisses s'inscrivent aujourd'hui. Réessayez demain.");
        }

        // Avant la preuve à usage unique : une adresse à corriger ne doit pas obliger à redemander un code.
        String parishEmail = emailAddressService.requireReachable(request.email());

        // Le front ne décide jamais seul du catalogue commercial : un code de
        // plan désactivé ou falsifié est rejeté côté serveur.
        PlanSaas selectedPlan = planSaasService.requireActive(request.planAbonnement());

        var proof = inscriptionOtpService.requireValidProof(
                request.adminEmail(),
                request.otpProof(),
                request.adminUsername(),
                request.adminPrenom(),
                request.adminNom(),
                request.nomParoisse()
        );

        if (userRepository.existsByUsernameIgnoreCaseAndStatusDelFalse(proof.username())
                || inscriptionRepository.existsByAdminUsernameIgnoreCaseAndStatusDelFalse(proof.username())) {
            throw new AlreadyExistException("Ce nom d'utilisateur est déjà pris");
        }

        // La paroisse figure presque toujours déjà dans l'annuaire diocésain :
        // son inscription la revendique. Seule une paroisse déjà engagée
        // commercialement bloque un nouveau dossier.
        paroisseRepository.findByNomIgnoreCaseAndDoyenne_PublicIdAndStatusDelFalse(
                        request.nomParoisse().trim(), request.doyennePublicId())
                .filter(existante -> existante.getStatutTenant() != StatutTenant.PROSPECT)
                .ifPresent(existante -> {
                    throw new AlreadyExistException(
                            "Cette paroisse est déjà rattachée à un compte sur la plateforme"
                    );
                });

        if (inscriptionRepository.existsByNomParoisseIgnoreCaseAndDoyennePublicIdAndStatutAndStatusDelFalse(
                request.nomParoisse().trim(), request.doyennePublicId(), StatutInscription.SOUMISE)) {
            throw new AlreadyExistException("Un dossier est déjà en cours d'examen pour cette paroisse");
        }

        String mandatPath = storedFileService.storeInscriptionDocument(mandatCure, "mandat");
        String cniPath = storedFileService.storeInscriptionDocument(adminCni, "cni");

        try {
            ParoisseInscription inscription = new ParoisseInscription();
            inscription.setNomParoisse(request.nomParoisse().trim());
            inscription.setAdresse(request.adresse().trim());
            inscription.setEmail(parishEmail);
            inscription.setTelephone(request.telephone());
            inscription.setDoyennePublicId(request.doyennePublicId());
            inscription.setPlanAbonnement(selectedPlan.getCode());
            inscription.setAdminNom(request.adminNom().trim());
            inscription.setAdminPrenom(request.adminPrenom().trim());
            inscription.setAdminEmail(proof.email());
            inscription.setAdminTelephone(request.adminTelephone());
            inscription.setAdminUsername(proof.username());
            // Mot de passe uniquement depuis la preuve OTP serveur (jamais du JSON client).
            inscription.setAdminPasswordHash(passwordEncoder.encode(proof.password()));
            inscription.setMessage(request.message());
            inscription.setMandatCurePath(mandatPath);
            inscription.setAdminCniPath(cniPath);
            inscription.setStatut(StatutInscription.SOUMISE);
            inscription.setStatusDel(false);

            if (request.membres() != null) {
                for (ParoisseInscriptionRequest.MembreRequest m : request.membres()) {
                    ParoisseInscriptionMembre membre = new ParoisseInscriptionMembre();
                    membre.setInscription(inscription);
                    membre.setNom(m.nom().trim());
                    membre.setPrenom(m.prenom().trim());
                    membre.setEmail(emailAddressService.requireReachable(m.email()));
                    membre.setTelephone(m.telephone());
                    membre.setRoleParoisse(m.roleParoisse());
                    membre.setUsername(m.username());
                    inscription.getMembres().add(membre);
                }
            }

            ParoisseInscriptionResponse response = toResponse(inscriptionRepository.save(inscription));
            return response;
        } catch (RuntimeException ex) {
            storedFileService.deleteQuietly(mandatPath);
            storedFileService.deleteQuietly(cniPath);
            throw ex;
        }
    }

    /**
     * Les doyennés, les paroisses et le petit catalogue SaaS sont préchargés
     * afin d'éviter un N+1 lors de l'affichage des dossiers.
     */
    @Transactional(readOnly = true)
    public List<ParoisseInscriptionResponse> listAll() {
        Map<UUID, String> doyennes = doyenneRepository.findAllByStatusDelFalseOrderByRangAscNomAsc()
                .stream()
                .collect(Collectors.toMap(Doyenne::getPublicId, Doyenne::getNom, (a, b) -> a));
        Map<UUID, Paroisse> paroisses = paroisseRepository.findAllByStatusDelFalseAndIsSystemFalseOrderByNomAsc()
                .stream()
                .collect(Collectors.toMap(Paroisse::getPublicId, p -> p, (a, b) -> a));
        Map<String, Integer> planAmounts = planSaasService.findAll()
                .stream()
                .collect(Collectors.toMap(PlanSaasResponse::code, PlanSaasResponse::montantXof, (a, b) -> a));

        return inscriptionRepository.findByStatusDelFalseOrderByCreatedAtDesc()
                .stream()
                .map(inscription -> toResponse(inscription, doyennes, paroisses, planAmounts))
                .toList();
    }

    /**
     * Valide et provisionne le tenant dans une transaction courte, puis crée
     * le paiement une fois les données durablement validées.
     */
    public Map<String, Object> approuver(UUID publicId) {
        ApprovalResult approved = transactionTemplate.execute(status ->
                approveInTransaction(publicId)
        );
        if (approved == null) {
            throw new IllegalStateException("Impossible de finaliser l'approbation");
        }

        Map<String, Object> checkout;
        try {
            checkout = subscriptionBillingService.checkout(
                    approved.paroissePublicId(),
                    approved.planAbonnement()
            );
        } catch (RuntimeException ex) {
            // L'approbation est déjà validée : ne pas présenter l'opération
            // comme échouée ni inciter l'administrateur à la rejouer.
            log.error(
                    "Dossier {} approuvé, mais création du paiement impossible pour la paroisse {}",
                    publicId,
                    approved.paroissePublicId(),
                    ex
            );
            checkout = Map.of(
                    "paymentUrl", "",
                    "message", "Dossier approuvé, mais le lien de paiement n'a pas pu être créé. "
                            + "Vous pouvez le générer depuis la gestion des abonnements."
            );
        }

        return Map.of(
                "inscription", approved.inscription(),
                "paroissePublicId", approved.paroissePublicId(),
                "abonnementCheckout", checkout,
                "emailParoisse", approved.emailParoisse(),
                "emailAdmin", approved.emailAdmin()
        );
    }

    private ApprovalResult approveInTransaction(UUID publicId) {
        ParoisseInscription inscription = inscriptionRepository.findByPublicIdForUpdate(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Inscription introuvable"));
        if (inscription.getStatut() != StatutInscription.SOUMISE) {
            throw new BusinessRuleException("Cette inscription n'est plus en attente");
        }
        if (!StringUtils.hasText(inscription.getMandatCurePath())
                || !StringUtils.hasText(inscription.getAdminCniPath())) {
            throw new BusinessRuleException(
                    "Dossier incomplet : mandat du curé et pièce d'identité de l'administrateur requis"
            );
        }

        Doyenne doyenne = doyenneRepository.findByPublicIdAndStatusDelFalse(inscription.getDoyennePublicId())
                .orElseThrow(() -> new ResourceNotFoundException("Doyenné introuvable"));

        // Adopter l'entrée d'annuaire plutôt que d'en créer une seconde : sans
        // cela l'approbation heurterait l'index unique nom + doyenné, et les
        // liens publics déjà diffusés pointeraient vers la mauvaise paroisse.
        Paroisse paroisse = paroisseRepository
                .findByNomIgnoreCaseAndDoyenne_PublicIdAndStatusDelFalse(
                        inscription.getNomParoisse(), doyenne.getPublicId())
                .orElse(null);
        if (paroisse == null) {
            paroisse = new Paroisse();
        } else if (paroisse.getStatutTenant() != StatutTenant.PROSPECT) {
            throw new BusinessRuleException(
                    "Cette paroisse est déjà rattachée à un compte sur la plateforme"
            );
        }

        paroisse.setNom(inscription.getNomParoisse());
        paroisse.setAdresse(inscription.getAdresse());
        paroisse.setTelephone(inscription.getTelephone());
        paroisse.setDoyenne(doyenne);
        paroisse.appliquerStatut(StatutTenant.EN_ATTENTE_PAIEMENT);
        paroisse.setStatusDel(false);
        if (StringUtils.hasText(inscription.getEmail())) {
            boolean sameAsAdmin = inscription.getEmail().equalsIgnoreCase(inscription.getAdminEmail());
            paroisse.setEmail(inscription.getEmail());
            paroisse.setEmailVerifiedAt(sameAsAdmin ? LocalDateTime.now() : null);
        }
        paroisse = paroisseRepository.save(paroisse);
        parishLedgerService.ensureCompte(paroisse);
        tenantCatalogBootstrapService.seedDefaultsIfEmpty(paroisse);

        User admin = new User();
        admin.setNom(inscription.getAdminNom());
        admin.setPrenom(inscription.getAdminPrenom());
        admin.setUsername(inscription.getAdminUsername());
        admin.setTelephone(inscription.getAdminTelephone());
        admin.setPassword(inscription.getAdminPasswordHash());
        admin.setRole(UserRole.ADMIN);
        admin.setIsGlobal(false);
        admin.setIsActive(true);
        admin.setStatusDel(false);
        // Adresse déjà confirmée par le code de l'inscription ; prise entre-temps, la personne en choisira une autre.
        if (!emailAddressService.isTaken(inscription.getAdminEmail(), null)) {
            admin.setEmail(inscription.getAdminEmail());
            admin.setEmailVerifiedAt(LocalDateTime.now());
        }
        admin = userRepository.save(admin);

        ParoisseAccess access = new ParoisseAccess();
        access.setUser(admin);
        access.setParoisse(paroisse);
        access.setRoleParoisse(RoleParoisse.ADMIN);
        access.setActive(true);
        access.setStatusDel(false);
        paroisseAccessRepository.save(access);

        // Membres : comptes créés sans mot de passe définitif (username optionnel) — à compléter plus tard.
        for (ParoisseInscriptionMembre membre : inscription.getMembres()) {
            if (!StringUtils.hasText(membre.getUsername())) {
                continue;
            }
            if (userRepository.existsByUsernameIgnoreCaseAndStatusDelFalse(membre.getUsername())) {
                continue;
            }
            User memberUser = new User();
            memberUser.setNom(membre.getNom());
            memberUser.setPrenom(membre.getPrenom());
            memberUser.setUsername(membre.getUsername());
            memberUser.setTelephone(membre.getTelephone());
            memberUser.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
            memberUser.setRole(UserRole.SECRETAIRE);
            memberUser.setIsGlobal(false);
            memberUser.setIsActive(false);
            memberUser.setStatusDel(false);
            if (StringUtils.hasText(membre.getEmail()) && !emailAddressService.isTaken(membre.getEmail(), null)) {
                memberUser.setEmail(membre.getEmail());
            }
            memberUser = userRepository.save(memberUser);

            ParoisseAccess memberAccess = new ParoisseAccess();
            memberAccess.setUser(memberUser);
            memberAccess.setParoisse(paroisse);
            memberAccess.setRoleParoisse(membre.getRoleParoisse());
            memberAccess.setActive(true);
            memberAccess.setStatusDel(false);
            paroisseAccessRepository.save(memberAccess);
        }

        inscription.setStatut(StatutInscription.APPROUVEE);
        inscription.setParoissePublicId(paroisse.getPublicId());
        // PII : purger scans + hash mdp après création du compte User (déjà hashé dessus).
        String mandatPath = inscription.getMandatCurePath();
        String cniPath = inscription.getAdminCniPath();
        inscription.setMandatCurePath(null);
        inscription.setAdminCniPath(null);
        inscription.setAdminPasswordHash(null);
        inscriptionRepository.save(inscription);
        storedFileService.deleteAfterCommit(mandatPath, cniPath);
        administrativeAuditService.record(
                AdministrativeAuditService.REGISTRATION_APPROVED,
                "PARISH_REGISTRATION",
                inscription.getPublicId(),
                paroisse.getPublicId(),
                "Paroisse=" + inscription.getNomParoisse()
                        + "; plan=" + inscription.getPlanAbonnement()
        );

        return new ApprovalResult(
                toResponse(inscription),
                paroisse.getPublicId(),
                inscription.getPlanAbonnement(),
                Objects.requireNonNullElse(paroisse.getEmail(), ""),
                Objects.requireNonNullElse(admin.getEmail(), "")
        );
    }

    private record ApprovalResult(
            ParoisseInscriptionResponse inscription,
            UUID paroissePublicId,
            String planAbonnement,
            String emailParoisse,
            String emailAdmin
    ) {
    }

    @Transactional
    public ParoisseInscriptionResponse rejeter(UUID publicId, String motif) {
        ParoisseInscription inscription = inscriptionRepository.findByPublicIdForUpdate(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Inscription introuvable"));
        if (inscription.getStatut() != StatutInscription.SOUMISE) {
            throw new BusinessRuleException("Cette inscription n'est plus en attente");
        }
        String cleanedMotif = motif == null ? "" : motif.trim();
        if (!StringUtils.hasText(cleanedMotif) || cleanedMotif.length() < 8) {
            throw new BusinessRuleException(
                    "Indiquez un motif de rejet (au moins 8 caractères) pour informer la paroisse."
            );
        }
        inscription.setStatut(StatutInscription.REJETEE);
        inscription.setMessage(cleanedMotif);
        // PII : purger scans + hash mdp après rejet.
        String mandatPath = inscription.getMandatCurePath();
        String cniPath = inscription.getAdminCniPath();
        inscription.setMandatCurePath(null);
        inscription.setAdminCniPath(null);
        inscription.setAdminPasswordHash(null);
        ParoisseInscription saved = inscriptionRepository.save(inscription);
        storedFileService.deleteAfterCommit(mandatPath, cniPath);
        administrativeAuditService.record(
                AdministrativeAuditService.REGISTRATION_REJECTED,
                "PARISH_REGISTRATION",
                saved.getPublicId(),
                saved.getParoissePublicId(),
                "Paroisse=" + saved.getNomParoisse() + "; motif=" + cleanedMotif
        );
        notifyRejection(saved, cleanedMotif);
        return toResponse(saved);
    }

    private void notifyRejection(ParoisseInscription inscription, String motif) {
        String to = StringUtils.hasText(inscription.getAdminEmail())
                ? inscription.getAdminEmail().trim()
                : (StringUtils.hasText(inscription.getEmail()) ? inscription.getEmail().trim() : null);
        if (!StringUtils.hasText(to)) {
            return;
        }
        String subject = "Inscription refusée — " + inscription.getNomParoisse();
        String body = """
                Bonjour,

                Votre demande d'inscription pour « %s » a été refusée.

                Motif : %s

                Vous pouvez déposer un nouveau dossier corrigé sur %s/inscription-paroisse

                — Missanye
                """.formatted(
                inscription.getNomParoisse(),
                motif,
                publicBaseUrl.replaceAll("/+$", "")
        );
        appMailService.sendTextAsync(to, subject, body);
    }

    @Transactional(readOnly = true)
    public Resource loadDocument(UUID publicId, String documentType) {
        ParoisseInscription inscription = inscriptionRepository.findByPublicIdAndStatusDelFalse(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Inscription introuvable"));
        String path = switch (documentType == null ? "" : documentType.trim().toLowerCase()) {
            case "mandat", "mandat-cure", "mandat_cure" -> inscription.getMandatCurePath();
            case "cni", "admin-cni", "admin_cni" -> inscription.getAdminCniPath();
            default -> throw new BusinessRuleException("Type de document inconnu (mandat | cni)");
        };
        if (!StringUtils.hasText(path)) {
            throw new ResourceNotFoundException("Document non déposé sur ce dossier");
        }
        return storedFileService.loadAsResource(path);
    }

    @Transactional(readOnly = true)
    public String documentContentType(UUID publicId, String documentType) {
        ParoisseInscription inscription = inscriptionRepository.findByPublicIdAndStatusDelFalse(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Inscription introuvable"));
        String path = switch (documentType == null ? "" : documentType.trim().toLowerCase()) {
            case "mandat", "mandat-cure", "mandat_cure" -> inscription.getMandatCurePath();
            case "cni", "admin-cni", "admin_cni" -> inscription.getAdminCniPath();
            default -> throw new BusinessRuleException("Type de document inconnu (mandat | cni)");
        };
        return storedFileService.detectContentType(path);
    }

    private ParoisseInscriptionResponse toResponse(ParoisseInscription inscription) {
        int montant = planSaasService.require(inscription.getPlanAbonnement()).getMontantXof();
        return toResponse(
                inscription,
                Map.of(),
                Map.of(),
                Map.of(inscription.getPlanAbonnement(), montant)
        );
    }

    private ParoisseInscriptionResponse toResponse(
            ParoisseInscription inscription,
            Map<UUID, String> doyennes,
            Map<UUID, Paroisse> paroisses,
            Map<String, Integer> planAmounts
    ) {
        List<ParoisseInscriptionResponse.MembreResponse> membres = new ArrayList<>();
        if (inscription.getMembres() != null) {
            for (ParoisseInscriptionMembre m : inscription.getMembres()) {
                membres.add(new ParoisseInscriptionResponse.MembreResponse(
                        m.getNom(), m.getPrenom(), m.getEmail(), m.getTelephone(),
                        m.getRoleParoisse(), m.getUsername()
                ));
            }
        }

        String doyenneNom = doyennes.get(inscription.getDoyennePublicId());
        if (doyenneNom == null && inscription.getDoyennePublicId() != null) {
            doyenneNom = doyenneRepository
                    .findByPublicIdAndStatusDelFalse(inscription.getDoyennePublicId())
                    .map(Doyenne::getNom)
                    .orElse(null);
        }

        Paroisse paroisse = null;
        if (inscription.getParoissePublicId() != null) {
            paroisse = paroisses.get(inscription.getParoissePublicId());
            if (paroisse == null) {
                paroisse = paroisseRepository
                        .findByPublicIdAndStatusDelFalse(inscription.getParoissePublicId())
                        .orElse(null);
            }
        }

        Integer montantAbonnement = planAmounts.get(inscription.getPlanAbonnement());
        if (montantAbonnement == null) {
            montantAbonnement = planSaasService.require(inscription.getPlanAbonnement()).getMontantXof();
        }

        return new ParoisseInscriptionResponse(
                inscription.getPublicId(),
                inscription.getNomParoisse(),
                inscription.getAdresse(),
                inscription.getEmail(),
                inscription.getTelephone(),
                inscription.getDoyennePublicId(),
                doyenneNom,
                inscription.getPlanAbonnement(),
                montantAbonnement,
                inscription.getAdminNom(),
                inscription.getAdminPrenom(),
                inscription.getAdminEmail(),
                inscription.getAdminTelephone(),
                inscription.getAdminUsername(),
                inscription.getStatut(),
                inscription.getMessage(),
                inscription.getParoissePublicId(),
                paroisse != null ? paroisse.getIsActive() : null,
                paroisse != null ? paroisse.getSubscriptionExpiresAt() : null,
                inscription.getCreatedAt(),
                StringUtils.hasText(inscription.getMandatCurePath()),
                StringUtils.hasText(inscription.getAdminCniPath()),
                membres
        );
    }
}
