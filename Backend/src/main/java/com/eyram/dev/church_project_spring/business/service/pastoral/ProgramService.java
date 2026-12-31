package com.eyram.dev.church_project_spring.business.service.pastoral;

import static com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.*;
import static com.eyram.dev.church_project_spring.business.service.pastoral.ProgramModels.*;

import com.eyram.dev.church_project_spring.business.entities.Chorale;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.repositories.ChoraleRepository;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.security.Permission;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.security.UserDetailsImpl;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Les groupes de la paroisse et leur programme annuel : remis, relu, puis validé par le curé ou un vicaire. */
@Service
@RequiredArgsConstructor
@Transactional
@PreAuthorize("hasAuthority('pastoral:read')")
public class ProgramService {
    static final String CLOSED = "Cette rubrique n’est pas encore ouverte pour votre paroisse.";
    static final String LEADER = "Responsable";
    private static final String WHOLE_PARISH = "Toute la paroisse";

    private final JdbcTemplate jdbc;
    private final ParoisseRepository parishes;
    private final ChoraleRepository choirs;
    private final TenantAccessService access;
    private final ProgramStore store;
    private final ProgramLinks links;

    private Paroisse parish(UUID id, boolean write) {
        var parish = parishes.findByPublicIdAndStatusDelFalse(id).orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        if (write) access.checkCatalogWriteAccess(parish);
        else access.checkParoisseAccess(parish);
        if (!parish.isParishLife()) throw new ResourceNotFoundException(CLOSED);
        if (write) store.lock(parish.getId());
        return parish;
    }

    public static String actor() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof UserDetailsImpl user) {
            return user.getFullName() == null || user.getFullName().isBlank() ? user.getUsername() : user.getFullName().strip();
        }
        return "La paroisse";
    }

    private boolean validator() {
        return access.hasPermission(Permission.PROGRAM_VALIDATE);
    }

    // Groupes

    /** Une chorale déjà enregistrée est un groupe comme les autres. */
    private void adoptChoirs(long pid) {
        jdbc.update("INSERT INTO pastoral_structure(public_id,paroisse_id,name,kind,choir_id) SELECT gen_random_uuid(),c.paroisse_id,c.nom,'CHOIR',c.id FROM chorale c WHERE c.paroisse_id=? AND NOT c.status_del AND c.is_active AND NOT EXISTS(SELECT 1 FROM pastoral_structure s WHERE s.choir_id=c.id) ON CONFLICT DO NOTHING", pid);
    }

    public List<Group> groups(UUID parishId) {
        long pid = parish(parishId, false).getId();
        store.lock(pid);
        adoptChoirs(pid);
        return read(pid);
    }

    private List<Group> read(long pid) {
        boolean contacts = access.hasPermission(Permission.PASTORAL_CONTACTS);
        var today = ProgramStore.today();
        return jdbc.query("""
                        SELECT s.public_id,coalesce(c.nom,s.name) display_name,s.kind,s.version,(s.active AND NOT coalesce(c.status_del,false)) in_use,
                          (SELECT count(DISTINCT m.participant_id) FROM pastoral_mandate m WHERE m.structure_id=s.public_id AND (m.ends_on IS NULL OR m.ends_on>=?)) members,
                          leader.name leader_name,leader.phone leader_phone
                        FROM pastoral_structure s LEFT JOIN chorale c ON c.id=s.choir_id
                        LEFT JOIN LATERAL (
                          SELECT p.name,k.phone FROM pastoral_mandate m JOIN liturgy_participant p ON p.public_id=m.participant_id AND p.paroisse_id=m.paroisse_id
                          LEFT JOIN pastoral_contact k ON k.participant_id=p.public_id
                          WHERE m.structure_id=s.public_id AND (m.ends_on IS NULL OR m.ends_on>=?)
                          ORDER BY CASE WHEN m.responsibility=? THEN 0 WHEN m.responsibility ILIKE 'président%' THEN 1 ELSE 2 END,m.starts_on DESC,m.public_id LIMIT 1) leader ON true
                        WHERE s.paroisse_id=? ORDER BY display_name LIMIT 2001""",
                (r, n) -> new Group(r.getObject("public_id", UUID.class), r.getString("display_name"), StructureKind.valueOf(r.getString("kind")),
                        r.getString("leader_name"), contacts ? r.getString("leader_phone") : null, r.getInt("members"), r.getBoolean("in_use"), r.getLong("version")),
                today, today, LEADER, pid);
    }

    private Group group(long pid, UUID id) {
        return read(pid).stream().filter(g -> g.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Groupe introuvable."));
    }

    @PreAuthorize("hasAuthority('pastoral:manage')")
    public UUID addGroup(UUID parishId, GroupInput input) {
        var parish = parish(parishId, true);
        long pid = parish.getId();
        adoptChoirs(pid);
        var name = input.name().strip().replaceAll("\\s+", " ");
        requireFreeName(pid, name, null);
        var id = UUID.randomUUID();
        if (input.kind() == StructureKind.CHOIR) {
            // Une seule chorale, ici comme dans les équipes des messes.
            var choir = new Chorale();
            choir.setPublicId(UUID.randomUUID());
            choir.setNom(name);
            choir.setIsActive(true);
            choir.setStatusDel(false);
            choir.setParoisse(parish);
            jdbc.update("INSERT INTO pastoral_structure(public_id,paroisse_id,name,kind,choir_id) VALUES (?,?,?,'CHOIR',?)", id, pid, name, choirs.saveAndFlush(choir).getId());
        } else {
            jdbc.update("INSERT INTO pastoral_structure(public_id,paroisse_id,name,kind) VALUES (?,?,?,?)", id, pid, name, input.kind().name());
        }
        leader(pid, id, input);
        return id;
    }

    @PreAuthorize("hasAuthority('pastoral:manage')")
    public void updateGroup(UUID parishId, UUID id, GroupInput input) {
        long pid = parish(parishId, true).getId();
        var current = group(pid, id);
        if (current.version() != input.version()) throw new BusinessRuleException("Ce groupe vient d’être modifié. Rechargez la page.");
        var name = input.name().strip().replaceAll("\\s+", " ");
        requireFreeName(pid, name, id);
        if ((current.kind() == StructureKind.CHOIR) != (input.kind() == StructureKind.CHOIR)) throw new BusinessRuleException("Une chorale garde son type : ajoutez plutôt un autre groupe.");
        jdbc.update("UPDATE pastoral_structure SET name=?,kind=?,active=?,version=version+1 WHERE public_id=? AND paroisse_id=?", name, input.kind().name(), input.active(), id, pid);
        jdbc.update("UPDATE chorale c SET nom=?,updated_at=now() FROM pastoral_structure s WHERE s.public_id=? AND s.choir_id=c.id AND c.paroisse_id=? AND c.nom<>?", name, id, pid, name);
        leader(pid, id, input);
    }

    private void requireFreeName(long pid, String name, UUID except) {
        if (read(pid).stream().anyMatch(g -> g.active() && !g.id().equals(except) && g.name().equalsIgnoreCase(name))) throw new BusinessRuleException("Ce groupe existe déjà.");
    }

    /** Le responsable est la personne qui répond pour le groupe ; en changer garde la trace du précédent. */
    private void leader(long pid, UUID groupId, GroupInput input) {
        var name = input.leader() == null ? "" : input.leader().strip().replaceAll("\\s+", " ");
        var phone = input.phone() == null || input.phone().isBlank() ? null : input.phone().strip();
        var today = ProgramStore.today();
        var known = jdbc.queryForList("SELECT m.public_id,m.participant_id,p.name,m.starts_on FROM pastoral_mandate m JOIN liturgy_participant p ON p.public_id=m.participant_id WHERE m.structure_id=? AND m.paroisse_id=? AND m.responsibility=? AND (m.ends_on IS NULL OR m.ends_on>=?) ORDER BY m.starts_on DESC LIMIT 1", groupId, pid, LEADER, today);
        if (!known.isEmpty() && name.equalsIgnoreCase((String) known.get(0).get("name"))) {
            contact(pid, (UUID) known.get(0).get("participant_id"), phone);
            return;
        }
        if (!known.isEmpty()) {
            jdbc.update("UPDATE pastoral_mandate SET ends_on=greatest(starts_on,?::date),responsibility='Ancien responsable',version=version+1 WHERE public_id=? AND paroisse_id=?", today.minusDays(1), known.get(0).get("public_id"), pid);
        }
        if (name.isEmpty()) {
            if (phone != null) throw new BusinessRuleException("Écrivez aussi le nom du responsable.");
            return;
        }
        // La même personne, déjà connue avec le même numéro ou sans numéro, n'est pas créée deux fois.
        var person = jdbc.query("SELECT p.public_id FROM liturgy_participant p LEFT JOIN pastoral_contact k ON k.participant_id=p.public_id WHERE p.paroisse_id=? AND p.kind='PERSON' AND p.active AND lower(p.name)=lower(?) AND (k.phone IS NULL OR k.phone=?) ORDER BY k.phone NULLS LAST LIMIT 1",
                (r, n) -> r.getObject(1, UUID.class), pid, name, phone).stream().findFirst().orElse(null);
        if (person == null) {
            person = UUID.randomUUID();
            jdbc.update("INSERT INTO liturgy_participant(public_id,paroisse_id,name,kind,version) VALUES (?,?,?,'PERSON',1)", person, pid, name);
        }
        contact(pid, person, phone);
        jdbc.update("INSERT INTO pastoral_mandate(public_id,paroisse_id,participant_id,structure_id,responsibility,starts_on) VALUES (?,?,?,?,?,?)", UUID.randomUUID(), pid, person, groupId, LEADER, today);
    }

    private void contact(long pid, UUID person, String phone) {
        jdbc.update("INSERT INTO pastoral_contact(participant_id,paroisse_id,phone) VALUES (?,?,?) ON CONFLICT(participant_id) DO UPDATE SET phone=excluded.phone WHERE pastoral_contact.phone IS DISTINCT FROM excluded.phone", person, pid, phone);
    }

    // Années et programmes

    @PreAuthorize("hasAuthority('pastoral:manage')")
    public UUID saveYear(UUID parishId, UUID id, YearInput input) {
        long pid = parish(parishId, true).getId();
        if (input.endsOn().isBefore(input.startsOn()) || input.endsOn().isAfter(input.startsOn().plusYears(1))) throw new BusinessRuleException("Une année dure douze mois au plus.");
        if (input.dueOn() != null && input.dueOn().isAfter(input.endsOn())) throw new BusinessRuleException("La date de remise doit venir avant la fin de l’année.");
        if (store.years(pid).stream().anyMatch(y -> !y.id().equals(id) && !y.startsOn().isAfter(input.endsOn()) && !y.endsOn().isBefore(input.startsOn()))) {
            throw new BusinessRuleException("Ces dates se mêlent à une autre année déjà créée.");
        }
        if (id == null) {
            var created = UUID.randomUUID();
            jdbc.update("INSERT INTO pastoral_year(public_id,paroisse_id,name,starts_on,ends_on,zone,programs_due_on) VALUES (?,?,?,?,?,'Africa/Lome',?)", created, pid, input.name().strip(), input.startsOn(), input.endsOn(), input.dueOn());
            return created;
        }
        if (jdbc.queryForObject("SELECT count(*) FROM pastoral_activity WHERE paroisse_id=? AND year_id=? AND (starts_on<? OR coalesce(ends_on,starts_on)>?)", Long.class, pid, id, input.startsOn(), input.endsOn()) > 0) {
            throw new BusinessRuleException("Des activités déjà prévues sortiraient de l’année.");
        }
        if (jdbc.update("UPDATE pastoral_year SET name=?,starts_on=?,ends_on=?,programs_due_on=?,version=version+1 WHERE public_id=? AND paroisse_id=? AND version=?", input.name().strip(), input.startsOn(), input.endsOn(), input.dueOn(), id, pid, input.version()) != 1) {
            throw new BusinessRuleException("Cette année vient d’être modifiée. Rechargez la page.");
        }
        return id;
    }

    public Programs programs(UUID parishId, UUID yearId) {
        var parish = parish(parishId, false);
        long pid = parish.getId();
        store.lock(pid);
        adoptChoirs(pid);
        var years = store.years(pid);
        var year = ProgramStore.pick(years, yearId);
        if (year == null) return new Programs(null, years, List.of());
        var all = jdbcEntries(pid, year);
        var places = store.places(pid);
        var occupation = all.values().stream().flatMap(List::stream).anyMatch(ProgramStore::waits) ? store.occupation(pid, parishId, year) : null;
        var result = new ArrayList<ProgramSummary>();
        result.add(summary(pid, year, null, all.getOrDefault(null, List.of()), occupation, places));
        read(pid).stream().filter(g -> g.active() || all.containsKey(g.id())).forEach(g -> result.add(summary(pid, year, g, all.getOrDefault(g.id(), List.of()), occupation, places)));
        return new Programs(year, years, result);
    }

    private Map<UUID, List<Line>> jdbcEntries(long pid, Year year) {
        var result = new HashMap<UUID, List<Line>>();
        var ids = Set.copyOf(jdbc.queryForList("SELECT public_id FROM pastoral_activity WHERE paroisse_id=? AND year_id=?", UUID.class, pid, year.id()));
        for (var entry : store.entries(pid, year.startsOn(), year.endsOn(), false)) {
            if (ids.contains(entry.line().id())) result.computeIfAbsent(entry.groupId(), k -> new ArrayList<>()).add(entry.line());
        }
        return result;
    }

    private ProgramSummary summary(long pid, Year year, Group group, List<Line> lines, ProgramStore.Occupation occupation, List<String> places) {
        var id = group == null ? null : group.id();
        var program = store.program(pid, year.id(), id);
        var waiting = lines.stream().filter(ProgramStore::waits).toList();
        int toCheck = (int) waiting.stream().filter(l -> occupation.conflict(id, l, places) != null).count();
        return new ProgramSummary(id, group == null ? WHOLE_PARISH : group.name(), group == null ? null : group.kind(), group == null ? null : group.leader(), group == null ? null : group.phone(),
                program.status(), program.submittedAt(), program.submittedBy(), program.validatedAt(), lines.size(), waiting.size(), toCheck, (int) lines.stream().filter(l -> l.note() != null).count(), program.linkNumber() > 0);
    }

    private Year requireYear(long pid, UUID yearId) {
        var year = ProgramStore.pick(store.years(pid), yearId);
        if (year == null) throw new BusinessRuleException("Créez d’abord l’année des programmes.");
        return year;
    }

    public Program program(UUID parishId, UUID groupId, UUID yearId) {
        var parish = parish(parishId, false);
        long pid = parish.getId();
        var year = requireYear(pid, yearId);
        var group = groupId == null ? null : group(pid, groupId);
        var program = store.program(pid, year.id(), groupId);
        var places = store.places(pid);
        return new Program(groupId, group == null ? WHOLE_PARISH : group.name(), group == null ? null : group.kind(), group == null ? null : group.leader(), group == null ? null : group.phone(),
                year, program.status(), program.submittedAt(), program.submittedBy(), program.validatedAt(), program.validatedBy(),
                store.checked(pid, parishId, year, groupId, places), places);
    }

    /** Ce que le curé ou un vicaire ajoute est décidé ; le reste attend leur accord. Un lieu déjà pris attend toujours. */
    @PreAuthorize("hasAuthority('pastoral:manage')")
    public List<Line> addLines(UUID parishId, UUID groupId, UUID yearId, List<LineInput> inputs) {
        var parish = parish(parishId, true);
        long pid = parish.getId();
        if (groupId != null) group(pid, groupId);
        var first = inputs.get(0).startsOn();
        var dated = yearId == null && first != null ? ProgramStore.containing(store.years(pid), first) : null;
        if (yearId == null && first != null && dated == null) throw new BusinessRuleException("Créez d’abord l’année qui contient cette date, dans « Groupes et chorales ».");
        var year = dated != null ? dated : requireYear(pid, yearId);
        var ids = inputs.stream().map(input -> store.add(pid, year, groupId, input)).collect(Collectors.toSet());
        return decide(parish, year, groupId, ids);
    }

    @PreAuthorize("hasAuthority('pastoral:manage')")
    public List<Line> updateLine(UUID parishId, UUID groupId, UUID yearId, UUID id, LineInput input) {
        var parish = parish(parishId, true);
        long pid = parish.getId();
        var year = requireYear(pid, yearId);
        requireDecision(store.find(pid, year.id(), groupId, id));
        store.update(pid, year, groupId, id, input);
        return decide(parish, year, groupId, Set.of(id));
    }

    private void requireDecision(Line line) {
        if (line.state() == State.CONFIRMED && !validator()) throw new AccessDeniedException("Cette activité est validée : seul le curé ou un vicaire peut la changer. Pour une seule date, passez par l’agenda.");
    }

    private List<Line> decide(Paroisse parish, Year year, UUID groupId, Set<UUID> ids) {
        long pid = parish.getId();
        store.ensureProgram(pid, year.id(), groupId);
        var places = store.places(pid);
        if (validator()) {
            store.checked(pid, parish.getPublicId(), year, groupId, places).stream()
                    .filter(l -> ids.contains(l.id()) && ProgramStore.waits(l) && l.conflict() == null)
                    .forEach(l -> store.state(pid, l.id(), State.CONFIRMED, null));
        }
        var saved = store.checked(pid, parish.getPublicId(), year, groupId, places).stream().filter(l -> ids.contains(l.id())).toList();
        if (saved.stream().anyMatch(ProgramStore::waits)) store.reopen(pid, year.id(), groupId, actor());
        return saved;
    }

    @PreAuthorize("hasAuthority('pastoral:manage')")
    public void removeLine(UUID parishId, UUID groupId, UUID yearId, UUID id) {
        long pid = parish(parishId, true).getId();
        var line = store.find(pid, requireYear(pid, yearId).id(), groupId, id);
        requireDecision(line);
        if (line.state() == State.DRAFT) store.delete(pid, id);
        else store.state(pid, id, State.CANCELLED, null);
    }

    /** Le secrétariat remet le programme quand le groupe l'a apporté sur papier. */
    @PreAuthorize("hasAuthority('pastoral:manage')")
    public void submit(UUID parishId, UUID groupId, UUID yearId) {
        long pid = parish(parishId, true).getId();
        store.submit(pid, requireYear(pid, yearId).id(), groupId, actor());
    }

    @PreAuthorize("hasAuthority('program:validate')")
    public void validate(UUID parishId, UUID groupId, UUID yearId, ValidationInput input) {
        var parish = parish(parishId, true);
        long pid = parish.getId();
        var year = requireYear(pid, yearId);
        var lines = store.checked(pid, parishId, year, groupId, store.places(pid)).stream().collect(Collectors.toMap(Line::id, l -> l));
        for (var wanted : input.lines()) {
            var line = lines.get(wanted.id());
            if (line == null || line.version() != wanted.version() || line.state() != State.DRAFT) throw ProgramStore.changed();
            if (line.startsOn() == null) throw new BusinessRuleException("« " + line.title() + " » n’a pas encore de date.");
            if (line.conflict() != null && !input.keep()) throw new BusinessRuleException("« " + line.title() + " » : le lieu est déjà pris.");
            store.state(pid, line.id(), State.CONFIRMED, null);
        }
        store.settle(pid, year.id(), groupId, actor());
    }

    @PreAuthorize("hasAuthority('program:validate')")
    public void sendBack(UUID parishId, UUID groupId, UUID yearId, UUID id, ReturnInput input) {
        long pid = parish(parishId, true).getId();
        var year = requireYear(pid, yearId);
        var line = store.find(pid, year.id(), groupId, id);
        if (line.version() != input.version() || line.state() != State.DRAFT) throw ProgramStore.changed();
        store.state(pid, id, State.DRAFT, input.note().strip());
        store.settle(pid, year.id(), groupId, actor());
    }

    /** Donne le lien en cours, ou un nouveau si l'ancien a pu tomber dans d'autres mains. */
    @PreAuthorize("hasAuthority('pastoral:manage')")
    public Link link(UUID parishId, UUID groupId, UUID yearId, boolean renew) {
        long pid = parish(parishId, true).getId();
        var year = requireYear(pid, yearId);
        if (!group(pid, groupId).active()) throw new BusinessRuleException("Ce groupe n’est plus suivi.");
        var id = store.ensureProgram(pid, year.id(), groupId);
        int number = store.program(pid, year.id(), groupId).linkNumber();
        if (renew || number == 0) {
            number++;
            jdbc.update("UPDATE pastoral_program SET link_number=?,version=version+1 WHERE public_id=? AND paroisse_id=?", number, id, pid);
        }
        return new Link(links.token(id, number), year.endsOn());
    }

    @PreAuthorize("hasAuthority('pastoral:manage')")
    public List<FileLine> readFile(UUID parishId, UUID yearId, String name, byte[] content) {
        long pid = parish(parishId, false).getId();
        return ProgramFileReader.read(name, content, requireYear(pid, yearId));
    }
}
