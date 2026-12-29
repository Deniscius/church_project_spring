package com.eyram.dev.church_project_spring.business.service.impl;

import com.eyram.dev.church_project_spring.business.DTO.request.DemandeRequest;
import com.eyram.dev.church_project_spring.business.DTO.request.CelebrationSlotRequest;
import com.eyram.dev.church_project_spring.business.entities.*;
import com.eyram.dev.church_project_spring.business.enums.JourSemaine;
import com.eyram.dev.church_project_spring.business.enums.NatureForfaitEnum;
import com.eyram.dev.church_project_spring.business.repositories.*;
import com.eyram.dev.church_project_spring.business.service.DemandeSchedulingPolicy;
import com.eyram.dev.church_project_spring.business.service.HoraireService;
import com.eyram.dev.church_project_spring.business.utils.ForfaitDureeLabels;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.Optional;
import java.util.stream.Collectors;

/** Choisit, contrôle et enregistre les dates et les heures des messes d'une demande. */
@Slf4j
@Component
@RequiredArgsConstructor
class DemandeDatesPlanner {
    private final ForfaitTarifRepository forfaitTarifRepository;
    private final HoraireRepository horaireRepository;
    private final DemandeDateRepository demandeDateRepository;
    private final DemandeSchedulingPolicy demandeSchedulingPolicy;
    private final HoraireService horaireService;

    private Optional<Horaire> horaire(UUID publicId) {
        LecturesDepot lectures = LecturesDepot.enCours();
        if (lectures == null) return horaireRepository.findByPublicIdAndStatusDelFalse(publicId);
        Horaire connu = lectures.horaires.get(publicId);
        if (connu != null) return Optional.of(connu);
        Optional<Horaire> lu = horaireRepository.findByPublicIdAndStatusDelFalse(publicId);
        lu.ifPresent(horaire -> lectures.horaires.put(publicId, horaire));
        return lu;
    }

    void validateDates(DemandeRequest request, ForfaitTarif forfaitTarif) {
        Integer nombreCelebrations = forfaitTarif.getNombreCelebration();

        if (nombreCelebrations == null || nombreCelebrations <= 0) {
            throw new IllegalArgumentException("Le forfait ne définit pas un nombre valide de célébrations");
        }

        boolean hasUserDates = request.datesCelebration() != null
                && request.datesCelebration().stream().anyMatch(Objects::nonNull);
        boolean hasStart = request.dateDebut() != null;

        if (ForfaitDureeLabels.isMultiCelebration(nombreCelebrations)) {
            // Triduum / neuvaine / trentaine : date de début suffit (les N dates sont dérivées).
            if (!hasStart && !hasUserDates) {
                throw new BusinessRuleException(
                        "La date de début du "
                                + ForfaitDureeLabels.labelFor(nombreCelebrations)
                                + " est obligatoire"
                );
            }
            return;
        }

        if (!hasUserDates && !hasStart) {
            throw new BusinessRuleException("La date de célébration est obligatoire");
        }
    }

    void validateCelebrationSchedule(
            DemandeRequest request,
            Horaire horaire,
            TypeDemande typeDemande,
            ForfaitTarif forfaitTarif
    ) {
        Set<JourSemaine> allowedDays = demandeSchedulingPolicy.resolveAllowedDays(
                typeDemande.getJoursCelebrationAutorises(),
                forfaitTarif.getJoursCelebrationAutorises()
        );

        List<LocalDate> celebrationDates = resolveCelebrationDates(request, typeDemande, forfaitTarif, allowedDays);

        LocalTime celebrationTime = request.heurePersonnalisee() != null
                ? request.heurePersonnalisee()
                : horaire != null ? horaire.getHeureCelebration() : null;

        // Pour une seule célébration avec horaire fixe : la date doit coller au jour de l'horaire.
        // Pour un multi-jours (dates libres), l'horaire ne fournit que l'heure.
        if (horaire != null && celebrationDates.size() == 1) {
            demandeSchedulingPolicy.validateHoraireDay(celebrationDates.get(0), horaire.getJourSemaine());
            horaireService.assertHoraireAllowedOnDate(horaire, celebrationDates.get(0));
            assertNatureHonoraireMatches(horaire, forfaitTarif);
        }

        for (LocalDate date : celebrationDates) {
            // Célébration unique sur date précise / messe unique.
            horaireService.assertUniqueMassSlot(
                    request.paroissePublicId(),
                    date,
                    horaire,
                    request.heurePersonnalisee()
            );
            demandeSchedulingPolicy.validate(
                    date,
                    celebrationTime,
                    typeDemande.getDelaiMinimumHeures()
            );
        }
    }

    boolean hasCelebrationSlots(DemandeRequest request) {
        return request.celebrationSlots() != null
                && request.celebrationSlots().stream()
                .anyMatch(slot -> slot != null && slot.date() != null);
    }

    void validateCelebrationSlots(
            DemandeRequest request,
            Paroisse paroisse,
            TypeDemande typeDemande,
            ForfaitTarif forfaitTarif
    ) {
        Set<JourSemaine> allowedDays = demandeSchedulingPolicy.resolveAllowedDays(
                typeDemande.getJoursCelebrationAutorises(),
                forfaitTarif.getJoursCelebrationAutorises()
        );
        List<LocalDate> celebrationDates = resolveCelebrationDates(request, typeDemande, forfaitTarif, allowedDays);
        String label = ForfaitDureeLabels.labelFor(forfaitTarif.getNombreCelebration());
        boolean hp = Boolean.TRUE.equals(forfaitTarif.getHeurePersonnalise());

        List<CelebrationSlotRequest> submittedSlots = request.celebrationSlots();
        if (submittedSlots.size() != celebrationDates.size()
                || submittedSlots.stream().anyMatch(slot -> slot == null || slot.date() == null)) {
            throw new BusinessRuleException(
                    "Le " + label + " nécessite exactement " + celebrationDates.size()
                            + " créneau(x) complet(s)"
            );
        }

        Map<LocalDate, CelebrationSlotRequest> byDate = submittedSlots.stream()
                .collect(Collectors.toMap(
                        CelebrationSlotRequest::date,
                        slot -> slot,
                        (a, b) -> a
                ));

        if (byDate.size() != celebrationDates.size()
                || !byDate.keySet().containsAll(celebrationDates)) {
            throw new BusinessRuleException(
                    "Chaque date du " + label + " doit avoir un créneau de célébration"
            );
        }

        for (LocalDate date : celebrationDates) {
            CelebrationSlotRequest slot = byDate.get(date);
            Horaire slotHoraire = null;
            if (slot.horairePublicId() != null) {
                slotHoraire = horaire(slot.horairePublicId())
                        .orElseThrow(() -> new ResourceNotFoundException("Horaire introuvable"));
                DemandeServiceImpl.requireActive(Boolean.TRUE.equals(slotHoraire.getIsActive()), "Cet horaire n'est plus disponible");
                if (!slotHoraire.getParoisse().getPublicId().equals(paroisse.getPublicId())) {
                    throw new IllegalArgumentException("L'horaire ne correspond pas à la paroisse choisie");
                }
                demandeSchedulingPolicy.validateHoraireDay(date, slotHoraire.getJourSemaine());
                horaireService.assertHoraireAllowedOnDate(slotHoraire, date);
                assertNatureHonoraireMatches(slotHoraire, forfaitTarif);
            }

            LocalTime heurePerso = slot.heurePersonnalisee();
            horaireService.assertUniqueMassSlot(
                    paroisse.getPublicId(),
                    date,
                    slotHoraire,
                    heurePerso
            );

            if (hp) {
                if ((heurePerso == null) == (slotHoraire == null)) {
                    throw new BusinessRuleException(
                            "Choisissez soit un horaire paroissial, soit une heure personnalisée pour le " + date
                    );
                }
            } else {
                if (slotHoraire == null) {
                    throw new BusinessRuleException(
                            "Un horaire paroissial est obligatoire pour le " + date
                    );
                }
                if (heurePerso != null) {
                    throw new BusinessRuleException(
                            "L'heure personnalisée n'est pas autorisée pour ce forfait"
                    );
                }
            }

            LocalTime celebrationTime = heurePerso != null
                    ? heurePerso
                    : slotHoraire.getHeureCelebration();
            demandeSchedulingPolicy.validate(date, celebrationTime, typeDemande.getDelaiMinimumHeures());
        }
    }

    Horaire resolveFirstSlotHoraire(DemandeRequest request, Paroisse paroisse) {
        if (!hasCelebrationSlots(request)) {
            return null;
        }
        return request.celebrationSlots().stream()
                .filter(slot -> slot != null && slot.horairePublicId() != null)
                .findFirst()
                .map(slot -> {
                    Horaire h = horaire(slot.horairePublicId())
                            .orElse(null);
                    if (h != null && !h.getParoisse().getPublicId().equals(paroisse.getPublicId())) {
                        return null;
                    }
                    return h;
                })
                .orElse(null);
    }

    List<LocalDate> resolveCelebrationDates(
            DemandeRequest request,
            TypeDemande typeDemande,
            ForfaitTarif forfaitTarif,
            Set<JourSemaine> allowedDays
    ) {
        int nombreCelebrations = forfaitTarif.getNombreCelebration();
        String label = ForfaitDureeLabels.labelFor(nombreCelebrations);
        boolean multi = ForfaitDureeLabels.isMultiCelebration(nombreCelebrations);

        long providedCount = request.datesCelebration() == null
                ? 0
                : request.datesCelebration().stream().filter(Objects::nonNull).distinct().count();

        if (multi) {
            // Si le client envoie déjà exactement N dates, on les valide telles quelles.
            if (providedCount == nombreCelebrations) {
                return demandeSchedulingPolicy.validateAndNormalizeUserDates(
                        request.datesCelebration(),
                        nombreCelebrations,
                        forfaitTarif.getNombreJour(),
                        allowedDays,
                        label
                );
            }

            LocalDate start = request.dateDebut();
            if (start == null && providedCount > 0) {
                start = request.datesCelebration().stream()
                        .filter(Objects::nonNull)
                        .min(LocalDate::compareTo)
                        .orElse(null);
            }
            if (start == null) {
                throw new BusinessRuleException("La date de début du " + label + " est obligatoire");
            }

            List<LocalDate> computed = demandeSchedulingPolicy.computeCelebrationDates(
                    start,
                    allowedDays,
                    nombreCelebrations
            );
            return demandeSchedulingPolicy.validateAndNormalizeUserDates(
                    computed,
                    nombreCelebrations,
                    forfaitTarif.getNombreJour(),
                    allowedDays,
                    label
            );
        }

        LocalDate start = request.dateDebut();
        if (start == null && providedCount > 0) {
            start = request.datesCelebration().stream()
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null);
        }
        if (start == null) {
            throw new BusinessRuleException("La date de célébration est obligatoire");
        }
        // Événement solennel / date précise du programme : n'importe quel jour,
        // l'honoraire est porté par le créneau (natureHonoraire), pas par la grille hebdo.
        boolean programmeDatePrecis = request.paroissePublicId() != null
                && horaireService.isDateSpecifiqueProgramme(request.paroissePublicId(), start);
        if (!programmeDatePrecis) {
            demandeSchedulingPolicy.validateAllowedDay(start, allowedDays, "Ce " + label);
        }
        return List.of(start);
    }

    void assertNatureHonoraireMatches(Horaire horaire, ForfaitTarif forfaitTarif) {
        if (horaire == null || forfaitTarif == null || horaire.getNatureHonoraire() == null) {
            return;
        }
        NatureForfaitEnum expected = horaire.getNatureHonoraire();
        NatureForfaitEnum actual = forfaitTarif.getNatureForfait();
        if (actual != null && actual != expected) {
            throw new BusinessRuleException(
                    "Pour cette célébration du programme, l'honoraire applicable est « "
                            + expected.name()
                            + " » (forfait choisi : "
                            + actual.name()
                            + ")"
            );
        }
    }

    /**
     * Aligne le forfait (et donc le montant) sur le jour de célébration :
     * dimanche → DOMINICALE, semaine → NORMALE, créneau SPECIALE → SPECIALE.
     * Les formules multi (triduum / neuvaine…) et le choix explicite SPECIALE sont conservés.
     */
    ForfaitTarif resolveForfaitForCelebrationDay(
            TypeDemande typeDemande,
            ForfaitTarif requested,
            DemandeRequest request,
            Horaire horaire
    ) {
        if (requested == null || typeDemande == null) {
            return requested;
        }
        if (ForfaitDureeLabels.isMultiCelebration(requested.getNombreCelebration())) {
            return requested;
        }
        // SPECIALE volontaire (hors créneau imposé) : on respecte le choix du fidèle.
        if (requested.getNatureForfait() == NatureForfaitEnum.SPECIALE
                && (horaire == null || horaire.getNatureHonoraire() == null
                || horaire.getNatureHonoraire() == NatureForfaitEnum.SPECIALE)) {
            return requested;
        }

        LocalDate celebrationDate = resolvePrimaryCelebrationDate(request);
        if (celebrationDate == null && horaire == null) {
            return requested;
        }

        NatureForfaitEnum required = resolveRequiredNature(celebrationDate, horaire);
        if (required == null || required == requested.getNatureForfait()) {
            return requested;
        }

        Integer nombre = requested.getNombreCelebration();
        ForfaitTarif matched = forfaitTarifRepository
                .findByTypeDemandeAndIsActiveTrueAndStatusDelFalse(typeDemande)
                .stream()
                .filter(f -> f.getNatureForfait() == required)
                .filter(f -> Objects.equals(f.getNombreCelebration(), nombre))
                .filter(f -> celebrationDate == null || forfaitAllowsDay(f, celebrationDate))
                .findFirst()
                .orElse(null);

        if (matched == null) {
            throw new BusinessRuleException(
                    "Le tarif « " + required.name()
                            + " » est requis pour cette date de célébration. "
                            + "Aucun forfait actif correspondant n’est configuré pour cette formule."
            );
        }

        log.info(
                "Forfait aligné sur le jour de célébration : {} → {} (montant {})",
                requested.getNatureForfait(),
                matched.getNatureForfait(),
                matched.getMontantForfait()
        );
        return matched;
    }

    static NatureForfaitEnum resolveRequiredNature(LocalDate celebrationDate, Horaire horaire) {
        if (horaire != null && horaire.getNatureHonoraire() != null) {
            return horaire.getNatureHonoraire();
        }
        if (celebrationDate == null) {
            return null;
        }
        JourSemaine jour = JourSemaine.fromDayOfWeek(celebrationDate.getDayOfWeek());
        return jour == JourSemaine.DIMANCHE ? NatureForfaitEnum.DOMINICALE : NatureForfaitEnum.NORMALE;
    }

    static boolean forfaitAllowsDay(ForfaitTarif forfait, LocalDate date) {
        Set<JourSemaine> days = forfait.getJoursCelebrationAutorises();
        if (days == null || days.isEmpty()) {
            return true;
        }
        return days.contains(JourSemaine.fromDayOfWeek(date.getDayOfWeek()));
    }

    LocalDate resolvePrimaryCelebrationDate(DemandeRequest request) {
        if (request.dateDebut() != null) {
            return request.dateDebut();
        }
        if (request.datesCelebration() != null) {
            return request.datesCelebration().stream()
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null);
        }
        if (hasCelebrationSlots(request)) {
            return request.celebrationSlots().stream()
                    .filter(slot -> slot != null && slot.date() != null)
                    .map(CelebrationSlotRequest::date)
                    .findFirst()
                    .orElse(null);
        }
        return null;
    }

    void generateDemandeDates(
            Demande demande,
            DemandeRequest request,
            TypeDemande typeDemande,
            ForfaitTarif forfaitTarif
    ) {
        Integer nombreCelebrations = forfaitTarif.getNombreCelebration();

        if (nombreCelebrations == null || nombreCelebrations <= 0) {
            return;
        }

        Set<JourSemaine> allowedDays = demandeSchedulingPolicy.resolveAllowedDays(
                typeDemande.getJoursCelebrationAutorises(),
                forfaitTarif.getJoursCelebrationAutorises()
        );

        List<LocalDate> celebrationDates = resolveCelebrationDates(request, typeDemande, forfaitTarif, allowedDays);

        Map<LocalDate, CelebrationSlotRequest> slotsByDate = hasCelebrationSlots(request)
                ? request.celebrationSlots().stream()
                .filter(slot -> slot != null && slot.date() != null)
                .collect(Collectors.toMap(CelebrationSlotRequest::date, slot -> slot, (a, b) -> a))
                : Map.of();

        List<DemandeDate> demandeDates = new ArrayList<>();

        for (int i = 0; i < celebrationDates.size(); i++) {
            LocalDate date = celebrationDates.get(i);
            DemandeDate demandeDate = new DemandeDate();
            demandeDate.setDemande(demande);
            demandeDate.setOrdre(i + 1);
            demandeDate.setDateCelebration(date);

            CelebrationSlotRequest slot = slotsByDate.get(date);
            if (slot != null) {
                if (slot.horairePublicId() != null) {
                    Horaire slotHoraire = horaire(slot.horairePublicId())
                            .orElseThrow(() -> new ResourceNotFoundException("Horaire introuvable"));
                    demandeDate.setHoraire(slotHoraire);
                }
                demandeDate.setHeurePersonnalisee(slot.heurePersonnalisee());
            } else {
                // Compat : une seule heure / horaire au niveau demande.
                demandeDate.setHoraire(demande.getHoraire());
                demandeDate.setHeurePersonnalisee(demande.getHeurePersonnalisee());
            }
            demandeDates.add(demandeDate);
        }

        demandeDateRepository.saveAll(demandeDates);
    }

    void refreshDemandeDates(
            Demande demande,
            DemandeRequest request,
            TypeDemande typeDemande,
            ForfaitTarif forfaitTarif
    ) {
        // Une date archivée garderait son rang et sa journée, uniques par demande :
        // la remplaçante serait refusée. Aucune n'est célébrée ni payée à ce stade.
        demandeDateRepository.deleteAllInBatch(
                demandeDateRepository.findByDemande_IdAndStatusDelFalse(demande.getId()));

        generateDemandeDates(demande, request, typeDemande, forfaitTarif);
    }

    void validateHoraire(LocalTime heurePersonnalisee, Horaire horaire, ForfaitTarif forfaitTarif) {
        if (Boolean.TRUE.equals(forfaitTarif.getHeurePersonnalise())) {
            if (heurePersonnalisee == null && horaire == null) {
                throw new IllegalArgumentException("Une heure personnalisée ou un horaire doit être renseigné");
            }
        } else {
            if (horaire == null) {
                throw new IllegalArgumentException("Un horaire fixe est obligatoire pour ce forfait");
            }
            if (heurePersonnalisee != null) {
                throw new IllegalArgumentException("L'heure personnalisée n'est pas autorisée pour ce forfait");
            }
        }
    }
}
