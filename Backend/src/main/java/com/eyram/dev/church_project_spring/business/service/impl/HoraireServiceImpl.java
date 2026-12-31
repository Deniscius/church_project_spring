package com.eyram.dev.church_project_spring.business.service.impl;

import com.eyram.dev.church_project_spring.business.DTO.request.HoraireRequest;
import com.eyram.dev.church_project_spring.business.DTO.request.ProgrammeJourUpdateRequest;
import com.eyram.dev.church_project_spring.business.DTO.response.HoraireResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.ParoisseHorairesPublicResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.ProgrammeJourResponse;
import com.eyram.dev.church_project_spring.business.config.ApplicationTimeConfig;
import com.eyram.dev.church_project_spring.business.config.CacheConfig;
import com.eyram.dev.church_project_spring.business.entities.Horaire;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.enums.JourSemaine;
import com.eyram.dev.church_project_spring.business.enums.ModeProgrammeJour;
import com.eyram.dev.church_project_spring.business.enums.NatureForfaitEnum;
import com.eyram.dev.church_project_spring.business.mappers.HoraireMapper;
import com.eyram.dev.church_project_spring.business.repositories.HoraireRepository;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.service.HoraireService;
import com.eyram.dev.church_project_spring.business.utils.exception.AlreadyExistException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class HoraireServiceImpl implements HoraireService {

    private static final int MAX_PROGRAMME_DAYS = 62;

    private final HoraireRepository horaireRepository;
    private final ParoisseRepository paroisseRepository;
    private final HoraireMapper horaireMapper;
    private final TenantAccessService tenantAccessService;
    private final org.springframework.context.ApplicationEventPublisher events;

    @Override
    @CacheEvict(cacheNames = CacheConfig.HORAIRES_PUBLIC_ACTIVES, allEntries = true)
    public HoraireResponse create(HoraireRequest request) {
        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(request.paroissePublicId())
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));

        tenantAccessService.checkCatalogWriteAccess(paroisse);

        NormalizedSlot slot = normalizeRequest(request, null);
        assertNoConflict(paroisse, slot, request.heureCelebration(), null);

        Horaire horaire = horaireMapper.dtoToModel(request);
        horaire.setParoisse(paroisse);
        horaire.setJourSemaine(slot.jourSemaine());
        horaire.setDateSpecifique(slot.dateSpecifique());
        horaire.setUniqueSurParoisse(slot.uniqueSurParoisse());
        horaire.setProgrammeJourOverride(false);
        horaire.setNatureHonoraire(slot.natureHonoraire());

        Horaire savedHoraire = horaireRepository.save(horaire);
        notifyProgramme(paroisse.getPublicId());
        return horaireMapper.modelToDto(savedHoraire);
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.HORAIRES_PUBLIC_ACTIVES, allEntries = true)
    public HoraireResponse update(UUID publicId, HoraireRequest request) {
        Horaire existingHoraire = horaireRepository.findByPublicIdAndStatusDelFalse(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Horaire introuvable"));

        tenantAccessService.checkCatalogWriteAccess(existingHoraire.getParoisse());

        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(request.paroissePublicId())
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));

        tenantAccessService.checkCatalogWriteAccess(paroisse);

        if(!existingHoraire.getParoisse().getPublicId().equals(paroisse.getPublicId())) throw new BusinessRuleException("Créez un nouvel horaire dans l’autre paroisse plutôt que transférer ce créneau.");
        NormalizedSlot slot = normalizeRequest(request, existingHoraire);
        assertNoConflict(paroisse, slot, request.heureCelebration(), publicId);

        horaireMapper.updateEntityFromDto(request, existingHoraire);
        existingHoraire.setParoisse(paroisse);
        existingHoraire.setJourSemaine(slot.jourSemaine());
        existingHoraire.setDateSpecifique(slot.dateSpecifique());
        existingHoraire.setUniqueSurParoisse(slot.uniqueSurParoisse());
        existingHoraire.setNatureHonoraire(slot.natureHonoraire());

        Horaire updatedHoraire = horaireRepository.save(existingHoraire);
        notifyProgramme(paroisse.getPublicId());
        return horaireMapper.modelToDto(updatedHoraire);
    }

    @Override
    @Transactional(readOnly = true)
    public HoraireResponse getByPublicId(UUID publicId) {
        Horaire horaire = horaireRepository.findByPublicIdAndStatusDelFalse(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Horaire introuvable"));

        return horaireMapper.modelToDto(horaire);
    }

    @Override
    @Transactional(readOnly = true)
    public List<HoraireResponse> getAll() {
        return horaireRepository.findByStatusDelFalse()
                .stream()
                .map(horaireMapper::modelToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<HoraireResponse> getByParoisse(UUID paroissePublicId) {
        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(paroissePublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));

        return horaireRepository.findByParoisseAndStatusDelFalse(paroisse)
                .stream()
                .map(horaireMapper::modelToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<HoraireResponse> getActiveByParoisse(UUID paroissePublicId) {
        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(paroissePublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));

        return horaireRepository.findByParoisseAndIsActiveTrueAndStatusDelFalse(paroisse)
                .stream()
                .map(horaireMapper::modelToDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.HORAIRES_PUBLIC_ACTIVES)
    public List<ParoisseHorairesPublicResponse> listPublicHorairesForActiveParishes() {
        LocalDate start = LocalDate.now(ApplicationTimeConfig.BUSINESS_ZONE);
        LocalDate end = start.plusDays(6);

        List<Horaire> weeklyAll = horaireRepository.findActiveHorairesForActiveParishes();
        List<Horaire> oneOffsAll = horaireRepository
                .findActiveOneOffHorairesForActiveParishesBetween(start, end);

        Map<UUID, ParishWeekBucket> byParish = new LinkedHashMap<>();

        for (Horaire horaire : weeklyAll) {
            Paroisse paroisse = horaire.getParoisse();
            if (paroisse == null || paroisse.getPublicId() == null) {
                continue;
            }
            byParish.computeIfAbsent(paroisse.getPublicId(), id -> new ParishWeekBucket(paroisse))
                    .weekly.add(horaire);
        }
        for (Horaire horaire : oneOffsAll) {
            Paroisse paroisse = horaire.getParoisse();
            if (paroisse == null || paroisse.getPublicId() == null) {
                continue;
            }
            byParish.computeIfAbsent(paroisse.getPublicId(), id -> new ParishWeekBucket(paroisse))
                    .oneOffs.add(horaire);
        }

        List<ParoisseHorairesPublicResponse> result = new ArrayList<>(byParish.size());
        for (ParishWeekBucket bucket : byParish.values()) {
            Map<LocalDate, List<Horaire>> oneOffsByDate = new LinkedHashMap<>();
            for (Horaire h : bucket.oneOffs) {
                oneOffsByDate.computeIfAbsent(h.getDateSpecifique(), d -> new ArrayList<>()).add(h);
            }

            List<ParoisseHorairesPublicResponse.Creneau> slots = new ArrayList<>();
            for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
                ProgrammeJourResponse programme = buildProgrammeDay(
                        day,
                        bucket.weekly,
                        oneOffsByDate.getOrDefault(day, List.of())
                );
                for (ProgrammeJourResponse.Creneau c : programme.creneaux()) {
                    slots.add(new ParoisseHorairesPublicResponse.Creneau(
                            c.horairePublicId(),
                            day,
                            programme.jourSemaine(),
                            programme.jourLibelle(),
                            c.heureCelebration(),
                            c.libelle(),
                            c.natureHonoraire(),
                            c.dateSpecifique(),
                            c.uniqueSurParoisse()
                    ));
                }
            }

            if (slots.isEmpty()) {
                continue;
            }
            String doyenneNom = bucket.paroisse.getDoyenne() != null
                    ? bucket.paroisse.getDoyenne().getNom()
                    : null;
            result.add(new ParoisseHorairesPublicResponse(
                    bucket.paroisse.getPublicId(),
                    bucket.paroisse.getNom(),
                    doyenneNom,
                    bucket.paroisse.isLiturgyFollowUp(),
                    slots
            ));
        }

        result.sort(Comparator.comparing(
                ParoisseHorairesPublicResponse::paroisseNom,
                Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)
        ));
        return result;
    }

    private static final class ParishWeekBucket {
        private final Paroisse paroisse;
        private final List<Horaire> weekly = new ArrayList<>();
        private final List<Horaire> oneOffs = new ArrayList<>();

        private ParishWeekBucket(Paroisse paroisse) {
            this.paroisse = paroisse;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProgrammeJourResponse> getProgramme(
            UUID paroissePublicId,
            LocalDate debut,
            LocalDate fin
    ) {
        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(paroissePublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));

        LocalDate start = debut != null ? debut : LocalDate.now(ApplicationTimeConfig.BUSINESS_ZONE);
        LocalDate end = fin != null ? fin : start.plusDays(13);
        if (end.isBefore(start)) {
            throw new BusinessRuleException("La date de fin doit être postérieure ou égale à la date de début");
        }
        if (start.plusDays(MAX_PROGRAMME_DAYS).isBefore(end)) {
            throw new BusinessRuleException("La période de programme ne peut pas dépasser " + MAX_PROGRAMME_DAYS + " jours");
        }

        List<Horaire> weekly = horaireRepository
                .findByParoisseAndIsActiveTrueAndStatusDelFalseAndDateSpecifiqueIsNull(paroisse);
        List<Horaire> oneOffs = horaireRepository
                .findByParoisseAndIsActiveTrueAndStatusDelFalseAndDateSpecifiqueBetween(paroisse, start, end);

        Map<LocalDate, List<Horaire>> oneOffsByDate = new LinkedHashMap<>();
        for (Horaire h : oneOffs) {
            oneOffsByDate.computeIfAbsent(h.getDateSpecifique(), d -> new ArrayList<>()).add(h);
        }

        List<ProgrammeJourResponse> programme = new ArrayList<>();
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            programme.add(buildProgrammeDay(day, weekly, oneOffsByDate.getOrDefault(day, List.of())));
        }
        return programme;
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.HORAIRES_PUBLIC_ACTIVES, allEntries = true)
    public ProgrammeJourResponse updateProgrammeForDate(
            UUID paroissePublicId,
            LocalDate date,
            ProgrammeJourUpdateRequest request
    ) {
        if (date == null) {
            throw new BusinessRuleException("La date du programme est obligatoire");
        }
        assertEditableProgrammeDate(date);

        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(paroissePublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        tenantAccessService.checkCatalogWriteAccess(paroisse);

        if (request == null || request.creneaux() == null || request.creneaux().isEmpty()) {
            throw new BusinessRuleException("Au moins un créneau est obligatoire pour personnaliser cette date");
        }

        Set<LocalTime> seen = new HashSet<>();
        for (ProgrammeJourUpdateRequest.Creneau creneau : request.creneaux()) {
            if (creneau == null || creneau.heureCelebration() == null) {
                throw new BusinessRuleException("Chaque créneau doit avoir une heure de célébration");
            }
            if (!seen.add(creneau.heureCelebration())) {
                throw new AlreadyExistException("Deux créneaux ne peuvent pas avoir la même heure pour cette date");
            }
        }

        var previousProgramme = getProgramme(paroissePublicId, date, date).get(0);
        var sourceIds=new HashSet<UUID>();
        for(var c:request.creneaux())if(c.horairePublicId()!=null&&(!sourceIds.add(c.horairePublicId())||previousProgramme.creneaux().stream().noneMatch(old->old.horairePublicId().equals(c.horairePublicId()))))throw new BusinessRuleException("Le programme a changé ou un créneau est utilisé deux fois. Actualisez la journée.");
        softDeleteDateSpecificSchedules(paroisse, date);

        JourSemaine dayOfWeek = JourSemaine.fromDayOfWeek(date.getDayOfWeek());
        List<Horaire> custom = new ArrayList<>(request.creneaux().size());
        for (ProgrammeJourUpdateRequest.Creneau creneau : request.creneaux()) {
            Horaire horaire = new Horaire();
            horaire.setParoisse(paroisse);
            horaire.setJourSemaine(dayOfWeek);
            horaire.setHeureCelebration(creneau.heureCelebration());
            horaire.setLibelle(normalizeLabel(creneau.libelle()));
            horaire.setIsActive(true);
            horaire.setStatusDel(false);
            horaire.setDateSpecifique(date);
            horaire.setUniqueSurParoisse(false);
            horaire.setProgrammeJourOverride(true);
            horaire.setNatureHonoraire(
                    creneau.natureHonoraire() != null
                            ? creneau.natureHonoraire()
                            : defaultNatureForDay(dayOfWeek)
            );
            custom.add(horaire);
        }

        List<Horaire> saved = horaireRepository.saveAll(custom);
        List<Horaire> weekly = horaireRepository
                .findByParoisseAndIsActiveTrueAndStatusDelFalseAndDateSpecifiqueIsNull(paroisse);
        var result = buildProgrammeDay(date, weekly, saved);
        notifyDate(paroissePublicId,date,previousProgramme,result,request.creneaux());
        return result;
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.HORAIRES_PUBLIC_ACTIVES, allEntries = true)
    public ProgrammeJourResponse resetProgrammeForDate(UUID paroissePublicId, LocalDate date) {
        if (date == null) {
            throw new BusinessRuleException("La date du programme est obligatoire");
        }
        assertEditableProgrammeDate(date);

        Paroisse paroisse = paroisseRepository.findByPublicIdAndStatusDelFalse(paroissePublicId)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        tenantAccessService.checkCatalogWriteAccess(paroisse);

        var previousProgramme = getProgramme(paroissePublicId, date, date).get(0);
        softDeleteDateSpecificSchedules(paroisse, date);
        List<Horaire> weekly = horaireRepository
                .findByParoisseAndIsActiveTrueAndStatusDelFalseAndDateSpecifiqueIsNull(paroisse);
        var result=buildProgrammeDay(date,weekly,List.of());
        notifyDate(paroissePublicId,date,previousProgramme,result,List.of());
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Horaire> resolveHorairesForDate(UUID paroissePublicId, LocalDate date) {
        if (date == null) {
            return List.of();
        }
        LecturesDepot lectures = LecturesDepot.enCours();
        LecturesDepot.Programme programme = lectures == null ? null : lectures.programmes.get(paroissePublicId);
        if (programme == null || !programme.couvre(date)) {
            Paroisse paroisse = programme != null ? programme.paroisse()
                    : paroisseRepository.findByPublicIdAndStatusDelFalse(paroissePublicId)
                            .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
            // Pendant un dépôt, une seule lecture couvre toutes les dates d'une trentaine.
            LocalDate fin = lectures == null ? date : date.plusDays(60);
            programme = new LecturesDepot.Programme(paroisse,
                    programme != null ? programme.semaine() : horaireRepository
                            .findByParoisseAndIsActiveTrueAndStatusDelFalseAndDateSpecifiqueIsNull(paroisse),
                    horaireRepository.findByParoisseAndIsActiveTrueAndStatusDelFalseAndDateSpecifiqueBetween(
                            paroisse, date, fin),
                    date, fin);
            if (lectures != null) lectures.programmes.put(paroissePublicId, programme);
        }
        List<Horaire> weekly = programme.semaine();
        List<Horaire> oneOffs = programme.dates().stream().filter(h -> date.equals(h.getDateSpecifique())).toList();

        ProgrammeJourResponse day = buildProgrammeDay(date, weekly, oneOffs);
        if (day.creneaux().isEmpty()) {
            return List.of();
        }
        Map<UUID, Horaire> byId = new LinkedHashMap<>();
        for (Horaire h : weekly) {
            byId.put(h.getPublicId(), h);
        }
        for (Horaire h : oneOffs) {
            byId.put(h.getPublicId(), h);
        }
        return day.creneaux().stream()
                .map(c -> byId.get(c.horairePublicId()))
                .filter(h -> h != null)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isDateSpecifiqueProgramme(UUID paroissePublicId, LocalDate date) {
        if (paroissePublicId == null || date == null) {
            return false;
        }
        return resolveHorairesForDate(paroissePublicId, date).stream()
                .anyMatch(h -> h.getDateSpecifique() != null && date.equals(h.getDateSpecifique()));
    }

    @Override
    @Transactional(readOnly = true)
    public void assertHoraireAllowedOnDate(Horaire horaire, LocalDate date) {
        if (horaire == null || date == null || horaire.getParoisse() == null) {
            return;
        }
        if (horaire.getDateSpecifique() != null && !horaire.getDateSpecifique().equals(date)) {
            throw new BusinessRuleException(
                    "Cet horaire est réservé à la date du " + horaire.getDateSpecifique()
            );
        }
        List<Horaire> allowed = resolveHorairesForDate(horaire.getParoisse().getPublicId(), date);
        boolean ok = allowed.stream().anyMatch(h -> h.getPublicId().equals(horaire.getPublicId()));
        if (!ok) {
            throw new BusinessRuleException(
                    "Cet horaire n'est pas au programme de la paroisse pour le " + date
                            + " (programme personnalisé, messe unique ou créneau ponctuel)"
            );
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void assertUniqueMassSlot(
            UUID paroissePublicId,
            LocalDate date,
            Horaire selectedHoraire,
            LocalTime heurePersonnalisee
    ) {
        if (paroissePublicId == null || date == null) {
            return;
        }
        List<Horaire> allowed = resolveHorairesForDate(paroissePublicId, date);
        List<Horaire> uniqueOnes = allowed.stream()
                .filter(h -> Boolean.TRUE.equals(h.getUniqueSurParoisse()))
                .toList();
        if (uniqueOnes.isEmpty()) {
            return;
        }
        Horaire unique = uniqueOnes.get(0);
        if (heurePersonnalisee != null) {
            throw new BusinessRuleException(
                    "Messe unique le " + date
                            + " : seule l'heure de cette célébration est autorisée ("
                            + unique.getHeureCelebration()
                            + ")"
            );
        }
        if (selectedHoraire == null
                || !selectedHoraire.getPublicId().equals(unique.getPublicId())) {
            throw new BusinessRuleException(
                    "Messe unique le " + date
                            + " : vous devez retenir l'horaire de "
                            + unique.getHeureCelebration()
            );
        }
    }

    @Override
    @CacheEvict(cacheNames = CacheConfig.HORAIRES_PUBLIC_ACTIVES, allEntries = true)
    public void deleteByPublicId(UUID publicId) {
        Horaire horaire = horaireRepository.findByPublicIdAndStatusDelFalse(publicId)
                .orElseThrow(() -> new ResourceNotFoundException("Horaire introuvable"));

        tenantAccessService.checkCatalogWriteAccess(horaire.getParoisse());

        horaire.setIsActive(false);
        horaire.setStatusDel(true);
        horaireRepository.save(horaire);
        notifyProgramme(horaire.getParoisse().getPublicId());
    }

    private void notifyProgramme(UUID parishId){
        horaireRepository.flush();events.publishEvent(new com.eyram.dev.church_project_spring.business.service.liturgy.ProgrammeChanged(parishId));
    }
    private void notifyDate(UUID parishId,LocalDate date,ProgrammeJourResponse before,ProgrammeJourResponse after,List<ProgrammeJourUpdateRequest.Creneau> input){
        var replacements=new LinkedHashMap<UUID,UUID>();var used=new HashSet<UUID>();
        for(var target:after.creneaux()){
            var hint=input.stream().filter(i->i.heureCelebration().equals(target.heureCelebration())).map(ProgrammeJourUpdateRequest.Creneau::horairePublicId).filter(java.util.Objects::nonNull).findFirst().orElse(null);
            var origin=before.creneaux().stream().filter(o->hint!=null?o.horairePublicId().equals(hint):o.heureCelebration().equals(target.heureCelebration())).filter(o->!used.contains(o.horairePublicId())).findFirst().orElse(null);
            if(origin!=null){replacements.put(origin.horairePublicId(),target.horairePublicId());used.add(origin.horairePublicId());}
        }
        var oldLeft=before.creneaux().stream().filter(o->!used.contains(o.horairePublicId())).toList();
        var newLeft=after.creneaux().stream().filter(o->!replacements.containsValue(o.horairePublicId())).toList();
        if(oldLeft.size()==1&&newLeft.size()==1)replacements.put(oldLeft.get(0).horairePublicId(),newLeft.get(0).horairePublicId());
        horaireRepository.flush();events.publishEvent(new com.eyram.dev.church_project_spring.business.service.liturgy.ProgrammeChanged(parishId,date,replacements));
    }

    private ProgrammeJourResponse buildProgrammeDay(
            LocalDate date,
            List<Horaire> weekly,
            List<Horaire> oneOffsForDay
    ) {
        JourSemaine jour = JourSemaine.fromDayOfWeek(date.getDayOfWeek());
        List<Horaire> customOverrides = oneOffsForDay.stream()
                .filter(h -> Boolean.TRUE.equals(h.getProgrammeJourOverride()))
                .toList();
        List<Horaire> regularOneOffs = oneOffsForDay.stream()
                .filter(h -> !Boolean.TRUE.equals(h.getProgrammeJourOverride()))
                .toList();
        List<Horaire> uniqueOnes = regularOneOffs.stream()
                .filter(h -> Boolean.TRUE.equals(h.getUniqueSurParoisse()))
                .toList();

        List<Horaire> resolved;
        boolean messeUnique;
        ModeProgrammeJour modeProgramme;
        if (!customOverrides.isEmpty()) {
            messeUnique = false;
            modeProgramme = ModeProgrammeJour.PERSONNALISE;
            resolved = customOverrides;
        } else if (!uniqueOnes.isEmpty()) {
            messeUnique = true;
            modeProgramme = ModeProgrammeJour.MESSE_UNIQUE;
            resolved = uniqueOnes;
        } else {
            messeUnique = false;
            List<Horaire> weeklyForDay = weekly.stream()
                    .filter(h -> h.getJourSemaine() == jour)
                    .toList();
            resolved = new ArrayList<>(weeklyForDay.size() + regularOneOffs.size());
            resolved.addAll(weeklyForDay);
            resolved.addAll(regularOneOffs);
            modeProgramme = regularOneOffs.isEmpty()
                    ? ModeProgrammeJour.HEBDOMADAIRE
                    : ModeProgrammeJour.HEBDOMADAIRE_AVEC_AJOUT;
        }

        List<ProgrammeJourResponse.Creneau> creneaux = resolved.stream()
                .sorted(Comparator.comparing(
                        Horaire::getHeureCelebration,
                        Comparator.nullsLast(Comparator.naturalOrder())
                ))
                .map(h -> new ProgrammeJourResponse.Creneau(
                        h.getPublicId(),
                        h.getHeureCelebration(),
                        h.getLibelle(),
                        h.getDateSpecifique() != null,
                        Boolean.TRUE.equals(h.getUniqueSurParoisse()),
                        Boolean.TRUE.equals(h.getProgrammeJourOverride()),
                        h.getNatureHonoraire() != null ? h.getNatureHonoraire().name() : null
                ))
                .toList();

        return new ProgrammeJourResponse(
                date,
                jour.name(),
                jour.getLibelle(),
                modeProgramme,
                messeUnique,
                creneaux
        );
    }

    private void assertEditableProgrammeDate(LocalDate date) {
        LocalDate today = LocalDate.now(ApplicationTimeConfig.BUSINESS_ZONE);
        if (date.isBefore(today)) {
            throw new BusinessRuleException("Le programme d'une date passée ne peut plus être modifié");
        }
    }

    private void softDeleteDateSpecificSchedules(Paroisse paroisse, LocalDate date) {
        List<Horaire> existing = horaireRepository
                .findByParoisseAndDateSpecifiqueAndStatusDelFalse(paroisse, date);
        if (existing.isEmpty()) {
            return;
        }
        for (Horaire horaire : existing) {
            horaire.setIsActive(false);
            horaire.setStatusDel(true);
        }
        horaireRepository.saveAll(existing);
        // Important : libère les index uniques (paroisse/date/heure) avant de recréer
        // la grille personnalisée dans la même transaction.
        horaireRepository.flush();
    }

    private static String normalizeLabel(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private NormalizedSlot normalizeRequest(HoraireRequest request, Horaire existing) {
        LocalDate dateSpecifique = request.dateSpecifique();
        boolean unique = Boolean.TRUE.equals(request.uniqueSurParoisse());

        if (unique && dateSpecifique == null) {
            throw new BusinessRuleException(
                    "Une messe unique sur la paroisse nécessite une date précise"
            );
        }

        JourSemaine jourSemaine;
        NatureForfaitEnum natureHonoraire = null;
        if (dateSpecifique != null) {
            JourSemaine fromDate = JourSemaine.fromDayOfWeek(dateSpecifique.getDayOfWeek());
            if (request.jourSemaine() != null && request.jourSemaine() != fromDate) {
                throw new BusinessRuleException(
                        "Le jour de la semaine doit correspondre à la date précise ("
                                + fromDate.getLibelle()
                                + ")"
                );
            }
            jourSemaine = fromDate;
            natureHonoraire = request.natureHonoraire() != null
                    ? request.natureHonoraire()
                    : defaultNatureForDay(fromDate);
        } else if (request.jourSemaine() != null) {
            jourSemaine = request.jourSemaine();
        } else if (existing != null && existing.getJourSemaine() != null) {
            jourSemaine = existing.getJourSemaine();
        } else {
            throw new BusinessRuleException("Le jour de la semaine est obligatoire pour un horaire hebdomadaire");
        }

        return new NormalizedSlot(jourSemaine, dateSpecifique, unique, natureHonoraire);
    }

    private static NatureForfaitEnum defaultNatureForDay(JourSemaine jour) {
        return jour == JourSemaine.DIMANCHE ? NatureForfaitEnum.DOMINICALE : NatureForfaitEnum.NORMALE;
    }

    private void assertNoConflict(
            Paroisse paroisse,
            NormalizedSlot slot,
            LocalTime heure,
            UUID excludePublicId
    ) {
        if (slot.dateSpecifique() != null) {
            boolean hourTaken = excludePublicId == null
                    ? horaireRepository.existsByParoisseAndDateSpecifiqueAndHeureCelebrationAndStatusDelFalse(
                    paroisse, slot.dateSpecifique(), heure)
                    : horaireRepository.existsOtherOneOffSlot(
                    paroisse, slot.dateSpecifique(), heure, excludePublicId);
            if (hourTaken) {
                throw new AlreadyExistException("Cet horaire existe déjà pour cette date sur la paroisse");
            }
            if (slot.uniqueSurParoisse()) {
                boolean uniqueTaken = excludePublicId == null
                        ? horaireRepository.existsByParoisseAndDateSpecifiqueAndUniqueSurParoisseTrueAndStatusDelFalse(
                        paroisse, slot.dateSpecifique())
                        : horaireRepository.existsOtherUniqueOnDate(
                        paroisse, slot.dateSpecifique(), excludePublicId);
                if (uniqueTaken) {
                    throw new AlreadyExistException(
                            "Une messe unique est déjà définie pour cette date sur la paroisse"
                    );
                }
            }
            return;
        }

        boolean weeklyTaken = excludePublicId == null
                ? horaireRepository.existsByJourSemaineAndHeureCelebrationAndParoisseAndDateSpecifiqueIsNullAndStatusDelFalse(
                slot.jourSemaine(), heure, paroisse)
                : horaireRepository.existsOtherWeeklySlot(
                paroisse, slot.jourSemaine(), heure, excludePublicId);
        if (weeklyTaken) {
            throw new AlreadyExistException("Cet horaire existe déjà pour cette paroisse");
        }
    }

    private record NormalizedSlot(
            JourSemaine jourSemaine,
            LocalDate dateSpecifique,
            boolean uniqueSurParoisse,
            NatureForfaitEnum natureHonoraire
    ) {
    }
}
