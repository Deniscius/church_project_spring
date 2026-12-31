package com.eyram.dev.church_project_spring.business.service.catechism;

import static com.eyram.dev.church_project_spring.business.service.catechism.CatechismModels.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.security.*;
import com.eyram.dev.church_project_spring.business.service.pastoral.AgendaService;
import com.eyram.dev.church_project_spring.business.service.pastoral.ProgramModels.Source;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.eyram.dev.church_project_spring.shared.TenantContext;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {"app.admin-seed.enabled=false", "app.tenant-catalog.backfill-on-startup=false", "app.demande.unpaid-auto-cancel-enabled=false", "app.demande.unpaid-reminder-enabled=false", "app.demande.celebration-reminder-enabled=false", "app.demande.celebration-auto-complete-enabled=false", "saspay.poll-delay-ms=3600000"})
@EnabledIfEnvironmentVariable(named = "CI_POSTGRES_SMOKE", matches = "true")
@Transactional
class CatechismIntegrationTest {
    @Autowired CatechismService catechism;
    @Autowired SacramentService sacraments;
    @Autowired RollCallService rollCalls;
    @Autowired AgendaService agenda;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager entities;
    @MockitoBean TenantAccessService access;
    UUID parish, other;
    long pid;
    final int year = CatechismStore.currentYear();
    final LocalDate today = CatechismStore.today();

    @BeforeEach
    void setup() {
        parish = UUID.randomUUID();
        other = UUID.randomUUID();
        pid = parish(parish);
        parish(other);
        priest();
        org.mockito.stubbing.Answer<Void> own = invocation -> {
            Paroisse p = invocation.getArgument(0);
            if (!p.getPublicId().equals(parish)) throw new AccessDeniedException("Autre paroisse");
            return null;
        };
        doAnswer(own).when(access).checkParoisseAccess(any());
        doAnswer(own).when(access).checkCatalogWriteAccess(any());
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    long parish(UUID id) {
        return jdbc.queryForObject("INSERT INTO paroisse(public_id,nom,adresse,doyenne_id,statut_tenant,is_active,parish_life,catechism) SELECT ?,?,'Fictif',id,'ACTIVE',true,true,true FROM doyenne ORDER BY id LIMIT 1 RETURNING id", Long.class, id, "Catéchèse " + id);
    }

    void login(UUID id, String... authorities) {
        var granted = Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList();
        var user = new UserDetailsImpl(id, "Emmanuel Agbeko", "test-" + id, 1L, false, 0L, "x", granted, true);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null, granted));
        for (var permission : Permission.values()) when(access.hasPermission(permission)).thenReturn(Arrays.asList(authorities).contains(permission.authority()));
    }

    void priest() { login(UUID.randomUUID(), "catechism:manage", "catechism:teach", "catechism:admit", "agenda:read"); }

    void secretary() { login(UUID.randomUUID(), "catechism:manage", "catechism:teach", "agenda:read"); }

    void teacher(UUID id) { login(id, "catechism:teach", "agenda:read"); }

    UUID group(Path path, int step, String name, UUID... teachers) {
        return catechism.addGroup(parish, year, new GroupInput(path, step, name, today.getDayOfWeek(), LocalTime.of(15, 0), 60, "Salle paroissiale", List.of(teachers), 0));
    }

    static PersonInput child(String last, String first, Baptism baptism) {
        return new PersonInput(last, first, LocalDate.of(2015, 5, 4), baptism, null, null, "Parent fictif", "+22890000000", true, 0);
    }

    UUID enrol(UUID group, String last, Baptism baptism) {
        return catechism.enrol(parish, new EnrolmentInput(child(last, "Afi", baptism), group, false)).id();
    }

    @Test
    void theSamePersonIsNotEnrolledTwiceByMistake() {
        var group = group(Path.COMMUNION, 1, null);
        assertThat(catechism.group(parish, group).group().name()).isEqualTo("Première communion, 1re année");
        var first = catechism.enrol(parish, new EnrolmentInput(child("LAWSON", "Afi Ékoué", Baptism.UNKNOWN), group, false));
        var again = catechism.enrol(parish, new EnrolmentInput(child("Ekoue", "Lawson Afi", Baptism.YES), group, false));
        assertThat(first.id()).isNotNull();
        assertThat(again.id()).isNull();
        assertThat(again.same()).singleElement().satisfies(p -> assertThat(p.id()).isEqualTo(first.id()));
        assertThat(catechism.enrol(parish, new EnrolmentInput(child("Ekoue", "Lawson Afi", Baptism.YES), group, true)).id()).isNotNull();
        assertThat(catechism.overview(parish, null).people()).isEqualTo(2);
        assertThat(catechism.search(parish, "ékoué lawson")).hasSize(2);
        catechism.removePerson(parish, first.id());
        assertThat(catechism.overview(parish, null).people()).isEqualTo(1);
    }

    @Test
    void aCatechistCallsOnlyTheirOwnGroup() {
        var account = UUID.randomUUID();
        var userId = jdbc.queryForObject("INSERT INTO users(public_id,nom,prenom,username,password,is_global,is_active,token_version,role,status_del) VALUES (?,'Tossou','Ama',?,'x',false,true,0,'CATECHISTE',false) RETURNING id", Long.class, account, "ama-" + account);
        jdbc.update("INSERT INTO paroisse_access(public_id,user_id,paroisse_id,role_paroisse,active,status_del) VALUES (?,?,?,'CATECHISTE',true,false)", UUID.randomUUID(), userId, pid);
        catechism.addTeacher(parish, new TeacherInput("Tossou Ama", null, true, 0));
        var ama = catechism.teachers(parish);
        assertThat(ama).singleElement().satisfies(t -> assertThat(t.account()).isTrue());
        var mine = group(Path.COMMUNION, 1, "A", ama.get(0).id());
        var notMine = group(Path.COMMUNION, 1, "B");
        var afi = enrol(mine, "Lawson", Baptism.YES);
        var kofi = enrol(mine, "Mensah", Baptism.YES);
        var elsewhere = enrol(notMine, "Koffi", Baptism.YES);

        teacher(account);
        assertThat(rollCalls.myGroups(parish)).extracting(Group::id).containsExactly(mine);
        assertThatThrownBy(() -> rollCalls.read(parish, notMine, null)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> rollCalls.save(parish, notMine, new RollCallInput(today, List.of()))).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> rollCalls.save(parish, mine, new RollCallInput(today, List.of(elsewhere)))).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> rollCalls.save(parish, mine, new RollCallInput(today.plusDays(1), List.of()))).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> catechism.overview(parish, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> catechism.person(parish, afi)).isInstanceOf(AccessDeniedException.class);

        assertThat(rollCalls.read(parish, mine, null).date()).isEqualTo(today);
        rollCalls.save(parish, mine, new RollCallInput(today, List.of(kofi)));
        rollCalls.save(parish, mine, new RollCallInput(today, List.of(afi)));
        var saved = rollCalls.read(parish, mine, null);
        assertThat(saved.taken()).isTrue();
        assertThat(saved.takenBy()).isEqualTo("Emmanuel Agbeko");
        assertThat(saved.people()).filteredOn(p -> !p.present()).extracting(Pupil::id).containsExactly(afi);
    }

    /** Trois absences de suite se voient ; une présence remet la série à zéro sans effacer les absences. */
    @Test
    void absencesInARowAreCountedFromTheLastMeeting() {
        var group = group(Path.COMMUNION, 1, null);
        var afi = enrol(group, "Lawson", Baptism.YES);
        var sessions = new ArrayList<UUID>();
        for (int i = 0; i < 4; i++) {
            var id = UUID.randomUUID();
            sessions.add(id);
            jdbc.update("INSERT INTO catechism_session(public_id,paroisse_id,group_id,held_on) VALUES (?,?,?,?)", id, pid, group, today.minusDays(i));
            jdbc.update("INSERT INTO catechism_attendance(session_id,person_id,paroisse_id,present) VALUES (?,?,?,?)", id, afi, pid, i == 2);
        }
        assertThat(catechism.group(parish, group).people()).singleElement().satisfies(p -> {
            assertThat(p.sessions()).isEqualTo(4);
            assertThat(p.absences()).isEqualTo(3);
            assertThat(p.absentInRow()).isEqualTo(2);
        });
        assertThat(catechism.person(parish, afi).removable()).isFalse();
        assertThatThrownBy(() -> catechism.removePerson(parish, afi)).isInstanceOf(BusinessRuleException.class);
        catechism.leave(parish, afi, new LeaveInput(null, "Déménagement"));
        assertThat(catechism.group(parish, group).people()).isEmpty();
        catechism.move(parish, afi, group);
        assertThat(catechism.group(parish, group).people()).hasSize(1);
    }

    @Test
    void theParishPriestAdmitsThoseWhoseFileIsReady() {
        var last = group(Path.COMMUNION, 3, null);
        var ready = enrol(last, "Lawson", Baptism.YES);
        var toCheck = enrol(last, "Mensah", Baptism.UNKNOWN);
        var unbaptised = enrol(last, "Koffi", Baptism.NO);
        enrol(group(Path.COMMUNION, 2, null), "Agbo", Baptism.YES);
        var people = sacraments.candidates(parish, year, Sacrament.COMMUNION).people();
        assertThat(people).extracting(Candidate::id, Candidate::state).containsExactlyInAnyOrder(tuple(ready, SacramentState.READY), tuple(toCheck, SacramentState.CHECK), tuple(unbaptised, SacramentState.CHECK));
        assertThat(people).filteredOn(p -> p.id().equals(unbaptised)).singleElement().satisfies(p -> assertThat(p.toCheck()).containsExactly("Baptême à recevoir d’abord"));

        secretary();
        assertThatThrownBy(() -> sacraments.admit(parish, new AdmissionInput(year, Sacrament.COMMUNION, List.of(ready), false))).isInstanceOf(AccessDeniedException.class);
        priest();
        assertThatThrownBy(() -> sacraments.admit(parish, new AdmissionInput(year, Sacrament.COMMUNION, List.of(toCheck), false))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("baptême à vérifier");
        sacraments.admit(parish, new AdmissionInput(year, Sacrament.COMMUNION, List.of(ready), false));
        sacraments.admit(parish, new AdmissionInput(year, Sacrament.COMMUNION, List.of(toCheck), true));
        sacraments.withdraw(parish, new WithdrawalInput(Sacrament.COMMUNION, toCheck));
        assertThatThrownBy(() -> sacraments.receive(parish, new ReceptionInput(Sacrament.COMMUNION, List.of(toCheck), today))).isInstanceOf(BusinessRuleException.class);

        // Baptisé avant sa communion : l'enfant devient prêt.
        sacraments.admit(parish, new AdmissionInput(year, Sacrament.BAPTISM, List.of(unbaptised), false));
        secretary();
        sacraments.receive(parish, new ReceptionInput(Sacrament.BAPTISM, List.of(unbaptised), today));
        assertThat(catechism.person(parish, unbaptised).baptism()).isEqualTo(Baptism.YES);
        assertThat(sacraments.candidates(parish, year, Sacrament.COMMUNION).people()).filteredOn(p -> p.id().equals(unbaptised)).singleElement().satisfies(p -> assertThat(p.state()).isEqualTo(SacramentState.READY));
        priest();
        assertThatThrownBy(() -> sacraments.withdraw(parish, new WithdrawalInput(Sacrament.BAPTISM, unbaptised))).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void theNextYearMovesEveryoneExceptThoseWhoRepeat() {
        var ama = catechism.addTeacher(parish, new TeacherInput("Ama Tossou", null, true, 0));
        var first = group(Path.COMMUNION, 1, null, ama);
        var third = group(Path.COMMUNION, 3, null);
        var confirmation = group(Path.CONFIRMATION, 1, null);
        var up = enrol(first, "Lawson", Baptism.YES);
        var repeats = enrol(first, "Mensah", Baptism.YES);
        var communion = enrol(third, "Koffi", Baptism.YES);
        var finished = enrol(confirmation, "Agbo", Baptism.YES);
        assertThat(catechism.nextYear(parish, year).groups()).filteredOn(g -> g.id().equals(third)).singleElement().satisfies(g -> assertThat(g.next()).isEqualTo("Confirmation"));

        catechism.openNextYear(parish, new NextYearInput(year, List.of(repeats)));
        catechism.openNextYear(parish, new NextYearInput(year, List.of()));

        var next = catechism.overview(parish, year + 1);
        assertThat(next.groups()).extracting(Group::name).containsExactly("Première communion, 1re année", "Première communion, 2e année", "Première communion, 3e année", "Confirmation");
        assertThat(next.groups().get(0).teachers()).extracting(TeacherName::id).containsExactly(ama);
        assertThat(next.people()).isEqualTo(3);
        assertThat(catechism.person(parish, up).steps()).extracting(Step::year, Step::path, Step::step, Step::result).containsExactly(tuple(year + 1, Path.COMMUNION, 2, null), tuple(year, Path.COMMUNION, 1, Result.PASSED));
        assertThat(catechism.person(parish, repeats).steps()).extracting(Step::step, Step::result).containsExactly(tuple(1, null), tuple(1, Result.REPEAT));
        assertThat(catechism.person(parish, communion).steps().get(0).path()).isEqualTo(Path.CONFIRMATION);
        assertThat(catechism.person(parish, finished).steps()).singleElement().satisfies(s -> assertThat(s.result()).isEqualTo(Result.PASSED));
        assertThat(catechism.nextYear(parish, year).moved()).isEqualTo(3);
    }

    @Test
    void theAgendaShowsTheMeetingWithoutAnyName() {
        jdbc.update("INSERT INTO catechism_year(paroisse_id,school_year,starts_on,ends_on) VALUES (?,?,?,?)", pid, year, today.minusDays(10), today.plusDays(60));
        enrol(group(Path.COMMUNION, 1, null), "Lawson", Baptism.YES);
        var items = agenda.agenda(parish, today, today.plusDays(13)).items().stream().filter(i -> i.source() == Source.CATECHISM).toList();
        assertThat(items).hasSize(2).allSatisfy(i -> assertThat(i.toString()).doesNotContain("Lawson").contains("Salle paroissiale"));
        assertThat(jdbc.queryForList("SELECT changes::text||details||coalesce(actor_name,'') FROM administrative_audit_event WHERE paroisse_public_id=? AND target_type='CATECHISM'", String.class, parish)).isNotEmpty().noneMatch(text -> text.contains("Lawson") || text.contains("Afi"));
    }

    @Test
    void theCatechismStaysClosedToOthers() {
        assertThatThrownBy(() -> catechism.overview(other, null)).isInstanceOf(AccessDeniedException.class);
        when(access.isGlobalUser()).thenReturn(true);
        assertThatThrownBy(() -> catechism.overview(parish, null)).isInstanceOf(AccessDeniedException.class);
        when(access.isGlobalUser()).thenReturn(false);
        jdbc.update("UPDATE paroisse SET catechism=false WHERE id=?", pid);
        entities.clear();
        assertThatThrownBy(() -> catechism.overview(parish, null)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> rollCalls.myGroups(parish)).isInstanceOf(ResourceNotFoundException.class);
    }
}
