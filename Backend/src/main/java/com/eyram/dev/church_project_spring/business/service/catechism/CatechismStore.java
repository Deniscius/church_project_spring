package com.eyram.dev.church_project_spring.business.service.catechism;

import static com.eyram.dev.church_project_spring.business.service.catechism.CatechismModels.*;

import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.text.Normalizer;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Lectures communes aux services de la catéchèse. Chaque appelant a déjà vérifié le droit et la paroisse. */
@Component
@RequiredArgsConstructor
class CatechismStore {
    private static final ZoneId ZONE = ZoneId.of("Africa/Lome");
    static final int WORRYING = 3;

    private final JdbcTemplate jdbc;
    private final ParoisseRepository parishes;
    private final TenantAccessService access;

    static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    /** Une année commence en septembre. */
    static int currentYear() {
        var today = today();
        return today.getMonthValue() >= 9 ? today.getYear() : today.getYear() - 1;
    }

    static String yearName(int year) {
        return year + "-" + (year + 1);
    }

    Paroisse parish(UUID id, boolean write) {
        var parish = parishes.findByPublicIdAndStatusDelFalse(id).orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        // Les fiches sont celles d'enfants : la plateforme ouvre la rubrique, mais ne la lit pas.
        if (access.isGlobalUser()) throw new org.springframework.security.access.AccessDeniedException("La catéchèse reste dans la paroisse.");
        if (write) access.checkCatalogWriteAccess(parish);
        else access.checkParoisseAccess(parish);
        if (!parish.isCatechism()) throw new ResourceNotFoundException("La catéchèse n’est pas encore ouverte pour votre paroisse.");
        if (write) jdbc.queryForList("SELECT pg_advisory_xact_lock(?)", parish.getId());
        return parish;
    }

    Settings settings(long pid) {
        return jdbc.query("SELECT * FROM catechism_setting WHERE paroisse_id=?", (r, n) -> new Settings(r.getInt("communion_years"), r.getInt("confirmation_years"), r.getInt("adult_years")), pid)
                .stream().findFirst().orElse(new Settings(3, 1, 1));
    }

    record YearDates(LocalDate startsOn, LocalDate endsOn) {}

    /** Sans autre choix de la paroisse, d'octobre à juin. */
    YearDates dates(long pid, int year) {
        return jdbc.query("SELECT starts_on,ends_on FROM catechism_year WHERE paroisse_id=? AND school_year=?", (r, n) -> new YearDates(r.getObject(1, LocalDate.class), r.getObject(2, LocalDate.class)), pid, year)
                .stream().findFirst().orElse(new YearDates(LocalDate.of(year, 10, 1), LocalDate.of(year + 1, 6, 30)));
    }

    void ensureYear(long pid, int year) {
        var dates = dates(pid, year);
        jdbc.update("INSERT INTO catechism_year(paroisse_id,school_year,starts_on,ends_on) VALUES (?,?,?,?) ON CONFLICT DO NOTHING", pid, year, dates.startsOn(), dates.endsOn());
    }

    /** teacher : ne garder que les groupes de ce compte. */
    List<Group> groups(long pid, Integer year, UUID groupId, UUID teacher) {
        var teachers = new HashMap<UUID, List<TeacherName>>();
        jdbc.query("SELECT gt.group_id,t.public_id,t.name FROM catechism_group_teacher gt JOIN catechism_teacher t ON t.public_id=gt.teacher_id WHERE gt.paroisse_id=? ORDER BY t.name",
                r -> { teachers.computeIfAbsent(r.getObject(1, UUID.class), k -> new ArrayList<>()).add(new TeacherName(r.getObject(2, UUID.class), r.getString(3))); }, pid);
        return jdbc.query("""
                SELECT g.*,(SELECT count(*) FROM catechism_enrolment e JOIN catechism_person p ON p.public_id=e.person_id WHERE e.group_id=g.public_id AND p.left_on IS NULL) people,
                  (SELECT max(s.held_on) FROM catechism_session s WHERE s.group_id=g.public_id) last_roll_call
                FROM catechism_group g WHERE g.paroisse_id=? AND (?::int IS NULL OR g.school_year=?) AND (?::uuid IS NULL OR g.public_id=?)
                  AND (?::uuid IS NULL OR EXISTS(SELECT 1 FROM catechism_group_teacher gt JOIN catechism_teacher t ON t.public_id=gt.teacher_id AND t.active WHERE gt.group_id=g.public_id AND t.user_public_id=?))
                ORDER BY CASE g.path WHEN 'COMMUNION' THEN 1 WHEN 'CONFIRMATION' THEN 2 ELSE 3 END,g.step,g.name LIMIT 500""",
                (r, n) -> new Group(r.getObject("public_id", UUID.class), Path.valueOf(r.getString("path")), r.getInt("step"), r.getString("name"),
                        r.getString("weekday") == null ? null : DayOfWeek.valueOf(r.getString("weekday")), r.getObject("at_time", LocalTime.class), r.getInt("duration_minutes"), r.getString("place"),
                        teachers.getOrDefault(r.getObject("public_id", UUID.class), List.of()), r.getInt("people"), r.getObject("last_roll_call", LocalDate.class), r.getLong("version")),
                pid, year, year, groupId, groupId, teacher, teacher);
    }

    Group group(long pid, UUID id) {
        return groups(pid, null, id, null).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Groupe introuvable."));
    }

    int yearOf(long pid, UUID groupId) {
        return jdbc.queryForList("SELECT school_year FROM catechism_group WHERE paroisse_id=? AND public_id=?", Integer.class, pid, groupId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Groupe introuvable."));
    }

    record Attendance(int sessions, int absences, int inRow) {
        static final Attendance NONE = new Attendance(0, 0, 0);
    }

    /** Présences de l'année, tous groupes confondus : un changement de groupe n'efface rien. */
    Map<UUID, Attendance> attendance(long pid, int year) {
        var result = new HashMap<UUID, Attendance>();
        var running = new HashSet<UUID>();
        jdbc.query("SELECT a.person_id,a.present FROM catechism_attendance a JOIN catechism_session s ON s.public_id=a.session_id JOIN catechism_group g ON g.public_id=s.group_id WHERE a.paroisse_id=? AND g.school_year=? ORDER BY s.held_on DESC", r -> {
            var id = r.getObject(1, UUID.class);
            boolean absent = !r.getBoolean(2);
            var known = result.getOrDefault(id, Attendance.NONE);
            if (known == Attendance.NONE) running.add(id);
            if (!absent) running.remove(id);
            result.put(id, new Attendance(known.sessions() + 1, known.absences() + (absent ? 1 : 0), known.inRow() + (absent && running.contains(id) ? 1 : 0)));
        }, pid, year);
        return result;
    }

    /** Les inscrits d'une année qui n'ont pas quitté la paroisse. */
    List<PersonLine> people(long pid, int year, UUID groupId) {
        var attendance = attendance(pid, year);
        return jdbc.query("SELECT p.*,e.group_id,g.name group_name,g.path FROM catechism_enrolment e JOIN catechism_person p ON p.public_id=e.person_id JOIN catechism_group g ON g.public_id=e.group_id"
                        + " WHERE e.paroisse_id=? AND e.school_year=? AND p.left_on IS NULL AND (?::uuid IS NULL OR e.group_id=?) ORDER BY lower(p.last_name),lower(p.first_names) LIMIT 10000",
                (r, n) -> {
                    var id = r.getObject("public_id", UUID.class);
                    var a = attendance.getOrDefault(id, Attendance.NONE);
                    return new PersonLine(id, r.getString("last_name"), r.getString("first_names"), r.getObject("group_id", UUID.class), r.getString("group_name"), a.sessions(), a.absences(), a.inRow(),
                            !missing(Path.valueOf(r.getString("path")), r.getObject("birth_date", LocalDate.class), Baptism.valueOf(r.getString("baptism")), r.getString("guardian_phone"), r.getBoolean("guardian_consent")).isEmpty());
                }, pid, year, groupId, groupId);
    }

    /** Ce qui manque à une fiche avant un sacrement. Un adulte décide pour lui-même. */
    static List<String> missing(Path path, LocalDate birth, Baptism baptism, String guardianPhone, boolean consent) {
        var result = new ArrayList<String>();
        if (baptism == Baptism.UNKNOWN) result.add("Baptême à vérifier");
        boolean adult = path == Path.ADULT || birth != null && !birth.isAfter(today().minusYears(18));
        if (!adult && guardianPhone == null) result.add("Téléphone du parent à noter");
        if (!adult && !consent) result.add("Accord du parent à demander");
        return result;
    }

    /** « Afi Ékoué Lawson » et « LAWSON Afi Ekoue » sont la même personne. */
    static String sameName(String... names) {
        var words = Normalizer.normalize(String.join(" ", names), Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        return String.join(" ", new TreeSet<>(Arrays.asList(words))).strip();
    }

    static String clean(String value) {
        return value == null || value.isBlank() ? null : value.strip().replaceAll("\\s+", " ");
    }

    static BusinessRuleException changed() {
        return new BusinessRuleException("Cette fiche vient d’être modifiée par quelqu’un d’autre. Rechargez la page.");
    }
}
