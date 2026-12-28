package com.eyram.dev.church_project_spring.architecture;

import com.eyram.dev.church_project_spring.ChurchProjectSpringApplication;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;
import static org.assertj.core.api.Assertions.*;

class ModulithArchitectureTest {
    private static final String ROOT="com.eyram.dev.church_project_spring";
    private static final ApplicationModules MODULES=ApplicationModules.of(ChurchProjectSpringApplication.class);

    @Test void modulesHaveNoCyclesUndeclaredDependenciesOrInternalAccess() {
        MODULES.verify();
    }
    @Test void everyProductionTypeBelongsToAnExplicitClosedModule() {
        assertThat(MODULES.stream().map(module->module.getIdentifier().toString()))
                .containsExactlyInAnyOrder("business","audit","notifications","documents","shared","monitoring");
        var classes=new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(ROOT);
        assertThat(classes.stream()
                .filter(type->!type.getName().equals(ChurchProjectSpringApplication.class.getName()))
                .filter(type->MODULES.getModuleByType(type.getName()).isEmpty())
                .map(type->type.getName()).toList()).isEmpty();
        assertThat(MODULES.stream()).noneMatch(module->module.isOpen());
    }
    @Test void infrastructureRepositoriesAreNotPublicModuleContracts() {
        var audit=MODULES.getModuleByName("audit").orElseThrow();
        assertThat(audit.isExposed(com.eyram.dev.church_project_spring.audit.AdministrativeAuditService.class)).isTrue();
        assertThat(audit.isExposed(com.eyram.dev.church_project_spring.audit.internal.AdministrativeAuditEventRepository.class)).isFalse();
        var mail=MODULES.getModuleByName("notifications").orElseThrow();
        assertThat(mail.isExposed(com.eyram.dev.church_project_spring.notifications.AppMailService.class)).isTrue();
        assertThat(mail.isExposed(com.eyram.dev.church_project_spring.notifications.internal.MailOutbox.class)).isFalse();
    }
    @Test void generateArchitectureDocumentationFromActualModuleGraph() {
        new Documenter(MODULES).writeDocumentation();
    }
}
