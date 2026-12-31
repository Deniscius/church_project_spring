package com.eyram.dev.church_project_spring.business.service.catechism;

import static com.eyram.dev.church_project_spring.business.service.catechism.CatechismModels.*;
import static com.eyram.dev.church_project_spring.business.service.catechism.CatechismStore.*;

import com.eyram.dev.church_project_spring.business.service.pastoral.ProgramService;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Qui peut recevoir un sacrement cette année. Le secrétariat prépare, le curé admet. */
@Service
@RequiredArgsConstructor
@Transactional
@PreAuthorize("hasAuthority('catechism:manage')")
public class SacramentService {
    private final JdbcTemplate jdbc;
    private final CatechismStore store;

    /** Ceux qui sont dans la dernière année du parcours, et ceux déjà admis. */
    @Transactional(readOnly = true)
    public SacramentPage candidates(UUID parishId, Integer wanted, Sacrament kind) {
        long pid = store.parish(parishId, false).getId();
        int year = wanted == null ? currentYear() : wanted;
        return new SacramentPage(year, kind, read(pid, year, kind));
    }

    private List<Candidate> read(long pid, int year, Sacrament kind) {
        var settings = store.settings(pid);
        var attendance = store.attendance(pid, year);
        return jdbc.query("""
                SELECT p.*,g.name group_name,g.path,g.step,s.public_id admission,s.received_on,b.public_id baptism_admission
                FROM catechism_enrolment e JOIN catechism_person p ON p.public_id=e.person_id JOIN catechism_group g ON g.public_id=e.group_id
                LEFT JOIN catechism_sacrament s ON s.person_id=p.public_id AND s.kind=? LEFT JOIN catechism_sacrament b ON b.person_id=p.public_id AND b.kind='BAPTISM'
                WHERE e.paroisse_id=? AND e.school_year=? AND p.left_on IS NULL AND (s.public_id IS NULL OR s.school_year=?) ORDER BY lower(p.last_name),lower(p.first_names) LIMIT 10000""", (r, n) -> {
            var path = Path.valueOf(r.getString("path"));
            var baptism = Baptism.valueOf(r.getString("baptism"));
            boolean admitted = r.getObject("admission") != null;
            boolean last = r.getInt("step") == settings.years(path);
            boolean concerned = last && switch (kind) {
                case BAPTISM -> path != Path.CONFIRMATION && baptism == Baptism.NO;
                case COMMUNION -> path != Path.CONFIRMATION;
                case CONFIRMATION -> path != Path.COMMUNION;
            };
            if (!admitted && !concerned) return null;
            var id = r.getObject("public_id", UUID.class);
            var received = r.getObject("received_on", LocalDate.class);
            var check = new ArrayList<String>();
            if (!admitted) {
                check.addAll(missing(path, r.getObject("birth_date", LocalDate.class), baptism, r.getString("guardian_phone"), r.getBoolean("guardian_consent")));
                if (kind != Sacrament.BAPTISM && baptism == Baptism.NO && r.getObject("baptism_admission") == null) check.add("Baptême à recevoir d’abord");
                var a = attendance.getOrDefault(id, Attendance.NONE);
                if (a.inRow() >= WORRYING || a.sessions() >= 4 && a.absences() * 3 > a.sessions()) check.add(a.absences() + " absences sur " + a.sessions() + " rencontres");
            }
            var state = received != null ? SacramentState.RECEIVED : admitted ? SacramentState.ADMITTED : check.isEmpty() ? SacramentState.READY : SacramentState.CHECK;
            return new Candidate(id, r.getString("last_name"), r.getString("first_names"), r.getString("group_name"), state, check, received);
        }, kind.name(), pid, year, year).stream().filter(Objects::nonNull).toList();
    }

    @PreAuthorize("hasAuthority('catechism:admit')")
    public void admit(UUID parishId, AdmissionInput input) {
        long pid = store.parish(parishId, true).getId();
        var known = read(pid, input.year(), input.kind()).stream().collect(Collectors.toMap(Candidate::id, Function.identity()));
        for (var id : new LinkedHashSet<>(input.people())) {
            var candidate = known.get(id);
            if (candidate == null) throw new ResourceNotFoundException("Une de ces personnes n’est plus dans la liste. Rechargez la page.");
            if (candidate.state() == SacramentState.CHECK && !input.keep()) throw new BusinessRuleException(candidate.lastName() + " " + candidate.firstNames() + " : " + String.join(", ", candidate.toCheck()).toLowerCase(Locale.ROOT) + ".");
            jdbc.update("INSERT INTO catechism_sacrament(public_id,paroisse_id,person_id,kind,school_year,admitted_by) VALUES (?,?,?,?,?,?) ON CONFLICT(person_id,kind) DO NOTHING", UUID.randomUUID(), pid, id, input.kind().name(), input.year(), ProgramService.actor());
        }
    }

    @PreAuthorize("hasAuthority('catechism:admit')")
    public void withdraw(UUID parishId, WithdrawalInput input) {
        long pid = store.parish(parishId, true).getId();
        if (jdbc.update("DELETE FROM catechism_sacrament WHERE person_id=? AND kind=? AND paroisse_id=? AND received_on IS NULL", input.person(), input.kind().name(), pid) != 1) {
            throw new BusinessRuleException("Ce sacrement est déjà reçu, ou l’admission est déjà retirée.");
        }
    }

    /** Le jour de la célébration est passé : la fiche de chacun le garde. */
    public void receive(UUID parishId, ReceptionInput input) {
        long pid = store.parish(parishId, true).getId();
        for (var id : new LinkedHashSet<>(input.people())) {
            if (jdbc.update("UPDATE catechism_sacrament SET received_on=? WHERE person_id=? AND kind=? AND paroisse_id=?", input.receivedOn(), id, input.kind().name(), pid) != 1) {
                throw new BusinessRuleException("Le curé doit d’abord admettre toutes ces personnes.");
            }
            if (input.kind() == Sacrament.BAPTISM) {
                jdbc.update("UPDATE catechism_person SET baptism='YES',baptised_on=?,baptised_at=coalesce(baptised_at,(SELECT left(nom,150) FROM paroisse WHERE id=?)),version=version+1 WHERE public_id=? AND paroisse_id=?", input.receivedOn(), pid, id, pid);
            }
        }
    }
}
