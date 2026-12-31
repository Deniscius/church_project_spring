package com.eyram.dev.church_project_spring.business.service.catechism;

import static com.eyram.dev.church_project_spring.business.service.catechism.CatechismModels.*;
import static com.eyram.dev.church_project_spring.business.service.catechism.CatechismStore.*;

import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Groupes, inscriptions, parcours et catéchistes, tenus par le secrétariat et le clergé. */
@Service
@RequiredArgsConstructor
@Transactional
@PreAuthorize("hasAuthority('catechism:manage')")
public class CatechismService {
    private static final List<String> USUAL_PLACES = List.of("Salle paroissiale", "Église", "Chapelle");

    private final JdbcTemplate jdbc;
    private final CatechismStore store;

    private static int valid(Integer year) {
        int value = year == null ? currentYear() : year;
        if (value < 2000 || value > currentYear() + 1) throw new BusinessRuleException("Cette année n’est pas encore ouverte.");
        return value;
    }

    @Transactional(readOnly = true)
    public Overview overview(UUID parishId, Integer wanted) {
        long pid = store.parish(parishId, false).getId();
        int year = valid(wanted);
        var years = new TreeSet<Integer>(Comparator.reverseOrder());
        years.addAll(jdbc.queryForList("SELECT DISTINCT school_year FROM catechism_group WHERE paroisse_id=?", Integer.class, pid));
        years.add(currentYear());
        var dates = store.dates(pid, year);
        var groups = store.groups(pid, year, null, null);
        var places = new LinkedHashSet<>(USUAL_PLACES);
        places.addAll(jdbc.queryForList("SELECT place FROM catechism_group WHERE paroisse_id=? AND place IS NOT NULL GROUP BY place ORDER BY count(*) DESC,place LIMIT 6", String.class, pid));
        return new Overview(year, List.copyOf(years), dates.startsOn(), dates.endsOn(), store.settings(pid), groups, groups.stream().mapToInt(Group::people).sum(), List.copyOf(places), years.contains(year + 1));
    }

    public void saveSettings(UUID parishId, Integer wanted, SettingsInput input) {
        long pid = store.parish(parishId, true).getId();
        int year = valid(wanted);
        if (!input.endsOn().isAfter(input.startsOn())) throw new BusinessRuleException("La fin doit venir après le début.");
        if (input.startsOn().isBefore(LocalDate.of(year, 7, 1)) || input.endsOn().isAfter(LocalDate.of(year + 1, 12, 31))) throw new BusinessRuleException("Ces dates ne sont pas dans l’année " + yearName(year) + ".");
        for (var path : Path.values()) {
            int years = new Settings(input.communionYears(), input.confirmationYears(), input.adultYears()).years(path);
            if (store.groups(pid, year, null, null).stream().anyMatch(g -> g.path() == path && g.step() > years)) throw new BusinessRuleException("Un groupe de cette année dépasse cette durée. Changez d’abord son année de parcours.");
        }
        jdbc.update("INSERT INTO catechism_setting(paroisse_id,communion_years,confirmation_years,adult_years) VALUES (?,?,?,?) ON CONFLICT(paroisse_id) DO UPDATE SET communion_years=excluded.communion_years,confirmation_years=excluded.confirmation_years,adult_years=excluded.adult_years",
                pid, input.communionYears(), input.confirmationYears(), input.adultYears());
        jdbc.update("INSERT INTO catechism_year(paroisse_id,school_year,starts_on,ends_on) VALUES (?,?,?,?) ON CONFLICT(paroisse_id,school_year) DO UPDATE SET starts_on=excluded.starts_on,ends_on=excluded.ends_on", pid, year, input.startsOn(), input.endsOn());
    }

    // Groupes

    static String defaultName(Path path, int step, int years) {
        var rank = step == 1 ? "1re année" : step + "e année";
        return switch (path) {
            case COMMUNION -> "Première communion, " + rank;
            case CONFIRMATION -> years == 1 ? "Confirmation" : "Confirmation, " + rank;
            case ADULT -> years == 1 ? "Catéchumènes adultes" : "Catéchumènes adultes, " + rank;
        };
    }

    public UUID addGroup(UUID parishId, Integer wanted, GroupInput input) {
        long pid = store.parish(parishId, true).getId();
        int year = valid(wanted);
        if (year < currentYear()) throw new BusinessRuleException("Cette année est terminée.");
        store.ensureYear(pid, year);
        var id = UUID.randomUUID();
        write(pid, year, id, input, true);
        return id;
    }

    public void updateGroup(UUID parishId, UUID id, GroupInput input) {
        long pid = store.parish(parishId, true).getId();
        write(pid, store.yearOf(pid, id), id, input, false);
    }

    private void write(long pid, int year, UUID id, GroupInput input, boolean create) {
        int years = store.settings(pid).years(input.path());
        if (input.step() > years) throw new BusinessRuleException("Ce parcours dure " + (years == 1 ? "un an" : years + " ans") + " dans votre paroisse.");
        if (input.weekday() != null && input.time() == null) throw new BusinessRuleException("Choisissez aussi l’heure de la rencontre.");
        var name = clean(input.name());
        if (name == null) name = defaultName(input.path(), input.step(), years);
        var same = name;
        if (store.groups(pid, year, null, null).stream().anyMatch(g -> !g.id().equals(id) && g.name().equalsIgnoreCase(same))) throw new BusinessRuleException("Un groupe porte déjà ce nom cette année. Ajoutez par exemple « A » ou « B ».");
        var weekday = input.weekday() == null ? null : input.weekday().name();
        var time = weekday == null ? null : input.time();
        int duration = input.durationMinutes() == null ? 60 : input.durationMinutes();
        if (create) {
            jdbc.update("INSERT INTO catechism_group(public_id,paroisse_id,school_year,path,step,name,weekday,at_time,duration_minutes,place) VALUES (?,?,?,?,?,?,?,?,?,?)",
                    id, pid, year, input.path().name(), input.step(), name, weekday, time, duration, clean(input.place()));
        } else if (jdbc.update("UPDATE catechism_group SET path=?,step=?,name=?,weekday=?,at_time=?,duration_minutes=?,place=?,version=version+1 WHERE public_id=? AND paroisse_id=? AND version=?",
                input.path().name(), input.step(), name, weekday, time, duration, clean(input.place()), id, pid, input.version()) != 1) throw changed();
        if (input.teachers() == null) return;
        jdbc.update("DELETE FROM catechism_group_teacher WHERE group_id=? AND paroisse_id=?", id, pid);
        for (var teacher : new LinkedHashSet<>(input.teachers())) {
            if (jdbc.update("INSERT INTO catechism_group_teacher(group_id,teacher_id,paroisse_id) SELECT ?,public_id,paroisse_id FROM catechism_teacher WHERE public_id=? AND paroisse_id=? AND active", id, teacher, pid) != 1) {
                throw new ResourceNotFoundException("Ce catéchiste n’est plus dans la liste.");
            }
        }
    }

    public void removeGroup(UUID parishId, UUID id) {
        long pid = store.parish(parishId, true).getId();
        store.group(pid, id);
        if (jdbc.queryForObject("SELECT (SELECT count(*) FROM catechism_enrolment WHERE group_id=?)+(SELECT count(*) FROM catechism_session WHERE group_id=?)", Long.class, id, id) > 0) {
            throw new BusinessRuleException("Ce groupe a déjà des inscrits ou des appels : il reste dans l’historique.");
        }
        jdbc.update("DELETE FROM catechism_group WHERE public_id=? AND paroisse_id=?", id, pid);
    }

    @Transactional(readOnly = true)
    public GroupPage group(UUID parishId, UUID id) {
        long pid = store.parish(parishId, false).getId();
        int year = store.yearOf(pid, id);
        return new GroupPage(store.group(pid, id), year, store.people(pid, year, id));
    }

    // Inscriptions

    private record Known(UUID id, String name, LocalDate birth, PersonLine line) {}

    private List<Known> known(long pid) {
        return jdbc.query("SELECT DISTINCT ON (p.public_id) p.public_id,p.last_name,p.first_names,p.birth_date,p.left_on,e.group_id,g.name group_name,g.school_year FROM catechism_person p LEFT JOIN catechism_enrolment e ON e.person_id=p.public_id"
                + " LEFT JOIN catechism_group g ON g.public_id=e.group_id WHERE p.paroisse_id=? ORDER BY p.public_id,e.school_year DESC", (r, n) -> {
            var id = r.getObject("public_id", UUID.class);
            var group = r.getObject("left_on") != null ? "A quitté la catéchèse" : r.getString("group_name") == null ? null : r.getString("group_name") + ", " + yearName(r.getInt("school_year"));
            return new Known(id, sameName(r.getString("last_name"), r.getString("first_names")), r.getObject("birth_date", LocalDate.class),
                    new PersonLine(id, r.getString("last_name"), r.getString("first_names"), r.getObject("group_id", UUID.class), group, 0, 0, 0, false));
        }, pid);
    }

    @Transactional(readOnly = true)
    public List<PersonLine> enrolled(UUID parishId, Integer year) {
        return store.people(store.parish(parishId, false).getId(), valid(year), null);
    }

    /** Parmi toutes les années : une ancienne fiche se retrouve et se réinscrit. */
    @Transactional(readOnly = true)
    public List<PersonLine> search(UUID parishId, String text) {
        long pid = store.parish(parishId, false).getId();
        var words = sameName(text == null ? "" : text);
        if (words.length() < 2) return List.of();
        return known(pid).stream().filter(k -> Arrays.stream(words.split(" ")).allMatch(k.name()::contains)).map(Known::line)
                .sorted(Comparator.comparing(PersonLine::lastName, String.CASE_INSENSITIVE_ORDER).thenComparing(PersonLine::firstNames)).limit(30).toList();
    }

    public Enrolled enrol(UUID parishId, EnrolmentInput input) {
        long pid = store.parish(parishId, true).getId();
        int year = store.yearOf(pid, input.groupId());
        if (year < currentYear()) throw new BusinessRuleException("Cette année est terminée.");
        var v = input.person();
        if (!input.sure()) {
            var name = sameName(v.lastName(), v.firstNames());
            var same = known(pid).stream().filter(k -> k.name().equals(name) && (k.birth() == null || v.birthDate() == null || k.birth().equals(v.birthDate()))).map(Known::line).toList();
            if (!same.isEmpty()) return new Enrolled(null, same);
        }
        var id = UUID.randomUUID();
        jdbc.update("INSERT INTO catechism_person(public_id,paroisse_id,last_name,first_names,birth_date,baptism,baptised_on,baptised_at,guardian_name,guardian_phone,guardian_consent) VALUES (?,?,?,?,?,?,?,?,?,?,?)", person(id, pid, v));
        jdbc.update("INSERT INTO catechism_enrolment(public_id,paroisse_id,person_id,school_year,group_id) VALUES (?,?,?,?,?)", UUID.randomUUID(), pid, id, year, input.groupId());
        return new Enrolled(id, List.of());
    }

    private static Object[] person(UUID id, long pid, PersonInput v) {
        boolean baptised = v.baptism() == Baptism.YES;
        return new Object[]{id, pid, clean(v.lastName()), clean(v.firstNames()), v.birthDate(), v.baptism().name(), baptised ? v.baptisedOn() : null, baptised ? clean(v.baptisedAt()) : null,
                clean(v.guardianName()), clean(v.guardianPhone()), v.guardianConsent()};
    }

    @Transactional(readOnly = true)
    public Person person(UUID parishId, UUID id) {
        long pid = store.parish(parishId, false).getId();
        return read(pid, id);
    }

    private Person read(long pid, UUID id) {
        var steps = new ArrayList<Step>();
        int[] inRow = {0};
        record Row(int year, UUID group, Path path, int step, String name, Result result) {}
        for (var row : jdbc.query("SELECT e.school_year,e.result,g.* FROM catechism_enrolment e JOIN catechism_group g ON g.public_id=e.group_id WHERE e.person_id=? AND e.paroisse_id=? ORDER BY e.school_year DESC",
                (r, n) -> new Row(r.getInt("school_year"), r.getObject("public_id", UUID.class), Path.valueOf(r.getString("path")), r.getInt("step"), r.getString("name"), r.getString("result") == null ? null : Result.valueOf(r.getString("result"))), id, pid)) {
            var a = store.attendance(pid, row.year()).getOrDefault(id, Attendance.NONE);
            if (steps.isEmpty()) inRow[0] = a.inRow();
            steps.add(new Step(row.year(), row.group(), row.path(), row.step(), row.name(), row.result(), a.sessions(), a.absences(), store.group(pid, row.group()).teachers().stream().map(TeacherName::name).toList()));
        }
        var sacraments = jdbc.query("SELECT * FROM catechism_sacrament WHERE person_id=? AND paroisse_id=? ORDER BY admitted_at", (r, n) -> new Received(Sacrament.valueOf(r.getString("kind")), r.getString("admitted_by"),
                r.getTimestamp("admitted_at").toLocalDateTime().toLocalDate(), r.getObject("received_on", LocalDate.class)), id, pid);
        boolean removable = sacraments.isEmpty() && steps.stream().allMatch(s -> s.sessions() == 0 && s.result() == null);
        return jdbc.query("SELECT * FROM catechism_person WHERE public_id=? AND paroisse_id=?", (r, n) -> new Person(id, r.getString("last_name"), r.getString("first_names"), r.getObject("birth_date", LocalDate.class),
                        Baptism.valueOf(r.getString("baptism")), r.getObject("baptised_on", LocalDate.class), r.getString("baptised_at"), r.getString("guardian_name"), r.getString("guardian_phone"), r.getBoolean("guardian_consent"),
                        r.getObject("left_on", LocalDate.class), r.getString("left_reason"), r.getLong("version"), steps, sacraments, inRow[0], removable), id, pid)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Cette personne n’est pas dans la catéchèse de votre paroisse."));
    }

    public void updatePerson(UUID parishId, UUID id, PersonInput input) {
        long pid = store.parish(parishId, true).getId();
        read(pid, id);
        var v = person(id, pid, input);
        if (jdbc.update("UPDATE catechism_person SET last_name=?,first_names=?,birth_date=?,baptism=?,baptised_on=?,baptised_at=?,guardian_name=?,guardian_phone=?,guardian_consent=?,version=version+1 WHERE public_id=? AND paroisse_id=? AND version=?",
                v[2], v[3], v[4], v[5], v[6], v[7], v[8], v[9], v[10], id, pid, input.version()) != 1) throw changed();
    }

    /** Une fiche ouverte par erreur s'efface ; dès le premier appel, on note plutôt un départ. */
    public void removePerson(UUID parishId, UUID id) {
        long pid = store.parish(parishId, true).getId();
        if (!read(pid, id).removable()) throw new BusinessRuleException("Cette personne a déjà un parcours. Notez plutôt son départ.");
        jdbc.update("DELETE FROM catechism_person WHERE public_id=? AND paroisse_id=?", id, pid);
    }

    /** Change de groupe, ou réinscrit une personne connue dans l'année de ce groupe. */
    public void move(UUID parishId, UUID id, UUID groupId) {
        long pid = store.parish(parishId, true).getId();
        read(pid, id);
        int year = store.yearOf(pid, groupId);
        if (year < currentYear()) throw new BusinessRuleException("Cette année est terminée.");
        jdbc.update("UPDATE catechism_person SET left_on=NULL,left_reason=NULL,version=version+1 WHERE public_id=? AND paroisse_id=?", id, pid);
        jdbc.update("INSERT INTO catechism_enrolment(public_id,paroisse_id,person_id,school_year,group_id) VALUES (?,?,?,?,?) ON CONFLICT(person_id,school_year) DO UPDATE SET group_id=excluded.group_id", UUID.randomUUID(), pid, id, year, groupId);
    }

    public void leave(UUID parishId, UUID id, LeaveInput input) {
        long pid = store.parish(parishId, true).getId();
        read(pid, id);
        jdbc.update("UPDATE catechism_person SET left_on=?,left_reason=?,version=version+1 WHERE public_id=? AND paroisse_id=?", input.on() == null ? today() : input.on(), clean(input.reason()), id, pid);
    }

    // Année suivante

    private record Destination(Path path, int step) {}

    /** Après la dernière année vers la communion vient la confirmation ; ensuite le parcours est terminé. */
    private static Destination after(Path path, int step, Settings settings) {
        if (step < settings.years(path)) return new Destination(path, step + 1);
        return path == Path.COMMUNION ? new Destination(Path.CONFIRMATION, 1) : null;
    }

    private Set<UUID> enrolled(long pid, int year) {
        return new HashSet<>(jdbc.queryForList("SELECT person_id FROM catechism_enrolment WHERE paroisse_id=? AND school_year=?", UUID.class, pid, year));
    }

    @Transactional(readOnly = true)
    public NextYear nextYear(UUID parishId, Integer wanted) {
        long pid = store.parish(parishId, false).getId();
        int year = nextFrom(wanted);
        var settings = store.settings(pid);
        var done = enrolled(pid, year + 1);
        var people = store.people(pid, year, null);
        var groups = store.groups(pid, year, null, null).stream().map(g -> {
            var next = after(g.path(), g.step(), settings);
            return new NextGroup(g.id(), g.name(), g.path(), g.step(), next == null ? null : defaultName(next.path(), next.step(), settings.years(next.path())),
                    people.stream().filter(p -> g.id().equals(p.groupId()) && !done.contains(p.id())).toList());
        }).toList();
        return new NextYear(year, year + 1, (int) people.stream().filter(p -> done.contains(p.id())).count(), groups);
    }

    private static int nextFrom(Integer wanted) {
        int year = valid(wanted);
        if (year + 1 > currentYear() + 1) throw new BusinessRuleException("L’année suivante se prépare quand celle-ci a commencé.");
        return year;
    }

    /** Fait passer tout le monde, sauf ceux qui refont l'année. Les groupes reprennent leur jour, leur salle et leurs catéchistes. */
    public void openNextYear(UUID parishId, NextYearInput input) {
        long pid = store.parish(parishId, true).getId();
        int year = nextFrom(input.from());
        store.ensureYear(pid, year + 1);
        var settings = store.settings(pid);
        var old = store.groups(pid, year, null, null);
        if (old.isEmpty()) throw new BusinessRuleException("Aucun groupe à reprendre pour cette année.");
        var next = new ArrayList<>(store.groups(pid, year + 1, null, null));
        if (next.isEmpty()) {
            for (var g : old) {
                var id = UUID.randomUUID();
                jdbc.update("INSERT INTO catechism_group(public_id,paroisse_id,school_year,path,step,name,weekday,at_time,duration_minutes,place) SELECT ?,paroisse_id,?,path,step,name,weekday,at_time,duration_minutes,place FROM catechism_group WHERE public_id=?", id, year + 1, g.id());
                jdbc.update("INSERT INTO catechism_group_teacher(group_id,teacher_id,paroisse_id) SELECT ?,gt.teacher_id,gt.paroisse_id FROM catechism_group_teacher gt JOIN catechism_teacher t ON t.public_id=gt.teacher_id AND t.active WHERE gt.group_id=?", id, g.id());
            }
            next.addAll(store.groups(pid, year + 1, null, null));
        }
        var repeats = new HashSet<>(input.repeats() == null ? List.of() : input.repeats());
        var done = enrolled(pid, year + 1);
        var people = store.people(pid, year, null);
        for (var g : old) {
            var target = after(g.path(), g.step(), settings);
            int rank = old.stream().filter(o -> o.path() == g.path() && o.step() == g.step()).toList().indexOf(g);
            for (var p : people) {
                if (!g.id().equals(p.groupId()) || done.contains(p.id())) continue;
                boolean repeat = repeats.contains(p.id());
                jdbc.update("UPDATE catechism_enrolment SET result=? WHERE person_id=? AND school_year=? AND paroisse_id=?", (repeat ? Result.REPEAT : Result.PASSED).name(), p.id(), year, pid);
                var destination = repeat ? new Destination(g.path(), g.step()) : target;
                if (destination == null) continue;
                jdbc.update("INSERT INTO catechism_enrolment(public_id,paroisse_id,person_id,school_year,group_id) VALUES (?,?,?,?,?)", UUID.randomUUID(), pid, p.id(), year + 1, destination(pid, year + 1, next, destination, rank, settings));
            }
        }
    }

    /** Le groupe A passe dans le groupe A de l'année d'après ; s'il n'existe pas, il est créé. */
    private UUID destination(long pid, int year, List<Group> next, Destination wanted, int rank, Settings settings) {
        var matching = next.stream().filter(g -> g.path() == wanted.path() && g.step() == wanted.step()).toList();
        if (!matching.isEmpty()) return matching.get(Math.min(rank, matching.size() - 1)).id();
        var id = UUID.randomUUID();
        write(pid, year, id, new GroupInput(wanted.path(), wanted.step(), null, null, null, null, null, null, 0), true);
        next.add(store.group(pid, id));
        return id;
    }

    // Catéchistes

    public List<Teacher> teachers(UUID parishId) {
        long pid = store.parish(parishId, true).getId();
        adoptAccounts(pid);
        return jdbc.query("""
                SELECT t.*,(SELECT string_agg(g.name,'|' ORDER BY g.path,g.step,g.name) FROM catechism_group_teacher gt JOIN catechism_group g ON g.public_id=gt.group_id WHERE gt.teacher_id=t.public_id AND g.school_year=?) group_names,
                  EXISTS(SELECT 1 FROM users u JOIN paroisse_access a ON a.user_id=u.id AND a.paroisse_id=t.paroisse_id AND a.active AND NOT a.status_del WHERE u.public_id=t.user_public_id AND u.is_active AND NOT u.status_del) has_account
                FROM catechism_teacher t WHERE t.paroisse_id=? ORDER BY lower(t.name) LIMIT 1000""",
                (r, n) -> new Teacher(r.getObject("public_id", UUID.class), r.getString("name"), r.getString("phone"), r.getBoolean("has_account"), r.getBoolean("active"),
                        r.getString("group_names") == null ? List.of() : List.of(r.getString("group_names").split("\\|")), r.getLong("version")), currentYear(), pid);
    }

    /** Un compte de catéchiste retrouve la fiche déjà faite à son nom, sinon il en reçoit une. */
    private void adoptAccounts(long pid) {
        record Account(UUID id, String name, String phone) {}
        var accounts = jdbc.query("SELECT u.public_id,trim(u.prenom||' '||u.nom) full_name,u.telephone FROM users u JOIN paroisse_access a ON a.user_id=u.id WHERE a.paroisse_id=? AND a.role_paroisse='CATECHISTE' AND a.active AND NOT a.status_del AND u.is_active AND NOT u.status_del"
                + " AND NOT EXISTS(SELECT 1 FROM catechism_teacher t WHERE t.paroisse_id=a.paroisse_id AND t.user_public_id=u.public_id)", (r, n) -> new Account(r.getObject(1, UUID.class), r.getString(2), r.getString(3)), pid);
        for (var account : accounts) {
            var same = jdbc.query("SELECT public_id,name FROM catechism_teacher WHERE paroisse_id=? AND user_public_id IS NULL", (r, n) -> sameName(r.getString(2)).equals(sameName(account.name())) ? r.getObject(1, UUID.class) : null, pid).stream().filter(Objects::nonNull).toList();
            var phone = account.phone() == null || account.phone().length() > 30 ? null : clean(account.phone());
            if (same.size() == 1) jdbc.update("UPDATE catechism_teacher SET user_public_id=?,active=true,version=version+1 WHERE public_id=? AND paroisse_id=?", account.id(), same.get(0), pid);
            else jdbc.update("INSERT INTO catechism_teacher(public_id,paroisse_id,name,phone,user_public_id) VALUES (?,?,?,?,?) ON CONFLICT DO NOTHING", UUID.randomUUID(), pid, account.name().substring(0, Math.min(150, account.name().length())), phone, account.id());
        }
    }

    public UUID addTeacher(UUID parishId, TeacherInput input) {
        long pid = store.parish(parishId, true).getId();
        requireFreeName(pid, null, input.name());
        var id = UUID.randomUUID();
        jdbc.update("INSERT INTO catechism_teacher(public_id,paroisse_id,name,phone) VALUES (?,?,?,?)", id, pid, clean(input.name()), clean(input.phone()));
        return id;
    }

    private void requireFreeName(long pid, UUID id, String name) {
        boolean taken = jdbc.query("SELECT public_id,name FROM catechism_teacher WHERE paroisse_id=? AND active", (r, n) -> !r.getObject(1, UUID.class).equals(id) && sameName(r.getString(2)).equals(sameName(name)), pid).contains(true);
        if (taken) throw new BusinessRuleException("Un catéchiste porte déjà ce nom.");
    }

    public void updateTeacher(UUID parishId, UUID id, TeacherInput input) {
        long pid = store.parish(parishId, true).getId();
        if (input.active()) requireFreeName(pid, id, input.name());
        if (jdbc.update("UPDATE catechism_teacher SET name=?,phone=?,active=?,version=version+1 WHERE public_id=? AND paroisse_id=? AND version=?", clean(input.name()), clean(input.phone()), input.active(), id, pid, input.version()) != 1) {
            if (jdbc.queryForObject("SELECT count(*) FROM catechism_teacher WHERE public_id=? AND paroisse_id=?", Long.class, id, pid) == 0) throw new ResourceNotFoundException("Catéchiste introuvable.");
            throw changed();
        }
        if (!input.active()) jdbc.update("DELETE FROM catechism_group_teacher gt USING catechism_group g WHERE g.public_id=gt.group_id AND gt.teacher_id=? AND gt.paroisse_id=? AND g.school_year>=?", id, pid, currentYear());
    }
}
