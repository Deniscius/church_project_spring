package com.eyram.dev.church_project_spring.audit;

import com.eyram.dev.church_project_spring.audit.internal.AdministrativeAuditEventRepository;
import com.eyram.dev.church_project_spring.business.service.DemandeService;
import com.eyram.dev.church_project_spring.notifications.AppMailService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;

@ApplicationModuleTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@TestPropertySource(properties={"app.admin-seed.enabled=false", "app.tenant-catalog.backfill-on-startup=false"})
@EnabledIfEnvironmentVariable(named="CI_POSTGRES_SMOKE",matches="true")
@Transactional
class AuditModuleIntegrationTest {
    @Autowired AdministrativeAuditService audit;
    @Autowired AdministrativeAuditEventRepository events;
    @Autowired ApplicationContext context;

    @Test void auditPersistsInStandaloneModuleWithoutBusinessOrMailBeans() {
        assertThat(context.getBeansOfType(DemandeService.class)).isEmpty();
        assertThat(context.getBeansOfType(AppMailService.class)).isEmpty();
        UUID target=UUID.randomUUID();
        audit.record("MODULE_TEST","USER",target,null,"Standalone module");
        assertThat(events.findTop200ByOrderByOccurredAtDesc())
                .anySatisfy(event->{
                    assertThat(event.getTargetPublicId()).isEqualTo(target);
                    assertThat(event.getActorUsername()).isEqualTo("SYSTEM");
                    assertThat(event.getOutcome()).isEqualTo("SUCCESS");
                });
    }
}
