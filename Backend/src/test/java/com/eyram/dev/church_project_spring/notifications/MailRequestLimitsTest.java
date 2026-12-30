package com.eyram.dev.church_project_spring.notifications;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class MailRequestLimitsTest {
    private Instant now = Instant.parse("2027-01-01T08:00:00Z");
    private final MailRequestLimits limits = new MailRequestLimits(new Clock() {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    });

    @Test
    void oneAddressCannotBeFlooded() {
        assertThat(ask("Ama@exemple.test")).isTrue();
        assertThat(ask(" ama@exemple.test")).isFalse();
        assertThat(ask("kossi@exemple.test")).isTrue();
        now = now.plusSeconds(46);
        assertThat(ask("ama@exemple.test")).isTrue();
        now = now.plusSeconds(46);
        assertThat(ask("ama@exemple.test")).isFalse();
        now = now.plusSeconds(3600);
        assertThat(ask("ama@exemple.test")).isTrue();
    }

    @Test
    void theDailyCeilingCoversEveryone() {
        assertThat(limits.allowToday("codes", 2)).isTrue();
        assertThat(limits.allowToday("codes", 2)).isTrue();
        assertThat(limits.allowToday("codes", 2)).isFalse();
        now = now.plus(Duration.ofDays(1));
        assertThat(limits.allowToday("codes", 2)).isTrue();
    }

    private boolean ask(String address) {
        return limits.allow("code", address, Duration.ofSeconds(45), 2);
    }
}
