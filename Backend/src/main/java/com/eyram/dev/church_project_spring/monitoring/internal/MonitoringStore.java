package com.eyram.dev.church_project_spring.monitoring.internal;

import com.eyram.dev.church_project_spring.monitoring.MonitoringIncident;
import com.eyram.dev.church_project_spring.monitoring.MonitoringOverview.*;
import java.sql.*;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class MonitoringStore {
    /** Trois mesures manquées : au-delà, le serveur est considéré comme arrêté. */
    static final Duration GAP = Duration.ofMinutes(3);
    private static final int MAX_BROWSER_ROWS = 300;
    private final JdbcTemplate jdbc;

    record Snapshot(Instant at, UUID instance, Instant startedAt, String version, boolean databaseOk, long requests,
            long serverErrors, long durationMs, int maxMs, int heapUsedMb, int heapMaxMb, Integer dbActive, Integer dbMax) {}

    void save(Snapshot s) {
        jdbc.update("""
                INSERT INTO monitoring_snapshot(taken_at,instance_id,started_at,version,database_ok,requests,server_errors,
                  duration_ms,max_ms,heap_used_mb,heap_max_mb,db_active,db_max) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
                """, ts(s.at), s.instance, ts(s.startedAt), s.version, s.databaseOk, s.requests, s.serverErrors,
                s.durationMs, s.maxMs, s.heapUsedMb, s.heapMaxMb, s.dbActive, s.dbMax);
    }

    /** Une cause qui revient après avoir été marquée résolue est rouverte. */
    void save(Incident i, String version) {
        String[] references = i.requestIds.stream().map(UUID::toString).toArray(String[]::new);
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                INSERT INTO monitoring_incident AS known (id,fingerprint,source,severity,title,location,component,error_type,
                  message,stack,version,occurrences,first_seen,last_seen,request_ids)
                SELECT ?,?,?,?,?,?,?,?,?,?,?,?,?,?,?::uuid[]
                WHERE ?<>'NAVIGATEUR' OR EXISTS(SELECT 1 FROM monitoring_incident WHERE fingerprint=?)
                  OR (SELECT count(*) FROM monitoring_incident WHERE source='NAVIGATEUR')<?
                ON CONFLICT(fingerprint) DO UPDATE SET
                  occurrences=known.occurrences+excluded.occurrences,
                  last_seen=greatest(known.last_seen,excluded.last_seen),
                  request_ids=(excluded.request_ids||known.request_ids)[1:20],
                  message=excluded.message,stack=excluded.stack,version=excluded.version,
                  reopened=known.reopened+CASE WHEN known.resolved_at<excluded.last_seen THEN 1 ELSE 0 END,
                  resolved_by=CASE WHEN known.resolved_at<excluded.last_seen THEN NULL ELSE known.resolved_by END,
                  resolved_at=CASE WHEN known.resolved_at<excluded.last_seen THEN NULL ELSE known.resolved_at END
                """);
            Object[] values = {UUID.randomUUID(), i.fingerprint, i.source, i.severity, i.title, i.location, i.component,
                    i.errorType, i.message, i.stack, version, i.occurrences, ts(i.firstSeen), ts(i.lastSeen),
                    connection.createArrayOf("uuid", references), i.source, i.fingerprint, MAX_BROWSER_ROWS};
            for (int n = 0; n < values.length; n++) statement.setObject(n + 1, values[n]);
            return statement;
        });
    }

    List<MonitoringIncident> incidents(boolean resolved, UUID reference, int limit) {
        String filter = reference != null ? "?=ANY(request_ids)" : resolved ? "resolved_at IS NOT NULL" : "resolved_at IS NULL";
        Object[] args = reference != null ? new Object[]{reference, limit} : new Object[]{limit};
        return jdbc.query("SELECT * FROM monitoring_incident WHERE " + filter + " ORDER BY last_seen DESC,id LIMIT ?",
                (r, n) -> new MonitoringIncident(r.getObject("id", UUID.class), r.getString("source"), r.getString("severity"),
                        r.getString("title"), r.getString("location"), r.getString("component"), r.getString("error_type"),
                        r.getString("message"), r.getString("stack"), r.getString("version"), r.getLong("occurrences"),
                        instant(r, "first_seen"), instant(r, "last_seen"),
                        List.of((UUID[]) r.getArray("request_ids").getArray()),
                        instant(r, "resolved_at"), r.getString("resolved_by"), r.getInt("reopened")), args);
    }

    boolean resolve(UUID id, String by) {
        return jdbc.update("UPDATE monitoring_incident SET resolved_at=CURRENT_TIMESTAMP,resolved_by=? WHERE id=? AND resolved_at IS NULL",
                by, id) > 0;
    }

    boolean exists(UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM monitoring_incident WHERE id=?)", Boolean.class, id));
    }

    long openCount() {
        return Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) FROM monitoring_incident WHERE resolved_at IS NULL", Long.class));
    }

    /** Dernier incident de chaque composant depuis la date donnée. */
    Map<String, Instant> latestByComponent(Instant since) {
        Map<String, Instant> result = new HashMap<>();
        jdbc.query("SELECT component,max(last_seen) last FROM monitoring_incident WHERE resolved_at IS NULL AND last_seen>=? GROUP BY component",
                (ResultSet r) -> { result.put(r.getString(1), instant(r, "last")); }, ts(since));
        return result;
    }

    Totals totals(Instant since) {
        return jdbc.queryForObject("""
                SELECT coalesce(sum(requests),0),coalesce(sum(server_errors),0),
                  round(sum(duration_ms)::numeric/nullif(sum(requests),0)),max(max_ms) FILTER (WHERE requests>0)
                FROM monitoring_snapshot WHERE taken_at>=?
                """, (r, n) -> new Totals(r.getLong(1), r.getLong(2), number(r, 3), number(r, 4)), ts(since));
    }

    List<Point> points(Instant since, Instant until, int minutes) {
        return jdbc.query("""
                WITH b AS (SELECT generate_series(date_bin(make_interval(mins=>?),?::timestamptz,'2025-01-01Z'),?::timestamptz,make_interval(mins=>?)) at),
                m AS (SELECT date_bin(make_interval(mins=>?),taken_at,'2025-01-01Z') at,sum(requests) requests,sum(server_errors) errors,
                  round(sum(duration_ms)::numeric/nullif(sum(requests),0)) average,
                  max(heap_used_mb*100/nullif(heap_max_mb,0)) memory,max(db_active) db
                  FROM monitoring_snapshot WHERE taken_at>=date_bin(make_interval(mins=>?),?::timestamptz,'2025-01-01Z') GROUP BY 1)
                SELECT b.at,m.requests,m.errors,m.average,m.memory,m.db FROM b LEFT JOIN m USING(at) ORDER BY b.at
                """, (r, n) -> new Point(instant(r, "at"), number(r, 2), number(r, 3), number(r, 4),
                        integer(r, 5), integer(r, 6)),
                minutes, ts(since), ts(until), minutes, minutes, minutes, ts(since));
    }

    List<Interruption> interruptions(Instant since, Instant now) {
        List<Interruption> result = new ArrayList<>();
        // On repart de la dernière mesure avant la période, pour voir un arrêt commencé plus tôt.
        jdbc.query("""
                SELECT previous,taken_at,version,started_at>previous AS restarted FROM (
                  SELECT taken_at,version,started_at,lag(taken_at) OVER (ORDER BY taken_at,id) previous,
                    row_number() OVER (PARTITION BY instance_id ORDER BY taken_at,id) position
                  FROM monitoring_snapshot
                  WHERE taken_at>=coalesce((SELECT max(taken_at) FROM monitoring_snapshot WHERE taken_at<?),?)
                ) s WHERE previous IS NOT NULL AND (taken_at-previous>make_interval(secs=>?) OR (position=1 AND started_at>previous))
                ORDER BY taken_at
                """, (ResultSet r) -> {
            Instant from = instant(r, "previous"), until = instant(r, "taken_at");
            boolean gap = Duration.between(from, until).compareTo(GAP) > 0;
            result.add(new Interruption(gap ? "ARRET" : "REDEMARRAGE", from, until, r.getString("version")));
        }, ts(since), ts(since), GAP.toSeconds());
        // Suites de mesures prises sans accès à la base, jusqu'à la première mesure réussie.
        jdbc.query("""
                SELECT min(taken_at) from_at,max(next_at) until_at FROM (
                  SELECT taken_at,database_ok,coalesce(lead(taken_at) OVER (ORDER BY taken_at,id),taken_at) next_at,row_number() OVER (ORDER BY taken_at,id)-row_number() OVER (PARTITION BY database_ok ORDER BY taken_at,id) run
                  FROM monitoring_snapshot WHERE taken_at>=?) s
                WHERE NOT database_ok GROUP BY run
                """, (ResultSet r) -> {
            result.add(new Interruption("BASE", instant(r, "from_at"), instant(r, "until_at"), null));
        }, ts(since));
        result.sort(Comparator.comparing(Interruption::until).reversed());
        return result.size() > 50 ? result.subList(0, 50) : result;
    }

    record Mail(long waitingTooLong, long lost) {}
    Mail mail() {
        return jdbc.queryForObject("""
                SELECT count(*) FILTER (WHERE state IN ('PENDING','SENDING') AND created_at<CURRENT_TIMESTAMP-INTERVAL '10 minutes'),
                  count(*) FILTER (WHERE state='DEAD' AND finished_at>CURRENT_TIMESTAMP-INTERVAL '24 hours') FROM mail_outbox
                """, (r, n) -> new Mail(r.getLong(1), r.getLong(2)));
    }

    long ping() {
        long start = System.nanoTime();
        jdbc.queryForObject("SELECT 1", Integer.class);
        return (System.nanoTime() - start) / 1_000_000;
    }

    void purge() {
        jdbc.update("DELETE FROM monitoring_snapshot WHERE taken_at<CURRENT_TIMESTAMP-INTERVAL '30 days'");
        jdbc.update("DELETE FROM monitoring_incident WHERE last_seen<CURRENT_TIMESTAMP-INTERVAL '90 days'");
        jdbc.update("DELETE FROM monitoring_incident WHERE source='NAVIGATEUR' AND last_seen<CURRENT_TIMESTAMP-INTERVAL '30 days'");
    }

    private static Timestamp ts(Instant value) { return Timestamp.from(value); }
    private static Instant instant(ResultSet r, String column) throws SQLException {
        Timestamp value = r.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }
    private static Long number(ResultSet r, int column) throws SQLException {
        long value = r.getLong(column);
        return r.wasNull() ? null : value;
    }
    private static Integer integer(ResultSet r, int column) throws SQLException {
        int value = r.getInt(column);
        return r.wasNull() ? null : value;
    }
}
