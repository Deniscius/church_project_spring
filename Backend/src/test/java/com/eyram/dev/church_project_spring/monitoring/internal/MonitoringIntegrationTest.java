package com.eyram.dev.church_project_spring.monitoring.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.eyram.dev.church_project_spring.business.security.UserDetailsImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.bind.annotation.*;

@SpringBootTest(properties = {
        "app.admin-seed.enabled=false", "app.tenant-catalog.backfill-on-startup=false",
        "app.demande.unpaid-auto-cancel-enabled=false", "app.demande.unpaid-reminder-enabled=false",
        "app.demande.celebration-reminder-enabled=false", "app.demande.celebration-auto-complete-enabled=false",
        "app.rate-limit.demande-create-per-minute=3"})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "CI_POSTGRES_SMOKE", matches = "true")
class MonitoringIntegrationTest {
    @TestConfiguration static class Failing {
        @RestController static class FailingController {
            @GetMapping("/essai-panne/{code}") String fail(@PathVariable String code) {
                throw new IllegalStateException("Panne pour kossi@exemple.tg");
            }
        }
    }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MonitoringRecorder recorder;
    @Autowired MonitoringStore store;
    @Autowired ObjectMapper json;

    @BeforeEach void clean() {
        recorder.flush();
        jdbc.update("DELETE FROM monitoring_incident");
        jdbc.update("DELETE FROM monitoring_snapshot");
    }

    @Test void onlyTheGlobalSuperAdminCanReadTheSpace() throws Exception {
        mvc.perform(get("/monitoring")).andExpect(status().isUnauthorized());
        mvc.perform(get("/monitoring").with(user(true, "finance:read"))).andExpect(status().isForbidden());
        mvc.perform(get("/monitoring").with(user(false, "system:admin"))).andExpect(status().isForbidden());
        mvc.perform(get("/monitoring/incidents").with(user(false, "system:admin"))).andExpect(status().isForbidden());
        mvc.perform(get("/monitoring").with(user(true, "system:admin"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.services[?(@.code=='DATABASE')].state").value("OK"))
                .andExpect(jsonPath("$.tasks[?(@.code=='SubscriptionExpiryJob.scheduledSweep')]").exists())
                .andExpect(jsonPath("$.points.length()").value(org.hamcrest.Matchers.greaterThan(90)));
        mvc.perform(get("/monitoring?hours=5").with(user(true, "system:admin"))).andExpect(status().isBadRequest());
    }

    @Test void theReferenceShownToThePersonFindsTheError() throws Exception {
        String body = mvc.perform(get("/essai-panne/MS-SECRET-42").with(user(true, "system:admin")))
                .andExpect(status().isInternalServerError()).andReturn().getResponse().getContentAsString();
        String reference = json.readTree(body).get("traceId").asText();
        recorder.flush();
        mvc.perform(get("/monitoring/incidents").param("reference", reference).with(user(true, "system:admin")))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].location").value("GET /essai-panne/{code}"))
                .andExpect(jsonPath("$[0].errorType").value("java.lang.IllegalStateException"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("kossi"))))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("SECRET"))));
    }

    @Test void aResolvedCauseReopensWhenItComesBack() throws Exception {
        store.save(incident(), "v1");
        UUID id = jdbc.queryForObject("SELECT id FROM monitoring_incident", UUID.class);
        mvc.perform(post("/monitoring/incidents/{id}/resolve", id).with(user(true, "system:admin"))).andExpect(status().isNoContent());
        mvc.perform(post("/monitoring/incidents/{id}/resolve", UUID.randomUUID()).with(user(true, "system:admin"))).andExpect(status().isNotFound());
        assertThat(store.openCount()).isZero();
        assertThat(store.incidents(true, null, 10)).hasSize(1);
        store.save(incident(), "v2");
        assertThat(store.incidents(false, null, 10)).singleElement().satisfies(i -> {
            assertThat(i.occurrences()).isEqualTo(2);
            assertThat(i.reopened()).isEqualTo(1);
            assertThat(i.version()).isEqualTo("v2");
        });
    }

    @Test void stopsRestartsAndDatabaseOutagesAreTold() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS), t = now.minus(60, ChronoUnit.MINUTES);
        UUID first = UUID.randomUUID(), second = UUID.randomUUID(), third = UUID.randomUUID();
        point(t, first, t, true); point(t.plusSeconds(60), first, t, true);
        point(t.plusSeconds(120), first, t, false); point(t.plusSeconds(180), first, t, false); point(t.plusSeconds(240), first, t, true);
        Instant afterStop = t.plusSeconds(1200);
        point(afterStop, second, afterStop, true);
        Instant quick = afterStop.plusSeconds(90);
        point(quick, third, quick, true);
        assertThat(store.interruptions(t.minusSeconds(60), now)).extracting("kind").containsExactly("REDEMARRAGE", "ARRET", "BASE");
        assertThat(store.interruptions(t.minusSeconds(60), now)).filteredOn(i -> i.kind().equals("BASE")).singleElement()
                .satisfies(i -> assertThat(java.time.Duration.between(i.from(), i.until())).hasSeconds(120));
        // Un arrêt commencé avant la période affichée reste visible.
        assertThat(store.interruptions(t.plusSeconds(600), now)).extracting("kind").contains("ARRET");
        assertThat(store.totals(t.minusSeconds(1)).requests()).isEqualTo(70);
        assertThat(store.totals(t.minusSeconds(1)).averageMs()).isEqualTo(20);
    }

    @Test void browserErrorsArePublicCleanedAndLimited() throws Exception {
        String report = "{\"type\":\"TypeError\",\"message\":\"x is null pour kossi@exemple.tg\",\"page\":\"/suivi/MS-MG-12\"}";
        for (int n = 0; n < 3; n++) {
            mvc.perform(post("/monitoring/browser-errors").contentType("application/json").content(report)).andExpect(status().isAccepted());
        }
        mvc.perform(post("/monitoring/browser-errors").contentType("application/json").content(report)).andExpect(status().isTooManyRequests());
        recorder.flush();
        assertThat(store.incidents(false, null, 10)).singleElement().satisfies(i -> {
            assertThat(i.source()).isEqualTo("NAVIGATEUR");
            assertThat(i.occurrences()).isEqualTo(3);
            assertThat(i.location()).isEqualTo("/suivi/:id");
            assertThat(i.title()).doesNotContain("kossi");
        });
    }

    private void point(Instant at, UUID instance, Instant started, boolean database) {
        store.save(new MonitoringStore.Snapshot(at, instance, started, null, database, 10, 1, 200, 50, 100, 400, 1, 8));
    }
    private static Incident incident() {
        return new Incident("SERVEUR", "ERREUR", "Échec", "GET /x", "X", "E", "m", "s", "f", Instant.now().plusMillis(5), UUID.randomUUID());
    }
    private static RequestPostProcessor user(boolean global, String authority) {
        var principal = mock(UserDetailsImpl.class);
        when(principal.isGlobal()).thenReturn(global);
        when(principal.getPublicId()).thenReturn(UUID.randomUUID());
        when(principal.getUsername()).thenReturn("concepteur");
        when(principal.getFullName()).thenReturn("Concepteur");
        return authentication(new UsernamePasswordAuthenticationToken(principal, null,
                java.util.List.of(new SimpleGrantedAuthority(authority))));
    }
}
