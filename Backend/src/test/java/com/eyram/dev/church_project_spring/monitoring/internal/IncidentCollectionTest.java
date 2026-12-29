package com.eyram.dev.church_project_spring.monitoring.internal;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessResourceFailureException;

class IncidentCollectionTest {
    private static final String ROOT = "com.eyram.dev.church_project_spring.";
    private final IncidentBuffer buffer = new IncidentBuffer();
    private final IncidentAppender appender = new IncidentAppender(buffer);

    @BeforeEach void attach() { appender.attach(); }
    @AfterEach void detach() { appender.detach(); MDC.clear(); }

    @Test void identicalErrorsAreGroupedWithTheirReferences() {
        var log = LoggerFactory.getLogger(ROOT + "business.config.ExampleJob");
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        for (UUID id : new UUID[]{first, second}) {
            MDC.put("requestId", id.toString());
            log.error("Échec de {} [traceId={}]", "Kossi Mensah", id, new IllegalStateException("tel 90123456"));
        }
        var incidents = buffer.drain();
        assertThat(incidents).hasSize(1);
        var incident = incidents.get(0);
        assertThat(incident.occurrences).isEqualTo(2);
        assertThat(incident.requestIds).containsExactly(second, first);
        assertThat(incident.title).isEqualTo("Échec de …");
        assertThat(incident.component).isEqualTo("ExampleJob");
        assertThat(incident.message + incident.stack).doesNotContain("90123456", "Kossi");
    }

    @Test void scheduledTaskFailureIsAttributedToTheTask() throws Exception {
        var thread = new Thread(() -> LoggerFactory.getLogger(ROOT + "business.config.ExampleJob")
                .error("Échec du balayage", new IllegalStateException()), "app-scheduled-1");
        thread.start(); thread.join();
        assertThat(buffer.drain()).singleElement().satisfies(i -> assertThat(i.source).isEqualTo("TACHE"));
    }

    @Test void aLostDatabaseIsNamedInPlainWords() {
        LoggerFactory.getLogger(ROOT + "business.utils.exception.GlobalExceptionHandler").error("Unhandled exception on {} [traceId={}]", "/x", "y",
                new org.springframework.transaction.CannotCreateTransactionException("x", new java.net.SocketException("Broken pipe")));
        assertThat(buffer.drain()).singleElement().satisfies(i -> assertThat(i.title).isEqualTo("Base de données injoignable pendant une requête"));
    }

    @Test void refusedLoginsAndOwnMessagesAreNotIncidents() {
        LoggerFactory.getLogger(ROOT + "business.security.MultiTenantAuthService").warn("Failed authentication");
        LoggerFactory.getLogger(ROOT + "monitoring.internal.MonitoringRecorder").error("boom", new RuntimeException());
        LoggerFactory.getLogger("org.hibernate.engine.jdbc.spi.SqlExceptionHelper").error("raw values Kossi");
        assertThat(buffer.drain()).isEmpty();
        LoggerFactory.getLogger(ROOT + "business.service.payment.saspay.SasPayClient").warn("SasPay HTTP {}", 503);
        assertThat(buffer.drain()).singleElement().satisfies(i -> assertThat(i.severity).isEqualTo("AVERTISSEMENT"));
    }

    @Test void browserReportsCannotEvictServerErrors() {
        for (int n = 0; n < 500; n++) buffer.add(incident(Incident.BROWSER, "navigateur " + n));
        buffer.add(incident(Incident.SERVER, "serveur"));
        assertThat(buffer.drain()).hasSize(41).last().satisfies(i -> assertThat(i.source).isEqualTo("SERVEUR"));
    }

    @Test void nothingIsLostWhileTheDatabaseIsDown() {
        var store = mock(MonitoringStore.class);
        when(store.ping()).thenThrow(new DataAccessResourceFailureException("down"));
        doThrow(new DataAccessResourceFailureException("down")).when(store).save(any(Incident.class), any());
        var recorder = new MonitoringRecorder(store, new HttpMetrics(new SimpleMeterRegistry()), buffer, new ServerIdentity(""), new com.eyram.dev.church_project_spring.shared.DatabaseRest(false));
        buffer.add(incident(Incident.SERVER, "avant"));
        recorder.snapshot(); recorder.flush(); recorder.snapshot();
        verify(store, never()).save(any(MonitoringStore.Snapshot.class));

        reset(store);
        recorder.snapshot(); recorder.flush();
        verify(store, times(2)).save(argThat((MonitoringStore.Snapshot s) -> !s.databaseOk()));
        verify(store, times(1)).save(argThat((MonitoringStore.Snapshot s) -> s.databaseOk()));
        verify(store).save(argThat((Incident i) -> i.title.equals("avant")), any());
        verify(store).save(argThat((Incident i) -> i.title.equals("Base de données injoignable") && i.occurrences == 2), any());
    }

    @Test void measuresWaitWhileTheDatabaseRests() {
        var store = mock(MonitoringStore.class);
        var rest = mock(com.eyram.dev.church_project_spring.shared.DatabaseRest.class);
        var recorder = new MonitoringRecorder(store, new HttpMetrics(new SimpleMeterRegistry()), buffer, new ServerIdentity(""), rest);
        recorder.snapshot(); recorder.snapshot();
        verifyNoInteractions(store);
        assertThat(buffer.drain()).isEmpty();
        when(rest.awake()).thenReturn(true);
        recorder.snapshot();
        verify(store, times(3)).save(argThat((MonitoringStore.Snapshot s) -> s.databaseOk()));
    }

    private static Incident incident(String source, String title) {
        return new Incident(source, "ERREUR", title, "/", "Test", null, null, null, null, java.time.Instant.now(), null);
    }
}
