package com.eyram.dev.church_project_spring.notifications;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Freine les e-mails que n'importe quel visiteur peut faire partir : ils ne doivent ni inonder la boîte de
 * quelqu'un, ni épuiser les envois gratuits du jour. En mémoire : le service tourne sur une seule machine.
 */
@Component
public class MailRequestLimits {
    private static final Duration HOUR = Duration.ofHours(1);
    private static final Duration DAY = Duration.ofDays(1);

    private final Clock clock;
    private final Cache<String, List<Instant>> sent =
            Caffeine.newBuilder().expireAfterWrite(DAY).maximumSize(20_000).build();

    public MailRequestLimits(Clock clock) {
        this.clock = clock;
    }

    /** Vrai si un message peut partir : délai minimal entre deux, puis nombre par heure, pour un même destinataire. */
    public boolean allow(String kind, String recipient, Duration gap, int perHour) {
        return take(kind + '|' + recipient.trim().toLowerCase(Locale.ROOT), gap, HOUR, perHour);
    }

    /** Vrai tant que le plafond du jour, tous destinataires confondus, n'est pas atteint. */
    public boolean allowToday(String kind, int perDay) {
        return take(kind, Duration.ZERO, DAY, perDay);
    }

    private boolean take(String key, Duration gap, Duration window, int max) {
        boolean[] allowed = new boolean[1];
        Instant now = clock.instant();
        sent.asMap().compute(key, (k, known) -> {
            List<Instant> recent = new ArrayList<>(known == null ? List.of() : known);
            recent.removeIf(at -> !at.isAfter(now.minus(window)));
            allowed[0] = recent.size() < max
                    && (recent.isEmpty() || !recent.get(recent.size() - 1).plus(gap).isAfter(now));
            if (allowed[0]) recent.add(now);
            return recent;
        });
        return allowed[0];
    }
}
