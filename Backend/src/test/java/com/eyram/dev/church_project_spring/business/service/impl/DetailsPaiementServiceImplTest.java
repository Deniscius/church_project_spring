package com.eyram.dev.church_project_spring.business.service.impl;

import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import com.eyram.dev.church_project_spring.business.entities.Demande;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.enums.StatutPaiementEnum;
import com.eyram.dev.church_project_spring.business.enums.StatutValidationEnum;
import com.eyram.dev.church_project_spring.business.mappers.DetailsPaiementMapper;
import com.eyram.dev.church_project_spring.business.repositories.DemandeRepository;
import com.eyram.dev.church_project_spring.business.repositories.DetailsPaiementRepository;
import com.eyram.dev.church_project_spring.business.repositories.FactureRepository;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.repositories.TypePaiementRepository;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.service.DemandePaymentEligibilityService;
import com.eyram.dev.church_project_spring.business.service.accounting.ParishLedgerService;
import com.eyram.dev.church_project_spring.business.service.payment.CashPaymentSupport;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DetailsPaiementServiceImplTest {

    @Mock private DetailsPaiementRepository detailsPaiementRepository;
    @Mock private TypePaiementRepository typePaiementRepository;
    @Mock private FactureRepository factureRepository;
    @Mock private DemandeRepository demandeRepository;
    @Mock private ParoisseRepository paroisseRepository;
    @Mock private DetailsPaiementMapper detailsPaiementMapper;
    @Mock private TenantAccessService tenantAccessService;
    @Mock private CashPaymentSupport cashPaymentSupport;
    @Mock private ParishLedgerService parishLedgerService;
    @Mock private DemandePaymentEligibilityService demandePaymentEligibilityService;

    @Test
    void encaisserCaisseRejectsDemandAwaitingValidationBeforePaymentLookup() {
        UUID demandeId = UUID.randomUUID();
        Paroisse parish = new Paroisse();
        parish.setPublicId(UUID.randomUUID());

        Demande demande = new Demande();
        demande.setPublicId(demandeId);
        demande.setParoisse(parish);
        demande.setStatutValidation(StatutValidationEnum.EN_ATTENTE);
        demande.setStatutPaiement(StatutPaiementEnum.NON_PAYE);

        when(demandeRepository.findForCashByPublicId(demandeId))
                .thenReturn(Optional.of(demande));
        doThrow(new BusinessRuleException("Validation requise"))
                .when(demandePaymentEligibilityService).assertCanStartPayment(demande);

        DetailsPaiementServiceImpl service = new DetailsPaiementServiceImpl(
                org.mockito.Mockito.mock(com.eyram.dev.church_project_spring.audit.AdministrativeAuditService.class),
                detailsPaiementRepository,
                org.mockito.Mockito.mock(com.eyram.dev.church_project_spring.business.repositories.CaisseRepository.class),
                typePaiementRepository,
                factureRepository,
                demandeRepository,
                paroisseRepository,
                detailsPaiementMapper,
                tenantAccessService,
                cashPaymentSupport,
                parishLedgerService,
                demandePaymentEligibilityService,
                org.mockito.Mockito.mock(com.eyram.dev.church_project_spring.business.service.caisse.AuteursGuichet.class)
        );

        assertThrows(BusinessRuleException.class, () -> service.encaisserCaisse(demandeId));
        verify(tenantAccessService).checkParoisseAccess(parish);
        verify(demandePaymentEligibilityService).assertCanStartPayment(demande);
        verify(typePaiementRepository, never()).findByModeAndStatusDelFalse(org.mockito.ArgumentMatchers.any());
        verify(demandeRepository, never()).save(demande);
    }
}
