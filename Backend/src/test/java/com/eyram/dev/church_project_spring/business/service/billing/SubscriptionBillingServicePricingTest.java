package com.eyram.dev.church_project_spring.business.service.billing;

import com.eyram.dev.church_project_spring.business.config.SasPayProperties;
import com.eyram.dev.church_project_spring.business.config.PlatformBillingProperties;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.entities.ParoisseAbonnement;
import com.eyram.dev.church_project_spring.business.entities.PlanSaas;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseAbonnementRepository;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseAccessRepository;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.service.PlanSaasService;
import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.business.service.ProfessionalEmailService;
import com.eyram.dev.church_project_spring.business.service.payment.saspay.SasPayClient;
import com.eyram.dev.church_project_spring.business.service.payment.saspay.SasPayCheckoutStore;
import com.eyram.dev.church_project_spring.business.service.tenant.TenantCatalogBootstrapService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.CacheManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubscriptionBillingServicePricingTest {

    @Mock private ParoisseRepository paroisseRepository;
    @Mock private ParoisseAbonnementRepository abonnementRepository;
    @Mock private SasPayClient sasPayClient;
    @Mock private SasPayCheckoutStore sasPayCheckoutStore;
    @Mock private SasPayProperties sasPayProperties;
    @Mock private PlatformBillingProperties properties;
    @Mock private PlanSaasService planSaasService;
    @Mock private TenantCatalogBootstrapService tenantCatalogBootstrapService;
    @Mock private TenantAccessService tenantAccessService;
    @Mock private ProfessionalEmailService professionalEmailService;
    @Mock private ParoisseAccessRepository paroisseAccessRepository;
    @Mock private UserRepository userRepository;
    @Mock private TransactionTemplate transactionTemplate;
    @Mock private CacheManager cacheManager;
    @Mock private AdministrativeAuditService administrativeAuditService;

    private SubscriptionBillingService service;

    @BeforeEach
    void setUp() {
        service = new SubscriptionBillingService(
                paroisseRepository,
                abonnementRepository,
                sasPayClient,
                sasPayCheckoutStore,
                sasPayProperties,
                properties,
                planSaasService,
                tenantCatalogBootstrapService,
                tenantAccessService,
                professionalEmailService,
                paroisseAccessRepository,
                userRepository,
                transactionTemplate,
                cacheManager,
                administrativeAuditService
        );
    }

    @Test
    void createPending_snapshotsCurrentPriceAndDurationForDynamicPlan() {
        PlanSaas pricing = new PlanSaas();
        pricing.setCode("TRIMESTRIEL");
        pricing.setMontantXof(15_000);
        pricing.setDureeMois(3);

        Paroisse paroisse = new Paroisse();
        when(planSaasService.requireActive("TRIMESTRIEL")).thenReturn(pricing);
        when(abonnementRepository.save(any(ParoisseAbonnement.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ParoisseAbonnement saved = service.createPending(paroisse, "TRIMESTRIEL");

        assertEquals("TRIMESTRIEL", saved.getPlan());
        assertEquals(15_000, saved.getMontant());
        assertEquals(3, saved.getDureeMois());
        verify(abonnementRepository).save(saved);
    }
}
