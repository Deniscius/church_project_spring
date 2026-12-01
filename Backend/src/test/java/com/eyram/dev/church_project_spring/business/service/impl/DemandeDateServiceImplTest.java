package com.eyram.dev.church_project_spring.business.service.impl;

import com.eyram.dev.church_project_spring.shared.BusinessRuleException;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import com.eyram.dev.church_project_spring.business.entities.Demande;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.mappers.DemandeDateMapper;
import com.eyram.dev.church_project_spring.business.repositories.DemandeDateRepository;
import com.eyram.dev.church_project_spring.business.repositories.DemandeRepository;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.service.DemandeSchedulingPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

@ExtendWith(MockitoExtension.class)
class DemandeDateServiceImplTest {

    @Mock
    private DemandeDateRepository demandeDateRepository;
    @Mock
    private DemandeRepository demandeRepository;
    @Mock
    private DemandeDateMapper demandeDateMapper;
    @Mock
    private TenantAccessService tenantAccessService;
    @Mock
    private DemandeSchedulingPolicy schedulingPolicy;

    @Test
    void getByDemandeRejectsAnotherParishBeforeLoadingDates() {
        UUID demandeId = UUID.randomUUID();
        Paroisse otherParish = new Paroisse();
        otherParish.setId(2L);
        otherParish.setPublicId(UUID.randomUUID());

        Demande demande = new Demande();
        demande.setPublicId(demandeId);
        demande.setParoisse(otherParish);

        when(demandeRepository.findByPublicIdAndStatusDelFalse(demandeId))
                .thenReturn(Optional.of(demande));
        org.mockito.Mockito.doThrow(new AccessDeniedException("Accès refusé"))
                .when(tenantAccessService).checkParoisseAccess(otherParish);

        DemandeDateServiceImpl service = new DemandeDateServiceImpl(
                demandeDateRepository,
                demandeRepository,
                demandeDateMapper,
                tenantAccessService,
                schedulingPolicy
        );

        assertThrows(AccessDeniedException.class, () -> service.getByDemande(demandeId));
        verify(demandeDateRepository, never())
                .findByDemandeAndStatusDelFalseOrderByOrdreAsc(demande);
    }
    @Test
    void updateRejectsMovingDateToAnotherParishEvenForGlobalActor() {
        var origin = new Paroisse();
        origin.setPublicId(UUID.randomUUID());
        var target = new Paroisse();
        target.setPublicId(UUID.randomUUID());
        var sourceDemand = new Demande();
        sourceDemand.setPublicId(UUID.randomUUID());
        sourceDemand.setParoisse(origin);
        var targetDemand = new Demande();
        targetDemand.setPublicId(UUID.randomUUID());
        targetDemand.setParoisse(target);
        var date = new com.eyram.dev.church_project_spring.business.entities.DemandeDate();
        date.setPublicId(UUID.randomUUID());
        date.setDemande(sourceDemand);
        when(demandeDateRepository.findByPublicIdAndStatusDelFalse(date.getPublicId()))
                .thenReturn(Optional.of(date));
        when(demandeRepository.findByPublicIdAndStatusDelFalse(targetDemand.getPublicId()))
                .thenReturn(Optional.of(targetDemand));
        var service = new DemandeDateServiceImpl(demandeDateRepository, demandeRepository,
                demandeDateMapper, tenantAccessService, schedulingPolicy);
        var request = new com.eyram.dev.church_project_spring.business.DTO.request.DemandeDateRequest(
                1, java.time.LocalDate.now().plusDays(10), targetDemand.getPublicId());

        assertThrows(com.eyram.dev.church_project_spring.shared.BusinessRuleException.class,
                () -> service.update(date.getPublicId(), request));
        org.mockito.Mockito.verifyNoInteractions(demandeDateMapper, schedulingPolicy);
        verify(demandeDateRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void movingWithinParishUsesTargetScheduleInsteadOfKeepingOldSlot() {
        var parish = new Paroisse();
        parish.setPublicId(UUID.randomUUID());
        var source = new Demande();
        source.setPublicId(UUID.randomUUID());
        source.setParoisse(parish);
        var target = new Demande();
        target.setPublicId(UUID.randomUUID());
        target.setParoisse(parish);
        var slot = new com.eyram.dev.church_project_spring.business.entities.Horaire();
        slot.setHeureCelebration(java.time.LocalTime.of(11, 0));
        target.setHoraire(slot);
        var date = new com.eyram.dev.church_project_spring.business.entities.DemandeDate();
        date.setPublicId(UUID.randomUUID());
        date.setDemande(source);
        date.setOrdre(1);
        date.setHeurePersonnalisee(java.time.LocalTime.of(7, 0));
        date.setDateCelebration(java.time.LocalDate.now().plusDays(10));
        when(demandeDateRepository.findByPublicIdAndStatusDelFalse(date.getPublicId())).thenReturn(Optional.of(date));
        when(demandeRepository.findByPublicIdAndStatusDelFalse(target.getPublicId())).thenReturn(Optional.of(target));
        when(demandeDateRepository.save(date)).thenReturn(date);
        var service = new DemandeDateServiceImpl(demandeDateRepository, demandeRepository,
                demandeDateMapper, tenantAccessService, schedulingPolicy);
        var request = new com.eyram.dev.church_project_spring.business.DTO.request.DemandeDateRequest(
                1, date.getDateCelebration(), target.getPublicId());

        service.update(date.getPublicId(), request);

        org.junit.jupiter.api.Assertions.assertSame(target, date.getDemande());
        org.junit.jupiter.api.Assertions.assertSame(slot, date.getHoraire());
        org.junit.jupiter.api.Assertions.assertNull(date.getHeurePersonnalisee());
        verify(schedulingPolicy).validate(request.dateCelebration(), slot.getHeureCelebration(), null);
    }

}
