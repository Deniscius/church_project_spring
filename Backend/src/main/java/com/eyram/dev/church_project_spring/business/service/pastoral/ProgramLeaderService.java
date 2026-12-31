package com.eyram.dev.church_project_spring.business.service.pastoral;

import static com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.*;
import static com.eyram.dev.church_project_spring.business.service.pastoral.ProgramModels.*;

import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Le programme d'un groupe, vu par son responsable avec un lien personnel et sans compte.
 * Le lien désigne un seul programme : rien de ce qui est lu ou écrit ici ne sort de ce programme.
 */
@Service
@RequiredArgsConstructor
@Transactional
@PlatformDatabaseScope
public class ProgramLeaderService {
    private static final String CLOSED = "Ce lien ne fonctionne plus. Demandez-en un nouveau au secrétariat de la paroisse.";

    private final JdbcTemplate jdbc;
    private final ProgramStore store;
    private final ProgramLinks links;

    private record Opened(long pid, UUID parishId, String parish, UUID groupId, String group, String leader, Year year) {
        String author() {
            return leader == null ? group : leader;
        }
    }

    private Opened open(String token) {
        var program = links.read(token, id -> jdbc.queryForList("SELECT link_number FROM pastoral_program WHERE public_id=?", Integer.class, id).stream().findFirst().orElse(0))
                .orElseThrow(() -> new ResourceNotFoundException(CLOSED));
        return jdbc.query("""
                SELECT q.id pid,q.public_id parish_id,q.nom parish_name,s.public_id group_id,coalesce(c.nom,s.name) group_name,y.*,
                  (SELECT p.name FROM pastoral_mandate m JOIN liturgy_participant p ON p.public_id=m.participant_id WHERE m.structure_id=s.public_id AND m.responsibility=? AND m.ends_on IS NULL ORDER BY m.starts_on DESC LIMIT 1) leader_name
                FROM pastoral_program g JOIN paroisse q ON q.id=g.paroisse_id
                JOIN pastoral_structure s ON s.public_id=g.structure_id AND s.paroisse_id=g.paroisse_id LEFT JOIN chorale c ON c.id=s.choir_id
                JOIN pastoral_year y ON y.public_id=g.year_id AND y.paroisse_id=g.paroisse_id
                WHERE g.public_id=? AND q.parish_life AND q.is_active AND NOT q.status_del AND s.active AND NOT coalesce(c.status_del,false) AND y.ends_on>=?""",
                (r, n) -> new Opened(r.getLong("pid"), r.getObject("parish_id", UUID.class), r.getString("parish_name"), r.getObject("group_id", UUID.class), r.getString("group_name"), r.getString("leader_name"),
                        new Year(r.getObject("public_id", UUID.class), r.getString("name"), r.getObject("starts_on", java.time.LocalDate.class), r.getObject("ends_on", java.time.LocalDate.class), r.getObject("programs_due_on", java.time.LocalDate.class), r.getLong("version"))),
                ProgramService.LEADER, program, ProgramStore.today()).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException(CLOSED));
    }

    private Opened change(String token) {
        var opened = open(token);
        store.lock(opened.pid());
        return opened;
    }

    @Transactional(readOnly = true)
    public LeaderProgram program(String token) {
        var o = open(token);
        var program = store.program(o.pid(), o.year().id(), o.groupId());
        return new LeaderProgram(o.parish(), o.group(), o.leader(), o.year(), program.status(), program.submittedAt(),
                store.lines(o.pid(), o.year().id(), o.groupId()), store.places(o.pid()));
    }

    public void add(String token, List<LineInput> lines) {
        var o = change(token);
        lines.forEach(line -> store.add(o.pid(), o.year(), o.groupId(), line));
        store.reopen(o.pid(), o.year().id(), o.groupId(), o.author());
    }

    private Line draft(Opened o, UUID id) {
        var line = store.find(o.pid(), o.year().id(), o.groupId(), id);
        if (line.state() == State.CONFIRMED) throw new BusinessRuleException("La paroisse a déjà validé cette activité. Pour la changer, parlez-en au secrétariat.");
        return line;
    }

    public void update(String token, UUID id, LineInput line) {
        var o = change(token);
        draft(o, id);
        store.update(o.pid(), o.year(), o.groupId(), id, line);
    }

    public void remove(String token, UUID id) {
        var o = change(token);
        store.delete(o.pid(), draft(o, id).id());
    }

    public void submit(String token) {
        var o = change(token);
        store.submit(o.pid(), o.year().id(), o.groupId(), o.author());
    }

    @Transactional(readOnly = true)
    public List<FileLine> readFile(String token, String name, byte[] content) {
        return ProgramFileReader.read(name, content, open(token).year());
    }
}
