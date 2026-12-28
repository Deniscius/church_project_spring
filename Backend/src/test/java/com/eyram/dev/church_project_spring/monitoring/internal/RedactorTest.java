package com.eyram.dev.church_project_spring.monitoring.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RedactorTest {
    @Test void personalDataAndSecretsAreRemoved() {
        String text = Redactor.clean("Envoi à awa.k@exemple.tg refusé, tel +228 90 12 34 56, demande MS-MG-C4CA4238A0, "
                + "id 7b1e0f0e-1111-4222-8333-123456789abc, jeton eyJhbGciOiJIUzI1NiJ9abcdef123456 "
                + "https://exemple.tg/x?token=secret nom='Kossi Mensah'", 500);
        assertThat(text).doesNotContain("awa", "90 12", "C4CA", "7b1e0f0e", "eyJ", "secret", "Kossi")
                .contains("[e-mail]", "[numéro]", "[code]", "[id]", "[jeton]");
    }

    @Test void constraintNameSurvivesButNotTheOffendingValue() {
        String text = Redactor.clean("ERROR: duplicate key value violates unique constraint \"uk_users_email\"\n"
                + "  Detail: Key (nom)=(Kossi) already exists.", 500);
        assertThat(text).contains("uk_users_email").doesNotContain("Kossi");
    }

    @Test void usefulNumbersStayReadable() {
        assertThat(Redactor.clean("Connection is not available, request timed out after 10001ms (total=8, active=8)", 500))
                .contains("10001ms", "active=8");
    }

    @Test void pagePathLosesIdentifiers() {
        assertThat(Redactor.path("/admin/demandes/12ab-99/modifier?code=1")).isEqualTo("/admin/demandes/:id/modifier");
        assertThat(Redactor.path("javascript:alert(1)")).isEqualTo("/");
    }
}
