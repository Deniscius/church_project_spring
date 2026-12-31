package com.eyram.dev.church_project_spring.business.service.catechism;

import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Les rencontres de catéchèse pour l'agenda et l'occupation des salles : l'heure et le lieu, jamais un nom d'enfant. */
@Component
@RequiredArgsConstructor
public class CatechismCalendar {
    private final JdbcTemplate jdbc;

    public record Session(UUID groupId, String name, LocalDate date, LocalTime time, int durationMinutes, String place) {}

    public List<Session> sessions(long pid, LocalDate from, LocalDate to) {
        var result = new ArrayList<Session>();
        jdbc.query("""
                SELECT g.public_id,g.name,g.weekday,g.at_time,g.duration_minutes,g.place,greatest(y.starts_on,?) first_day,least(y.ends_on,?) last_day
                FROM catechism_group g JOIN catechism_year y ON y.paroisse_id=g.paroisse_id AND y.school_year=g.school_year
                WHERE g.paroisse_id=? AND g.weekday IS NOT NULL AND y.starts_on<=? AND y.ends_on>=? ORDER BY g.name LIMIT 500""", r -> {
            var last = r.getObject("last_day", LocalDate.class);
            var day = r.getObject("first_day", LocalDate.class).with(TemporalAdjusters.nextOrSame(DayOfWeek.valueOf(r.getString("weekday"))));
            for (; !day.isAfter(last); day = day.plusWeeks(1)) {
                result.add(new Session(r.getObject("public_id", UUID.class), r.getString("name"), day, r.getObject("at_time", LocalTime.class), r.getInt("duration_minutes"), r.getString("place")));
            }
        }, from, to, pid, to, from);
        return result;
    }
}
