package com.eyram.dev.church_project_spring.business.service.pastoral;

import static com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.*;
import static com.eyram.dev.church_project_spring.business.service.pastoral.ProgramModels.*;

import com.eyram.dev.church_project_spring.business.service.pastoral.ProgramModels.Year;
import com.eyram.dev.church_project_spring.business.service.HoraireService;
import com.eyram.dev.church_project_spring.business.service.catechism.CatechismCalendar;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Lecture et écriture des programmes, communes à la paroisse et au responsable d'un groupe.
 * Ne vérifie aucun droit : chaque appelant l'a fait, et chaque requête porte la paroisse.
 */
@Component
@RequiredArgsConstructor
class ProgramStore {
    static final ZoneId ZONE = ZoneId.of("Africa/Lome");
    private static final int MAX_LINES = 200;
    private static final List<String> USUAL_PLACES = List.of("Chapelle", "Église", "Salle paroissiale");
    private static final String CHURCH = "eglise";
    private static final Set<String> NOWHERE = Set.of("", "ailleurs", "a preciser", "lieu a preciser", "domicile", "a domicile");

    private final JdbcTemplate jdbc;
    private final HoraireService schedules;
    private final CatechismCalendar catechism;

    record Program0(UUID id, ProgramStatus status, Instant submittedAt, String submittedBy, Instant validatedAt, String validatedBy, int linkNumber) {}

    record Entry(UUID groupId, String groupName, Line line) {}

    record Note(Outcome outcome, LocalDate movedTo, LocalTime movedTime) {}

    record Key(UUID activityId, LocalDate date) {}

    /** Un lieu occupé, un jour donné. */
    record Slot(UUID groupId, String label, LocalDate date, LocalTime start, LocalDateTime end) {}

    static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    private static Instant instant(ResultSet r, String column) throws SQLException {
        var value = r.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    /** Un seul changement à la fois dans l'agenda d'une paroisse : deux groupes ne prennent pas la même salle. */
    void lock(long pid) {
        jdbc.queryForList("SELECT pg_advisory_xact_lock(?)", pid);
    }

    // Années

    List<Year> years(long pid) {
        return jdbc.query("SELECT * FROM pastoral_year WHERE paroisse_id=? ORDER BY starts_on DESC LIMIT 30", (r, n) -> new Year(
                r.getObject("public_id", UUID.class), r.getString("name"), r.getObject("starts_on", LocalDate.class),
                r.getObject("ends_on", LocalDate.class), r.getObject("programs_due_on", LocalDate.class), r.getLong("version")), pid);
    }

    /** Sans choix, la plus récente déjà commencée ou qui commence bientôt : c'est elle que l'on prépare. */
    static Year pick(List<Year> years, UUID wanted) {
        if (wanted != null) return years.stream().filter(y -> y.id().equals(wanted)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Année introuvable."));
        var soon = today().plusDays(120);
        return years.stream().filter(y -> !y.startsOn().isAfter(soon)).findFirst().orElse(years.isEmpty() ? null : years.get(years.size() - 1));
    }

    static Year containing(List<Year> years, LocalDate date) {
        return years.stream().filter(y -> !date.isBefore(y.startsOn()) && !date.isAfter(y.endsOn())).findFirst().orElse(null);
    }

    // Programme

    Program0 program(long pid, UUID yearId, UUID groupId) {
        return jdbc.query("SELECT * FROM pastoral_program WHERE paroisse_id=? AND year_id=? AND structure_id IS NOT DISTINCT FROM ?::uuid", (r, n) -> new Program0(
                        r.getObject("public_id", UUID.class), ProgramStatus.valueOf(r.getString("status")), instant(r, "submitted_at"), r.getString("submitted_by"),
                        instant(r, "validated_at"), r.getString("validated_by"), r.getInt("link_number")), pid, yearId, groupId).stream().findFirst()
                .orElse(new Program0(null, ProgramStatus.OPEN, null, null, null, null, 0));
    }

    UUID ensureProgram(long pid, UUID yearId, UUID groupId) {
        var known = program(pid, yearId, groupId).id();
        if (known != null) return known;
        var id = UUID.randomUUID();
        jdbc.update("INSERT INTO pastoral_program(public_id,paroisse_id,year_id,structure_id) VALUES (?,?,?,?)", id, pid, yearId, groupId);
        return id;
    }

    void submit(long pid, UUID yearId, UUID groupId, String by) {
        if (lines(pid, yearId, groupId).isEmpty()) throw new BusinessRuleException("Ajoutez au moins une activité avant de remettre le programme.");
        var id = ensureProgram(pid, yearId, groupId);
        jdbc.update("UPDATE pastoral_program SET status='SUBMITTED',submitted_at=now(),submitted_by=?,version=version+1 WHERE public_id=? AND paroisse_id=? AND status<>'SUBMITTED'", by, id, pid);
    }

    /** Un ajout à un programme déjà remis ou validé revient au curé, sans nouvelle remise. */
    void reopen(long pid, UUID yearId, UUID groupId, String by) {
        jdbc.update("UPDATE pastoral_program SET status='SUBMITTED',submitted_at=now(),submitted_by=?,version=version+1 WHERE paroisse_id=? AND year_id=? AND structure_id IS NOT DISTINCT FROM ?::uuid AND status='VALIDATED'", by, pid, yearId, groupId);
    }

    void settle(long pid, UUID yearId, UUID groupId, String by) {
        var id = ensureProgram(pid, yearId, groupId);
        var lines = lines(pid, yearId, groupId);
        boolean done = lines.stream().noneMatch(l -> l.state() == State.DRAFT && l.startsOn() != null) && lines.stream().anyMatch(l -> l.state() == State.CONFIRMED);
        if (done) jdbc.update("UPDATE pastoral_program SET status='VALIDATED',validated_at=now(),validated_by=?,version=version+1 WHERE public_id=? AND paroisse_id=?", by, id, pid);
        else jdbc.update("UPDATE pastoral_program SET status='SUBMITTED',submitted_at=coalesce(submitted_at,now()),submitted_by=coalesce(submitted_by,?),version=version+1 WHERE public_id=? AND paroisse_id=?", by, id, pid);
    }

    // Activités

    private static Line line(ResultSet r) throws SQLException {
        return new Line(r.getObject("public_id", UUID.class), r.getLong("version"), r.getString("title"), Frequency.valueOf(r.getString("frequency")),
                r.getObject("starts_on", LocalDate.class), r.getObject("ends_on", LocalDate.class),
                r.getString("weekday") == null ? null : DayOfWeek.valueOf(r.getString("weekday")), r.getObject("at_time", LocalTime.class),
                r.getInt("duration_minutes"), r.getString("place"), State.valueOf(r.getString("status")), r.getString("review_note"), null);
    }

    static Line with(Line l, Conflict conflict) {
        return new Line(l.id(), l.version(), l.title(), l.frequency(), l.startsOn(), l.endsOn(), l.weekday(), l.time(), l.durationMinutes(), l.place(), l.state(), l.note(), conflict);
    }

    List<Line> lines(long pid, UUID yearId, UUID groupId) {
        return jdbc.query("SELECT * FROM pastoral_activity WHERE paroisse_id=? AND year_id=? AND structure_id IS NOT DISTINCT FROM ?::uuid AND status<>'CANCELLED' ORDER BY frequency='ONCE',starts_on NULLS LAST,at_time NULLS LAST,title LIMIT " + (MAX_LINES + 1),
                (r, n) -> line(r), pid, yearId, groupId);
    }

    /** Toutes les activités de la paroisse sur une période, avec le nom du groupe. */
    List<Entry> entries(long pid, LocalDate from, LocalDate to, boolean confirmedOnly) {
        var rows = jdbc.query("SELECT a.*,coalesce(c.nom,s.name) group_name FROM pastoral_activity a LEFT JOIN pastoral_structure s ON s.public_id=a.structure_id AND s.paroisse_id=a.paroisse_id LEFT JOIN chorale c ON c.id=s.choir_id"
                        + " WHERE a.paroisse_id=? AND a.status" + (confirmedOnly ? "='CONFIRMED'" : "<>'CANCELLED'") + " AND (a.starts_on IS NULL OR (a.starts_on<=? AND coalesce(a.ends_on,a.starts_on)>=?)"
                        + " OR EXISTS(SELECT 1 FROM pastoral_occurrence_note n WHERE n.activity_id=a.public_id AND n.moved_to BETWEEN ? AND ?)) ORDER BY a.at_time NULLS LAST,a.title LIMIT 5001",
                (r, n) -> new Entry(r.getObject("structure_id", UUID.class), r.getString("group_name"), line(r)), pid, to, from, from, to);
        if (rows.size() > 5000) throw new BusinessRuleException("Cette période contient trop d’activités : choisissez-en une plus courte.");
        return rows;
    }

    UUID add(long pid, Year year, UUID groupId, LineInput input) {
        if (jdbc.queryForObject("SELECT count(*) FROM pastoral_activity WHERE paroisse_id=? AND year_id=? AND structure_id IS NOT DISTINCT FROM ?::uuid AND status<>'CANCELLED'", Long.class, pid, year.id(), groupId) >= MAX_LINES) {
            throw new BusinessRuleException("Un programme contient au plus " + MAX_LINES + " activités.");
        }
        var v = normalize(input, year);
        var id = UUID.randomUUID();
        jdbc.update("INSERT INTO pastoral_activity(public_id,paroisse_id,year_id,structure_id,title,starts_on,ends_on,at_time,duration_minutes,frequency,weekday,place,status) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,'DRAFT')",
                id, pid, year.id(), groupId, v.title(), v.startsOn(), v.endsOn(), v.time(), v.durationMinutes(), v.frequency().name(), v.weekday() == null ? null : v.weekday().name(), v.place());
        return id;
    }

    /** Une activité corrigée redevient à valider. */
    void update(long pid, Year year, UUID groupId, UUID id, LineInput input) {
        var current = find(pid, year.id(), groupId, id);
        if (current.version() != input.version()) throw changed();
        var v = normalize(input, year);
        if (jdbc.update("UPDATE pastoral_activity SET title=?,starts_on=?,ends_on=?,at_time=?,duration_minutes=?,frequency=?,weekday=?,place=?,status='DRAFT',review_note=NULL,version=version+1 WHERE public_id=? AND paroisse_id=? AND version=?",
                v.title(), v.startsOn(), v.endsOn(), v.time(), v.durationMinutes(), v.frequency().name(), v.weekday() == null ? null : v.weekday().name(), v.place(), id, pid, input.version()) != 1) throw changed();
        // Les notes d'une date qui n'existe plus n'ont plus de sens ; celles du passé restent.
        jdbc.update("DELETE FROM pastoral_occurrence_note WHERE activity_id=? AND paroisse_id=? AND on_date>?", id, pid, today());
    }

    Line find(long pid, UUID yearId, UUID groupId, UUID id) {
        return jdbc.query("SELECT * FROM pastoral_activity WHERE public_id=? AND paroisse_id=? AND year_id=? AND structure_id IS NOT DISTINCT FROM ?::uuid AND status<>'CANCELLED'", (r, n) -> line(r), id, pid, yearId, groupId)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Cette activité n’est plus dans le programme."));
    }

    void delete(long pid, UUID id) {
        jdbc.update("DELETE FROM pastoral_activity WHERE public_id=? AND paroisse_id=? AND status='DRAFT'", id, pid);
    }

    void state(long pid, UUID id, State state, String note) {
        jdbc.update("UPDATE pastoral_activity SET status=?,review_note=?,version=version+1 WHERE public_id=? AND paroisse_id=?", state.name(), note, id, pid);
    }

    static BusinessRuleException changed() {
        return new BusinessRuleException("Cette activité vient d’être modifiée. Rechargez la page.");
    }

    /** Complète ce qui va de soi : une rencontre habituelle court sur toute l'année, et une activité dure une heure. */
    static LineInput normalize(LineInput v, Year year) {
        var title = v.title().strip().replaceAll("\\s+", " ");
        var place = v.place().strip().replaceAll("\\s+", " ");
        int duration = v.durationMinutes() == null ? 60 : v.durationMinutes();
        LocalDate start = v.startsOn(), end = v.endsOn();
        if (v.frequency() == Frequency.ONCE) {
            if (start == null) return new LineInput(title, Frequency.ONCE, null, null, null, null, duration, place, v.version());
            if (end != null && end.equals(start)) end = null;
        } else {
            if (v.frequency() == Frequency.MONTHLY_DATE && start == null) throw new BusinessRuleException("Choisissez la première date.");
            if (start == null) start = year.startsOn();
            if (end == null) end = year.endsOn();
        }
        var weekday = v.frequency() == Frequency.ONCE || v.frequency() == Frequency.MONTHLY_DATE ? null : v.weekday();
        if (weekday == null && v.frequency() != Frequency.ONCE && v.frequency() != Frequency.MONTHLY_DATE) throw new BusinessRuleException("Choisissez le jour de la semaine.");
        if (end != null && end.isBefore(start)) throw new BusinessRuleException("La fin doit venir après le début.");
        if (start.isBefore(year.startsOn()) || (end == null ? start : end).isAfter(year.endsOn())) throw new BusinessRuleException("La date doit être dans l’année « " + year.name() + " ».");
        return new LineInput(title, v.frequency(), start, end, weekday, v.time(), duration, place, v.version());
    }

    // Dates réelles

    /** Jours où l'activité a lieu ; une activité de plusieurs jours les donne tous. */
    static List<LocalDate> days(Line l, LocalDate from, LocalDate to) {
        if (l.startsOn() == null || to.isBefore(from)) return List.of();
        if (l.frequency() == Frequency.ONCE) {
            var end = l.endsOn() == null ? l.startsOn() : l.endsOn();
            var first = l.startsOn().isBefore(from) ? from : l.startsOn();
            var last = end.isAfter(to) ? to : end;
            return first.isAfter(last) ? List.of() : first.datesUntil(last.plusDays(1)).toList();
        }
        var activity = new Activity(l.title(), l.id(), null, l.startsOn(), l.endsOn(), null, 1, l.frequency(), l.weekday(), null, l.place(), State.DRAFT);
        var result = new ArrayList<LocalDate>();
        for (var start = from; !start.isAfter(to); start = start.plusDays(371)) {
            var end = start.plusDays(370);
            result.addAll(PastoralCalendar.dates(activity, start, end.isAfter(to) ? to : end));
        }
        return result;
    }

    Map<Key, Note> notes(long pid, LocalDate from, LocalDate to) {
        var result = new HashMap<Key, Note>();
        jdbc.query("SELECT * FROM pastoral_occurrence_note WHERE paroisse_id=? AND (on_date BETWEEN ? AND ? OR moved_to BETWEEN ? AND ?)", r -> {
            result.put(new Key(r.getObject("activity_id", UUID.class), r.getObject("on_date", LocalDate.class)),
                    new Note(Outcome.valueOf(r.getString("outcome")), r.getObject("moved_to", LocalDate.class), r.getObject("moved_time", LocalTime.class)));
        }, pid, from, to, from, to);
        return result;
    }

    /** Une activité unique se note en entier, à son premier jour ; une rencontre habituelle, date par date. */
    static Key key(Line l, LocalDate day) {
        return new Key(l.id(), l.frequency() == Frequency.ONCE ? l.startsOn() : day);
    }

    static LocalDate movedDay(Line l, LocalDate day, Note note) {
        return note.movedTo() == null ? null : note.movedTo().plusDays(java.time.temporal.ChronoUnit.DAYS.between(key(l, day).date(), day));
    }

    // Lieux et conflits

    static String placeKey(String place) {
        var key = java.text.Normalizer.normalize(place == null ? "" : place, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", " ").strip().replaceFirst("^(la|le|l|les|a la|a l) ", "");
        return key.startsWith(CHURCH) ? CHURCH : key;
    }

    /** Les lieux proposés : ceux de toute paroisse, puis ceux que celle-ci utilise le plus. */
    List<String> places(long pid) {
        var result = new LinkedHashMap<String, String>();
        USUAL_PLACES.forEach(place -> result.put(placeKey(place), place));
        for (var place : jdbc.queryForList("SELECT place FROM pastoral_activity WHERE paroisse_id=? AND status<>'CANCELLED' GROUP BY place ORDER BY count(*) DESC,place LIMIT 30", String.class, pid)) {
            if (result.size() < 6 && !NOWHERE.contains(placeKey(place))) result.putIfAbsent(placeKey(place), place);
        }
        return List.copyOf(result.values());
    }

    private static List<Slot> slots(Entry entry, Collection<LocalDate> days, Map<Key, Note> notes) {
        var l = entry.line();
        if (l.time() == null) return List.of();
        var label = entry.groupName() == null ? l.title() : entry.groupName();
        var result = new ArrayList<Slot>();
        for (var day : days) {
            var note = notes.get(key(l, day));
            if (note != null && note.outcome() == Outcome.CANCELLED) continue;
            var date = note != null && note.outcome() == Outcome.MOVED ? movedDay(l, day, note) : day;
            if (date == null) continue;
            var start = note != null && note.movedTime() != null ? note.movedTime() : l.time();
            result.add(new Slot(entry.groupId(), label, date, start, date.atTime(start).plusMinutes(l.durationMinutes())));
        }
        return result;
    }

    /** Occupation des lieux de la paroisse pendant une année ; les messes occupent l'église. */
    final class Occupation {
        private final Map<String, Map<LocalDate, List<Slot>>> taken = new HashMap<>();
        private final UUID parishId;
        private final Year year;
        private boolean massesLoaded;

        private Occupation(long pid, UUID parishId, Year year) {
            this.parishId = parishId;
            this.year = year;
            var notes = notes(pid, year.startsOn(), year.endsOn());
            for (var entry : entries(pid, year.startsOn(), year.endsOn(), true)) {
                slots(entry, days(entry.line(), year.startsOn(), year.endsOn()), notes).forEach(slot -> put(placeKey(entry.line().place()), slot));
            }
            for (var s : catechism.sessions(pid, year.startsOn(), year.endsOn())) {
                put(placeKey(s.place()), new Slot(null, "la catéchèse", s.date(), s.time(), s.date().atTime(s.time()).plusMinutes(s.durationMinutes())));
            }
        }

        private void put(String place, Slot slot) {
            if (!NOWHERE.contains(place)) taken.computeIfAbsent(place, k -> new HashMap<>()).computeIfAbsent(slot.date(), k -> new ArrayList<>()).add(slot);
        }

        private void loadMasses() {
            if (massesLoaded) return;
            massesLoaded = true;
            for (var start = year.startsOn(); !start.isAfter(year.endsOn()); start = start.plusDays(63)) {
                var end = start.plusDays(62);
                for (var day : schedules.getProgramme(parishId, start, end.isAfter(year.endsOn()) ? year.endsOn() : end)) {
                    for (var mass : day.creneaux()) put(CHURCH, new Slot(null, "la messe", day.date(), mass.heureCelebration(), day.date().atTime(mass.heureCelebration()).plusHours(1)));
                }
            }
        }

        private List<Slot> clashes(UUID groupId, String place, List<Slot> wanted) {
            if (NOWHERE.contains(place)) return List.of();
            if (place.equals(CHURCH)) loadMasses();
            var days = taken.getOrDefault(place, Map.of());
            var result = new ArrayList<Slot>();
            for (var slot : wanted) {
                days.getOrDefault(slot.date(), List.of()).stream()
                        // Un groupe s'arrange lui-même entre ses propres activités ; la messe, elle, n'a pas de groupe.
                        .filter(other -> other.groupId() == null || !other.groupId().equals(groupId))
                        .filter(other -> slot.date().atTime(slot.start()).isBefore(other.end()) && other.date().atTime(other.start()).isBefore(slot.end()))
                        .findFirst().ifPresent(result::add);
            }
            return result;
        }

        Conflict conflict(UUID groupId, Line line, List<String> places) {
            if (line.startsOn() == null || line.time() == null) return null;
            var wanted = slots(new Entry(groupId, null, line), days(line, year.startsOn(), year.endsOn()), Map.of());
            var clashes = clashes(groupId, placeKey(line.place()), wanted);
            if (clashes.isEmpty()) return null;
            var first = clashes.get(0);
            var free = places.stream().filter(place -> !placeKey(place).equals(placeKey(line.place())) && placeKey(place).matches("(eglise|chapelle|salle|grotte|cour|foyer|centre|presbytere).*"))
                    .filter(place -> clashes(groupId, placeKey(place), wanted).isEmpty()).findFirst().orElse(null);
            return new Conflict(first.label(), first.date(), first.start(), clashes.size() - 1, free);
        }
    }

    Occupation occupation(long pid, UUID parishId, Year year) {
        return new Occupation(pid, parishId, year);
    }

    /** Lignes du programme ; seules celles qui attendent une décision portent un conflit. */
    List<Line> checked(long pid, UUID parishId, Year year, UUID groupId, List<String> places) {
        var lines = lines(pid, year.id(), groupId);
        if (lines.stream().noneMatch(ProgramStore::waits)) return lines;
        var occupation = occupation(pid, parishId, year);
        return lines.stream().map(l -> waits(l) ? with(l, occupation.conflict(groupId, l, places)) : l).collect(Collectors.toList());
    }

    /** Datée, pas encore validée, et pas renvoyée au groupe. */
    static boolean waits(Line l) {
        return l.state() == State.DRAFT && l.startsOn() != null && l.note() == null;
    }
}
