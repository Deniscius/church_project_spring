package com.eyram.dev.church_project_spring.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;

class DatabaseRestTest {
    private final Clock clock = mock(Clock.class);

    private DatabaseRest at(String time) {
        now(time);
        return new DatabaseRest(true, clock);
    }

    private void now(String time) {
        when(clock.instant()).thenReturn(Instant.parse("2027-01-10T" + time + "Z"));
    }

    private static void visit(DatabaseRest rest, String path, String agent) throws Exception {
        var request = new MockHttpServletRequest("GET", path);
        if (agent != null) request.addHeader("User-Agent", agent);
        rest.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());
    }

    @Test
    void theDatabaseRestsFiveMinutesAfterTheLastVisitor() throws Exception {
        var rest = at("10:10:00");
        now("10:14:59");
        assertThat(rest.awake()).isTrue();
        visit(rest, "/demandes", "Mozilla/5.0");
        now("10:19:58");
        assertThat(rest.awake()).isTrue();
        now("10:20:00");
        assertThat(rest.awake()).isFalse();
    }

    @Test
    void robotsWatchingTheServerDoNotWakeIt() throws Exception {
        var rest = at("10:10:00");
        now("10:30:00");
        visit(rest, "/actuator/health", null);
        visit(rest, "/", "Mozilla/5.0");
        visit(rest, "/paroisses", "Mozilla/5.0+(compatible; UptimeRobot/2.0; http://www.uptimerobot.com/)");
        assertThat(rest.awake()).isFalse();
    }

    @Test
    void backgroundWorkMeetsAtTheTopOfEachHour() {
        var rest = at("10:10:00");
        now("11:02:59");
        assertThat(rest.awake()).isTrue();
        now("11:03:00");
        assertThat(rest.awake()).isFalse();
    }
}
