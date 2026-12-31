package com.eyram.dev.church_project_spring.business.service.catechism;

import static com.eyram.dev.church_project_spring.business.service.catechism.CatechismModels.*;
import static com.eyram.dev.church_project_spring.business.service.catechism.CatechismStore.*;

import com.eyram.dev.church_project_spring.business.security.Permission;
import com.eyram.dev.church_project_spring.business.utils.SecurityUtils;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.service.pastoral.ProgramService;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** L'appel. Un catéchiste ne voit que ses groupes, et de chacun seulement le nom et les absences. */
@Service
@RequiredArgsConstructor
@Transactional
@PreAuthorize("hasAuthority('catechism:teach')")
public class RollCallService {
    private final JdbcTemplate jdbc;
    private final CatechismStore store;
    private final TenantAccessService access;

    /** Compte dont on limite les groupes ; vide pour le secrétariat et le clergé. */
    private UUID teacher() {
        return access.hasPermission(Permission.CATECHISM_MANAGE) ? null : SecurityUtils.getCurrentUserPublicId();
    }

    @Transactional(readOnly = true)
    public List<Group> myGroups(UUID parishId) {
        long pid = store.parish(parishId, false).getId();
        return store.groups(pid, currentYear(), null, teacher());
    }

    private Group mine(long pid, UUID id) {
        return store.groups(pid, null, id, teacher()).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Ce groupe n’est pas dans votre liste."));
    }

    @Transactional(readOnly = true)
    public RollCall read(UUID parishId, UUID groupId, LocalDate wanted) {
        long pid = store.parish(parishId, false).getId();
        var group = mine(pid, groupId);
        int year = store.yearOf(pid, groupId);
        var today = today();
        // Sans choix, la dernière rencontre prévue : on fait souvent l'appel le jour même, parfois le lendemain.
        var date = wanted != null ? wanted : group.weekday() == null ? today : today.with(TemporalAdjusters.previousOrSame(group.weekday()));
        var dates = jdbc.queryForList("SELECT held_on FROM catechism_session WHERE group_id=? AND paroisse_id=? ORDER BY held_on DESC LIMIT 60", LocalDate.class, groupId, pid);
        var absent = new HashSet<UUID>();
        var takenBy = new String[1];
        jdbc.query("SELECT s.taken_by,a.person_id,a.present FROM catechism_session s LEFT JOIN catechism_attendance a ON a.session_id=s.public_id WHERE s.group_id=? AND s.held_on=? AND s.paroisse_id=?", r -> {
            takenBy[0] = r.getString(1);
            if (r.getObject(2) != null && !r.getBoolean(3)) absent.add(r.getObject(2, UUID.class));
        }, groupId, date, pid);
        var people = store.people(pid, year, groupId).stream().map(p -> new Pupil(p.id(), p.lastName(), p.firstNames(), !absent.contains(p.id()), p.absentInRow())).toList();
        return new RollCall(groupId, group.name(), date, dates.contains(date), takenBy[0], dates, people);
    }

    public void save(UUID parishId, UUID groupId, RollCallInput input) {
        long pid = store.parish(parishId, true).getId();
        mine(pid, groupId);
        int year = store.yearOf(pid, groupId);
        var dates = store.dates(pid, year);
        if (input.date().isAfter(today())) throw new BusinessRuleException("Cette rencontre n’a pas encore eu lieu.");
        if (input.date().isBefore(LocalDate.of(year, 9, 1)) || input.date().isAfter(dates.endsOn().plusMonths(2))) throw new BusinessRuleException("Cette date n’est pas dans l’année " + yearName(year) + ".");
        var people = store.people(pid, year, groupId).stream().map(PersonLine::id).collect(Collectors.toSet());
        if (people.isEmpty()) throw new BusinessRuleException("Aucun inscrit dans ce groupe pour l’instant.");
        if (!people.containsAll(input.absent())) throw new BusinessRuleException("La liste du groupe vient de changer. Rechargez la page.");
        var id = jdbc.queryForObject("INSERT INTO catechism_session(public_id,paroisse_id,group_id,held_on,taken_by) VALUES (?,?,?,?,?) ON CONFLICT(group_id,held_on) DO UPDATE SET taken_by=excluded.taken_by,taken_at=now() RETURNING public_id",
                UUID.class, UUID.randomUUID(), pid, groupId, input.date(), ProgramService.actor());
        var absent = new HashSet<>(input.absent());
        jdbc.batchUpdate("INSERT INTO catechism_attendance(session_id,person_id,paroisse_id,present) VALUES (?,?,?,?) ON CONFLICT(session_id,person_id) DO UPDATE SET present=excluded.present",
                people.stream().map(person -> new Object[]{id, person, pid, !absent.contains(person)}).toList());
    }
}
