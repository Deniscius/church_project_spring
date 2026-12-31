package com.eyram.dev.church_project_spring.business.service.pastoral;

import static com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.*;
import static com.eyram.dev.church_project_spring.business.service.pastoral.ProgramModels.*;
import static com.eyram.dev.church_project_spring.business.service.pastoral.ProgramStore.*;

import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.service.HoraireService;
import com.eyram.dev.church_project_spring.business.service.catechism.CatechismCalendar;
import com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyProgrammeSync;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Tout ce qui se passe à la paroisse, au même endroit : les messes et les activités validées des groupes. */
@Service
@RequiredArgsConstructor
@Transactional
public class AgendaService {
    private static final int MAX_DAYS = 62;

    private final JdbcTemplate jdbc;
    private final ParoisseRepository parishes;
    private final TenantAccessService access;
    private final ProgramStore store;
    private final LiturgyProgrammeSync programme;
    private final HoraireService schedules;
    private final CatechismCalendar catechism;

    private Paroisse parish(UUID id) {
        var parish = parishes.findByPublicIdAndStatusDelFalse(id).orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        access.checkParoisseAccess(parish);
        if (!parish.isParishLife()) throw new ResourceNotFoundException(ProgramService.CLOSED);
        return parish;
    }

    private static LocalDate startOf(Line l) {
        return l.frequency() == Frequency.ONCE ? l.startsOn() : null;
    }

    @PreAuthorize("hasAuthority('agenda:read')")
    public Agenda agenda(UUID parishId, LocalDate from, LocalDate to) {
        if (to.isBefore(from) || to.isAfter(from.plusDays(MAX_DAYS))) throw new BusinessRuleException("Choisissez une période de deux mois au plus.");
        var parish = parish(parishId);
        long pid = parish.getId();
        var items = new ArrayList<AgendaItem>(masses(parish, from, to));
        if (parish.isCatechism()) {
            for (var s : catechism.sessions(pid, from, to)) {
                items.add(new AgendaItem(Source.CATECHISM, s.groupId(), s.date(), s.time(), s.time().plusMinutes(s.durationMinutes()), s.name(), "Catéchèse", null, s.place(), 1, 1, true, null, null, null, null));
            }
        }
        var notes = store.notes(pid, from, to);
        for (var entry : store.entries(pid, from, to, true)) {
            var l = entry.line();
            for (var day : days(l, from, to)) {
                var note = notes.get(key(l, day));
                items.add(item(entry, day, day, l.time(), note, null));
            }
            notes.forEach((key, note) -> {
                if (!key.activityId().equals(l.id()) || note.outcome() != Outcome.MOVED || note.movedTo() == null) return;
                int length = l.frequency() == Frequency.ONCE && l.endsOn() != null ? (int) (l.endsOn().toEpochDay() - l.startsOn().toEpochDay()) : 0;
                for (int i = 0; i <= length; i++) {
                    var day = note.movedTo().plusDays(i);
                    if (day.isBefore(from) || day.isAfter(to)) continue;
                    items.add(item(entry, day, key.date().plusDays(i), note.movedTime() == null ? l.time() : note.movedTime(), null, key.date()));
                }
            });
        }
        items.sort(Comparator.comparing(AgendaItem::date).thenComparing(AgendaItem::time, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(AgendaItem::title));
        var groups = jdbc.query("SELECT s.public_id,coalesce(c.nom,s.name) FROM pastoral_structure s LEFT JOIN chorale c ON c.id=s.choir_id WHERE s.paroisse_id=? AND s.active AND NOT coalesce(c.status_del,false) ORDER BY 2 LIMIT 2000",
                (r, n) -> new AgendaGroup(r.getObject(1, UUID.class), r.getString(2)), pid);
        return new Agenda(items, groups);
    }

    /** planned : jour prévu au départ, dont dépend le rang dans une activité de plusieurs jours. */
    private static AgendaItem item(Entry entry, LocalDate shown, LocalDate planned, LocalTime time, Note note, LocalDate movedFrom) {
        var l = entry.line();
        int day = startOf(l) == null ? 1 : (int) (planned.toEpochDay() - l.startsOn().toEpochDay()) + 1;
        int days = startOf(l) == null || l.endsOn() == null ? 1 : (int) (l.endsOn().toEpochDay() - l.startsOn().toEpochDay()) + 1;
        return new AgendaItem(Source.ACTIVITY, l.id(), shown, time, time == null || days > 1 ? null : time.plusMinutes(l.durationMinutes()), l.title(), entry.groupName(), entry.groupId(), l.place(), day, days,
                l.frequency() != Frequency.ONCE, note == null ? null : note.outcome(), note == null ? null : note.movedTo(), note == null ? null : note.movedTime(), movedFrom);
    }

    /** Les messes et offices, avec la chorale quand l'équipe est validée ; les messes passées viennent des horaires si besoin. */
    private List<AgendaItem> masses(Paroisse parish, LocalDate from, LocalDate to) {
        long pid = parish.getId();
        programme.ensureRange(pid, parish.getPublicId(), parish.getNom().substring(0, Math.min(150, parish.getNom().length())), from, to);
        var result = new ArrayList<AgendaItem>();
        var known = new HashSet<LocalDateTime>();
        jdbc.query("""
                SELECT e.public_id,e.title,e.starts_at,e.ends_at,e.place,
                  CASE WHEN e.status='PUBLISHED' THEN (SELECT string_agg(coalesce(c.nom,p.name),', ' ORDER BY coalesce(c.nom,p.name)) FROM liturgy_assignment a JOIN liturgy_participant p ON p.public_id=a.participant_id
                    LEFT JOIN chorale c ON c.id=p.choir_id WHERE a.event_id=e.public_id AND a.role_code='CHOIR' AND a.answer<>'UNAVAILABLE') END choir
                FROM liturgy_event e WHERE e.paroisse_id=? AND e.starts_at>=? AND e.starts_at<? AND e.status<>'CANCELLED' AND e.source_state<>'REMOVED' ORDER BY e.starts_at LIMIT 1001""", r -> {
            var start = r.getTimestamp("starts_at").toLocalDateTime();
            known.add(start);
            result.add(mass(r.getObject("public_id", UUID.class), start, r.getTimestamp("ends_at").toLocalDateTime().toLocalTime(), r.getString("title"), r.getString("choir"),
                    parish.getNom().equals(r.getString("place")) ? "Église" : r.getString("place")));
        }, pid, from.atStartOfDay(), to.plusDays(1).atStartOfDay());
        var yesterday = today().minusDays(1);
        if (!from.isAfter(yesterday)) {
            for (var day : schedules.getProgramme(parish.getPublicId(), from, to.isAfter(yesterday) ? yesterday : to)) {
                for (var slot : day.creneaux()) {
                    var start = day.date().atTime(slot.heureCelebration());
                    if (known.add(start)) result.add(mass(null, start, slot.heureCelebration().plusHours(1), LiturgyProgrammeSync.title(slot), null, "Église"));
                }
            }
        }
        return result;
    }

    private static AgendaItem mass(UUID id, LocalDateTime start, LocalTime end, String title, String choir, String place) {
        return new AgendaItem(Source.MASS, id, start.toLocalDate(), start.toLocalTime(), end, title, choir, null, place, 1, 1, false, null, null, null, null);
    }

    /** Une seule date reportée, annulée ou confirmée ; le programme du groupe ne change pas. */
    @PreAuthorize("hasAuthority('pastoral:manage')")
    public void note(UUID parishId, UUID activityId, LocalDate date, OutcomeInput input) {
        long pid = parish(parishId).getId();
        store.lock(pid);
        var line = store.entries(pid, date, date, true).stream().map(Entry::line).filter(l -> l.id().equals(activityId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Cette activité n’est pas prévue ce jour-là."));
        if (!days(line, date, date).contains(date)) throw new ResourceNotFoundException("Cette activité n’est pas prévue ce jour-là.");
        var day = key(line, date).date();
        if (input.outcome() == null) {
            jdbc.update("DELETE FROM pastoral_occurrence_note WHERE activity_id=? AND on_date=? AND paroisse_id=?", activityId, day, pid);
            return;
        }
        if (input.outcome() == Outcome.HELD && day.isAfter(today())) throw new BusinessRuleException("Cette date n’est pas encore passée.");
        if (input.outcome() == Outcome.MOVED && day.equals(input.movedTo()) && (input.movedTime() == null || input.movedTime().equals(line.time()))) throw new BusinessRuleException("Choisissez une autre date ou une autre heure.");
        boolean moved = input.outcome() == Outcome.MOVED;
        jdbc.update("INSERT INTO pastoral_occurrence_note(public_id,paroisse_id,activity_id,on_date,outcome,moved_to,moved_time,noted_by) VALUES (?,?,?,?,?,?,?,?)"
                        + " ON CONFLICT(activity_id,on_date) DO UPDATE SET outcome=excluded.outcome,moved_to=excluded.moved_to,moved_time=excluded.moved_time,noted_by=excluded.noted_by,noted_at=now()",
                UUID.randomUUID(), pid, activityId, day, input.outcome().name(), moved ? input.movedTo() : null, moved && input.movedTo() != null ? input.movedTime() : null, ProgramService.actor());
    }

    /** Ce qui était prévu et ce qui a eu lieu, groupe par groupe. Aujourd'hui n'est pas encore compté. */
    @PreAuthorize("hasAuthority('pastoral:read')")
    @Transactional(readOnly = true)
    public Report report(UUID parishId, LocalDate from, LocalDate to) {
        if (to.isBefore(from) || to.isAfter(from.plusDays(370))) throw new BusinessRuleException("Choisissez une période d’un an au plus.");
        long pid = parish(parishId).getId();
        var yesterday = today().minusDays(1);
        var last = to.isAfter(yesterday) ? yesterday : to;
        // Ordre des compteurs : prévues, tenues, reportées, annulées, à confirmer.
        var counts = new HashMap<UUID, int[]>();
        var pending = new ArrayList<ToConfirm>();
        var notes = store.notes(pid, from, to);
        for (var entry : last.isBefore(from) ? List.<Entry>of() : store.entries(pid, from, last, true)) {
            var l = entry.line();
            boolean once = l.frequency() == Frequency.ONCE;
            var dates = once ? (l.startsOn().isBefore(from) || (l.endsOn() == null ? l.startsOn() : l.endsOn()).isAfter(last) ? List.<LocalDate>of() : List.of(l.startsOn())) : days(l, from, last);
            var count = counts.computeIfAbsent(entry.groupId(), k -> new int[5]);
            for (var day : dates) {
                count[0]++;
                var note = notes.get(key(l, day));
                if (note != null) count[note.outcome().ordinal() + 1]++;
                else if (once) {
                    count[4]++;
                    pending.add(new ToConfirm(l.id(), day, l.title(), entry.groupName()));
                } else count[1]++;
            }
        }
        var groups = new ArrayList<GroupReport>();
        if (counts.containsKey(null)) groups.add(report(null, "Toute la paroisse", null, counts.get(null)));
        jdbc.query("SELECT s.public_id,coalesce(c.nom,s.name) name,s.kind,(s.active AND NOT coalesce(c.status_del,false)) in_use FROM pastoral_structure s LEFT JOIN chorale c ON c.id=s.choir_id WHERE s.paroisse_id=? ORDER BY 2", r -> {
            var id = r.getObject("public_id", UUID.class);
            var count = counts.get(id);
            if (count != null || r.getBoolean("in_use")) groups.add(report(id, r.getString("name"), StructureKind.valueOf(r.getString("kind")), count == null ? new int[5] : count));
        }, pid);
        pending.sort(Comparator.comparing(ToConfirm::date).reversed());
        return new Report(from, to, groups, pending);
    }

    private static GroupReport report(UUID id, String name, StructureKind kind, int[] c) {
        return new GroupReport(id, name, kind, c[0], c[1], c[2], c[3], c[4]);
    }
}
