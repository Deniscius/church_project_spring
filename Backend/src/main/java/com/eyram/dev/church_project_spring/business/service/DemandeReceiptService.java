package com.eyram.dev.church_project_spring.business.service;

import com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope;

import com.eyram.dev.church_project_spring.business.entities.Demande;
import com.eyram.dev.church_project_spring.business.entities.DemandeDate;
import com.eyram.dev.church_project_spring.business.entities.DetailsPaiement;
import com.eyram.dev.church_project_spring.business.entities.Facture;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.enums.ModePaiement;
import com.eyram.dev.church_project_spring.business.enums.StatutPaiementEnum;
import com.eyram.dev.church_project_spring.business.repositories.DemandeDateRepository;
import com.eyram.dev.church_project_spring.business.repositories.DemandeRepository;
import com.eyram.dev.church_project_spring.business.repositories.DetailsPaiementRepository;
import com.eyram.dev.church_project_spring.business.repositories.FactureRepository;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.documents.StoredFileService;
import com.eyram.dev.church_project_spring.business.utils.BusinessCodeGenerator;
import com.eyram.dev.church_project_spring.business.utils.FideleNameUtils;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.business.utils.exception.TrackingIdNotFoundException;
import com.missanye.printing.ReceiptPdf;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Rassemble ce qui s'imprime sur le reçu ou la facture ; la mise en page est dans {@link ReceiptPdf}. */
@Service
@RequiredArgsConstructor
public class DemandeReceiptService {

    private final DemandeRepository demandeRepository;
    private final DemandeDateRepository demandeDateRepository;
    private final FactureRepository factureRepository;
    private final DetailsPaiementRepository detailsPaiementRepository;
    private final ParoisseRepository paroisseRepository;
    private final TenantAccessService tenantAccessService;
    private final StoredFileService storedFileService;

    /** Only public receipt identity is cached by the desktop; no bank or tenant administration data. */
    public record Branding(String nom, String adresse, String telephone, String email, String logoBase64) {}

    @Transactional(readOnly = true)
    public Branding branding(UUID parishId) {
        Paroisse parish = paroisseRepository.findByPublicIdAndStatusDelFalse(parishId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        tenantAccessService.checkParoisseAccess(parish);
        String logo = null;
        Path path = resolveLogo(parish);
        try {
            if (path != null && Files.size(path) <= 2_000_000)
                logo = java.util.Base64.getEncoder().encodeToString(Files.readAllBytes(path));
        } catch (java.io.IOException ignored) { /* The identity remains printable without a logo. */ }
        return new Branding(parish.getNom(), parish.getAdresse(), parish.getTelephone(), parish.getEmail(), logo);
    }

    @Transactional(readOnly = true)
    @com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope
    public byte[] generate(String trackingCode) {
        String code = BusinessCodeGenerator.normalizeDemandeTrackingCode(trackingCode);
        Demande demande = demandeRepository.findByCodeSuivieWithAssociations(code)
                .or(() -> demandeRepository.findByCodeSuivieWithAssociations(
                        trackingCode == null ? "" : trackingCode.trim()))
                .orElseThrow(() -> new TrackingIdNotFoundException("Code de suivi introuvable"));
        List<DemandeDate> dates = demandeDateRepository
                .findByDemandeAndStatusDelFalseOrderByOrdreAsc(demande);
        Facture facture = factureRepository
                .findByDemandePublicIdAndStatusDelFalse(demande.getPublicId())
                .orElse(null);

        DetailsPaiement payment = facture == null ? null : detailsPaiementRepository
                .findByFacturePublicIdAndStatusDelFalse(facture.getPublicId()).orElse(null);
        return ReceiptPdf.render(receipt(demande, dates, facture, payment, code.startsWith("MSL-") ? code : demande.getCodeSuivie()));
    }

    @Transactional(readOnly = true)
    public byte[] generateSampleForParoisse(UUID paroissePublicId) {
        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(paroissePublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        tenantAccessService.checkParoisseAccess(paroisse);
        return ReceiptPdf.render(new ReceiptPdf.Receipt(
                parish(paroisse), "MS-EXEMPLE", "Exemple", true, "Payée", 5000, 0, "Espèces", true,
                "Action de grâce pour la famille Mensah.", "Messe ordinaire",
                List.of(LocalDate.now().plusDays(3)), LocalTime.of(7, 0), "Jean Mensah", "+228 90 00 00 00", LocalDateTime.now(),
                "Afi Lawson", "Afi Lawson"));
    }

    private ReceiptPdf.Receipt receipt(Demande demande, List<DemandeDate> dates, Facture facture, DetailsPaiement payment, String code) {
        boolean paid = demande.getStatutPaiement() == StatutPaiementEnum.PAYE;
        long amount = demande.getMontant() == null ? 0 : demande.getMontant().setScale(0, RoundingMode.HALF_UP).longValue();
        // Ce que le fidèle a réellement payé en ligne : la demande et les frais ajoutés.
        long charged = paid && payment != null && payment.getMontantCharge() != null ? payment.getMontantCharge() : amount;
        var mode = demande.getTypePaiement();
        LocalTime time = demande.getHeurePersonnalisee();
        if (time == null && demande.getHoraire() != null) time = demande.getHoraire().getHeureCelebration();
        return new ReceiptPdf.Receipt(
                parish(demande.getParoisse()),
                code,
                facture == null ? null : facture.getRefFacture(),
                paid,
                status(demande.getStatutPaiement()),
                amount,
                Math.max(0, charged - amount),
                mode == null ? null : mode.getLibelle(),
                mode != null && mode.getMode() == ModePaiement.ESPECES,
                demande.getIntention(),
                demande.getTypeDemande() == null ? null : demande.getTypeDemande().getLibelle(),
                dates.stream().map(DemandeDate::getDateCelebration).toList(),
                time,
                FideleNameUtils.format(demande.getPrenomFidele(), demande.getNomFidele()),
                demande.getTelFidele(),
                demande.getCreatedAt(),
                demande.getEnregistreParNom(),
                paid && payment != null ? payment.getEncaisseurNom() : null);
    }

    private ReceiptPdf.Parish parish(Paroisse paroisse) {
        byte[] logo = null;
        Path path = resolveLogo(paroisse);
        try {
            if (path != null && Files.isRegularFile(path)) logo = Files.readAllBytes(path);
        } catch (java.io.IOException ignored) { /* Le reçu reste imprimable sans logo. */ }
        return new ReceiptPdf.Parish(paroisse.getNom(), paroisse.getAdresse(), paroisse.getTelephone(), paroisse.getEmail(), logo);
    }

    private static String status(StatutPaiementEnum value) {
        if (value == null) return "Non payée";
        return switch (value) {
            case PAYE -> "Payée";
            case EN_ATTENTE -> "Paiement en cours";
            case NON_PAYE -> "Non payée";
            case ECHOUE -> "Paiement échoué";
        };
    }

    private Path resolveLogo(Paroisse paroisse) {
        if (paroisse == null || !StringUtils.hasText(paroisse.getLogoPath())) {
            return null;
        }
        try {
            return storedFileService.resolveAbsolute(paroisse.getLogoPath());
        } catch (Exception ignored) {
            return null;
        }
    }
}
