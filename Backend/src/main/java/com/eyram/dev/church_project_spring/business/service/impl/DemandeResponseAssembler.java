package com.eyram.dev.church_project_spring.business.service.impl;

import com.eyram.dev.church_project_spring.business.DTO.response.CelebrationSlotResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.DemandeResponse;
import com.eyram.dev.church_project_spring.business.entities.*;
import com.eyram.dev.church_project_spring.business.enums.StatutPaiementEnum;
import com.eyram.dev.church_project_spring.business.mappers.DemandeMapper;
import com.eyram.dev.church_project_spring.business.repositories.*;
import com.eyram.dev.church_project_spring.business.service.DemandePaymentEligibilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/** Complète les demandes avec leurs dates, factures et paiements, en trois requêtes pour toute la liste. */
@Component
@RequiredArgsConstructor
class DemandeResponseAssembler {
    private final DemandeMapper demandeMapper;
    private final FactureRepository factureRepository;
    private final DetailsPaiementRepository detailsPaiementRepository;
    private final DemandeDateRepository demandeDateRepository;
    private final DemandePaymentEligibilityService demandePaymentEligibilityService;

    DemandeResponse toResponse(Demande demande) {
        return toResponses(List.of(demande)).get(0);
    }

    List<DemandeResponse> toResponses(List<Demande> demandes) {
        if (demandes == null || demandes.isEmpty()) {
            return List.of();
        }

        List<Long> demandeIds = demandes.stream().map(Demande::getId).filter(Objects::nonNull).toList();
        List<UUID> demandePublicIds = demandes.stream().map(Demande::getPublicId).toList();

        Map<Long, List<DemandeDate>> datesEntityByDemandeId = demandeIds.isEmpty()
                ? Map.of()
                : demandeDateRepository.findWithHoraireByDemandeIds(demandeIds)
                .stream()
                .collect(Collectors.groupingBy(dd -> dd.getDemande().getId()));

        List<Facture> factures = demandePublicIds.isEmpty()
                ? List.of()
                : factureRepository.findByDemande_PublicIdInAndStatusDelFalse(demandePublicIds);

        Map<UUID, Facture> factureByDemandePublicId = factures.stream()
                .filter(f -> f.getDemande() != null)
                .collect(Collectors.toMap(
                        f -> f.getDemande().getPublicId(),
                        f -> f,
                        (left, right) -> left
                ));

        List<UUID> facturePublicIds = factures.stream().map(Facture::getPublicId).toList();
        Map<UUID, DetailsPaiement> detailsByFacturePublicId = facturePublicIds.isEmpty()
                ? Map.of()
                : detailsPaiementRepository.findByFacture_PublicIdInAndStatusDelFalse(facturePublicIds)
                .stream()
                .filter(d -> d.getFacture() != null)
                .collect(Collectors.toMap(
                        d -> d.getFacture().getPublicId(),
                        d -> d,
                        (left, right) -> left
                ));

        return demandes.stream()
                .map(demande -> {
                    DemandeResponse base = demandeMapper.modelToDto(demande);
                    Facture facture = factureByDemandePublicId.get(demande.getPublicId());
                    UUID facturePublicId = null;
                    String refFacture = null;
                    LocalDateTime dateDetailsPaiement = null;
                    String idTransaction = null;
                    String numero = null;
                    String encaisseurNom = null;

                    if (facture != null) {
                        facturePublicId = facture.getPublicId();
                        refFacture = facture.getRefFacture();
                        DetailsPaiement details = detailsByFacturePublicId.get(facture.getPublicId());
                        if (details != null) {
                            dateDetailsPaiement = details.getDateDetailsPaiement();
                            idTransaction = details.getIdTransaction();
                            numero = details.getNumero();
                            encaisseurNom = details.getStatutPaiement() == StatutPaiementEnum.PAYE ? details.getEncaisseurNom() : null;
                        }
                    }

                    List<DemandeDate> dateRows = datesEntityByDemandeId.getOrDefault(demande.getId(), List.of())
                            .stream()
                            .sorted(Comparator.comparing(
                                    DemandeDate::getOrdre,
                                    Comparator.nullsLast(Integer::compareTo)
                            ))
                            .toList();
                    List<LocalDate> datesCelebration = dateRows.stream()
                            .map(DemandeDate::getDateCelebration)
                            .filter(Objects::nonNull)
                            .toList();
                    List<CelebrationSlotResponse> celebrationSlots = dateRows.stream()
                            .map(this::toCelebrationSlot)
                            .toList();
                    DemandePaymentEligibilityService.PaymentEligibility paymentEligibility =
                            demandePaymentEligibilityService.evaluate(demande, dateRows);

                    return new DemandeResponse(
                            base.publicId(),
                            base.intention(),
                            base.codeSuivie(),
                            base.nomFidele(),
                            base.prenomFidele(),
                            base.telFidele(),
                            base.emailFidele(),
                            base.montant(),
                            base.nomCoursier(),
                            base.statutPaiement(),
                            base.statutValidation(),
                            base.validateBy(),
                            base.heurePersonnalisee(),
                            base.statutDemande(),
                            base.paroissePublicId(),
                            base.paroisseNom(),
                            base.typeDemandePublicId(),
                            base.typeDemandeLibelle(),
                            base.forfaitTarifPublicId(),
                            base.forfaitTarifNom(),
                            base.natureForfait(),
                            paymentEligibility.validationRequired(),
                            paymentEligibility.paymentAvailable(),
                            paymentEligibility.unavailableReason(),
                            paymentEligibility.firstCelebrationAt(),
                            base.horairePublicId(),
                            base.horaireLibelle(),
                            base.horaireHeure(),
                            base.userPublicId(),
                            base.username(),
                            base.typePaiementPublicId(),
                            base.typePaiementLibelle(),
                            base.modePaiement(),
                            base.statusDel(),
                            base.deletedAt(),
                            base.deletedByNom(),
                            base.createdAt(),
                            base.updatedAt(),
                            datesCelebration,
                            celebrationSlots,
                            facturePublicId,
                            refFacture,
                            dateDetailsPaiement,
                            idTransaction,
                            numero,
                            base.enregistreParNom(),
                            encaisseurNom
                    );
                })
                .toList();
    }

    private CelebrationSlotResponse toCelebrationSlot(DemandeDate dd) {
        LocalTime heure = dd.getHeurePersonnalisee();
        String libelle = null;
        UUID horaireId = null;
        if (dd.getHoraire() != null) {
            horaireId = dd.getHoraire().getPublicId();
            libelle = dd.getHoraire().getLibelle();
            if (heure == null) {
                heure = dd.getHoraire().getHeureCelebration();
            }
        }
        if (heure == null && dd.getDemande() != null) {
            if (dd.getDemande().getHeurePersonnalisee() != null) {
                heure = dd.getDemande().getHeurePersonnalisee();
            } else if (dd.getDemande().getHoraire() != null) {
                heure = dd.getDemande().getHoraire().getHeureCelebration();
                if (libelle == null) {
                    libelle = dd.getDemande().getHoraire().getLibelle();
                }
                if (horaireId == null) {
                    horaireId = dd.getDemande().getHoraire().getPublicId();
                }
            }
        }
        return new CelebrationSlotResponse(
                dd.getDateCelebration(),
                dd.getOrdre(),
                heure,
                libelle,
                horaireId,
                Boolean.TRUE.equals(dd.getCelebre()),
                dd.getCelebreAt()
        );
    }
}
