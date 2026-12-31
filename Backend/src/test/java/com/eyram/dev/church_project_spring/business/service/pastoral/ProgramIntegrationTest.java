package com.eyram.dev.church_project_spring.business.service.pastoral;

import static com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.*;
import static com.eyram.dev.church_project_spring.business.service.pastoral.ProgramModels.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.security.Permission;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.eyram.dev.church_project_spring.shared.TenantContext;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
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
class ProgramIntegrationTest {
    @Autowired ProgramService programs;
    @Autowired ProgramLeaderService leaders;
    @Autowired AgendaService agenda;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager entities;
    @MockitoBean TenantAccessService access;
    UUID parish, other;
    long pid, otherPid;
    final LocalDate today = LocalDate.now(ZoneId.of("Africa/Lome")), start = today.minusDays(120), end = today.plusDays(200);
    final LocalDate thursday = today.plusDays(30).with(TemporalAdjusters.next(DayOfWeek.THURSDAY));

    @BeforeEach
    void setup() {
        parish = UUID.randomUUID();
        other = UUID.randomUUID();
        pid = parish(parish);
        otherPid = parish(other);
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
        return jdbc.queryForObject("INSERT INTO paroisse(public_id,nom,adresse,doyenne_id,statut_tenant,is_active,parish_life) SELECT ?,?,'Fictif',id,'ACTIVE',true,true FROM doyenne ORDER BY id LIMIT 1 RETURNING id", Long.class, id, "Programmes " + id);
    }

    void user(String... authorities) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("test", null, Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList()));
        for (var permission : Permission.values()) when(access.hasPermission(permission)).thenReturn(Arrays.asList(authorities).contains(permission.authority()));
    }

    void priest() { user("pastoral:read", "pastoral:manage", "pastoral:contacts", "agenda:read", "program:validate"); }

    void secretary() { user("pastoral:read", "pastoral:manage", "pastoral:contacts", "agenda:read"); }

    UUID year() { return programs.saveYear(parish, null, new YearInput("Année fictive", start, end, null, 0)); }

    UUID group(String name, StructureKind kind) { return programs.addGroup(parish, new GroupInput(name, kind, "Ama Fictive", "90000001", true, 0)); }

    LineInput weekly(String title, int hour, String place) { return new LineInput(title, Frequency.WEEKLY, null, null, DayOfWeek.THURSDAY, LocalTime.of(hour, 0), 60, place, 0); }

    LineInput once(String title, LocalDate date, String place) { return new LineInput(title, Frequency.ONCE, date, null, null, LocalTime.of(18, 0), 60, place, 0); }

    Line line(UUID group, UUID year, String title) { return programs.program(parish, group, year).lines().stream().filter(l -> l.title().equals(title)).findFirst().orElseThrow(); }

    @Test
    void groupsKeepOneLeaderAndEveryChoirIsAGroup() {
        jdbc.update("INSERT INTO chorale(public_id,nom,is_active,paroisse_id) VALUES (?,'Chorale déjà connue',true,?)", UUID.randomUUID(), pid);
        var id = group("Groupe de prière", StructureKind.PRAYER_GROUP);
        var choir = group("Chorale nouvelle", StructureKind.CHOIR);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM chorale WHERE paroisse_id=?", Long.class, pid)).isEqualTo(2);
        var groups = programs.groups(parish);
        assertThat(groups).extracting(Group::name).containsExactlyInAnyOrder("Chorale déjà connue", "Groupe de prière", "Chorale nouvelle");
        assertThat(programs.groups(parish)).hasSize(3);
        var before = groups.stream().filter(g -> g.id().equals(id)).findFirst().orElseThrow();
        assertThat(before.leader()).isEqualTo("Ama Fictive");
        programs.updateGroup(parish, id, new GroupInput("Groupe de prière", StructureKind.PRAYER_GROUP, "Koffi Fictif", "90000002", true, before.version()));
        var after = programs.groups(parish).stream().filter(g -> g.id().equals(id)).findFirst().orElseThrow();
        assertThat(after.leader()).isEqualTo("Koffi Fictif");
        assertThat(after.phone()).isEqualTo("90000002");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pastoral_mandate WHERE structure_id=?", Long.class, id)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM liturgy_participant WHERE paroisse_id=? AND name='Ama Fictive'", Long.class, pid)).isEqualTo(1);
        assertThatThrownBy(() -> group("groupe de PRIÈRE", StructureKind.ASSOCIATION)).isInstanceOf(BusinessRuleException.class).hasMessageContaining("existe déjà");
        assertThatThrownBy(() -> programs.updateGroup(parish, id, new GroupInput("X", StructureKind.PRAYER_GROUP, null, null, true, 0))).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> programs.updateGroup(parish, choir, new GroupInput("X", StructureKind.OTHER, null, null, true, 0))).isInstanceOf(BusinessRuleException.class);
        user("pastoral:read");
        assertThat(programs.groups(parish)).allMatch(g -> g.phone() == null);
        assertThatThrownBy(() -> group("Refusé", StructureKind.OTHER)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void aProgramIsSubmittedCheckedThenValidated() {
        var year = year();
        var first = group("Groupe un", StructureKind.PRAYER_GROUP);
        var second = group("Groupe deux", StructureKind.MOVEMENT);
        assertThat(programs.addLines(parish, first, year, List.of(weekly("Prière", 18, "Chapelle")))).allMatch(l -> l.state() == State.CONFIRMED);
        secretary();
        programs.addLines(parish, second, year, List.of(weekly("Rencontre", 18, "à la chapelle"), once("Sortie", thursday, "Ailleurs"), new LineInput("Fête", Frequency.ONCE, null, null, null, null, null, "Ailleurs", 0)));
        assertThat(programs.program(parish, second, year).status()).isEqualTo(ProgramStatus.OPEN);
        programs.submit(parish, second, year);
        var blocked = line(second, year, "Rencontre");
        assertThat(blocked.conflict().with()).isEqualTo("Groupe un");
        assertThat(blocked.conflict().freePlace()).isEqualTo("Église");
        assertThat(blocked.conflict().others()).isPositive();
        var free = line(second, year, "Sortie");
        assertThat(free.conflict()).isNull();
        var summary = programs.programs(parish, year).programs().stream().filter(p -> second.equals(p.groupId())).findFirst().orElseThrow();
        assertThat(summary.waiting()).isEqualTo(2);
        assertThat(summary.toCheck()).isEqualTo(1);
        assertThatThrownBy(() -> programs.validate(parish, second, year, new ValidationInput(List.of(new LineVersion(free.id(), free.version())), false))).isInstanceOf(AccessDeniedException.class);
        priest();
        programs.validate(parish, second, year, new ValidationInput(List.of(new LineVersion(free.id(), free.version())), false));
        assertThat(programs.program(parish, second, year).status()).isEqualTo(ProgramStatus.SUBMITTED);
        assertThatThrownBy(() -> programs.validate(parish, second, year, new ValidationInput(List.of(new LineVersion(free.id(), free.version())), false))).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> programs.validate(parish, second, year, new ValidationInput(List.of(new LineVersion(blocked.id(), blocked.version())), false))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("déjà pris");
        programs.validate(parish, second, year, new ValidationInput(List.of(new LineVersion(blocked.id(), blocked.version())), true));
        // Une activité sans date n'empêche pas de valider le reste.
        assertThat(programs.program(parish, second, year).status()).isEqualTo(ProgramStatus.VALIDATED);
        secretary();
        var confirmed = line(second, year, "Sortie");
        assertThatThrownBy(() -> programs.updateLine(parish, second, year, confirmed.id(), once("Sortie", thursday.plusDays(1), "Ailleurs"))).isInstanceOf(AccessDeniedException.class);
        programs.addLines(parish, second, year, List.of(once("Ajout", thursday.plusDays(2), "Salle paroissiale")));
        assertThat(programs.program(parish, second, year).status()).isEqualTo(ProgramStatus.SUBMITTED);
    }

    @Test
    void theMassKeepsTheChurchAndDatesStayInTheYear() {
        var year = year();
        jdbc.update("INSERT INTO horaire(public_id,jour_semaine,heure_celebration,libelle,is_active,paroisse_id,nature_honoraire) VALUES (?,'JEUDI','18:00','Messe du soir',true,?,'NORMALE')", UUID.randomUUID(), pid);
        var id = group("Groupe", StructureKind.ASSOCIATION);
        var saved = programs.addLines(parish, id, year, List.of(once("Veillée", thursday, "Église"))).get(0);
        assertThat(saved.state()).isEqualTo(State.DRAFT);
        assertThat(saved.conflict().with()).isEqualTo("la messe");
        assertThat(saved.conflict().freePlace()).isEqualTo("Chapelle");
        assertThatThrownBy(() -> programs.addLines(parish, id, year, List.of(once("Trop tard", end.plusDays(1), "Église")))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("dans l’année");
        assertThatThrownBy(() -> programs.addLines(parish, id, null, List.of(once("Sans année", end.plusDays(1), "Église")))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("Créez d’abord");
        assertThatThrownBy(() -> programs.saveYear(parish, null, new YearInput("Double", end, end.plusDays(30), null, 0))).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> programs.saveYear(parish, year, new YearInput("Courte", start, start.plusDays(10), null, 0))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("sortiraient");
    }

    @Test
    void theLeaderSeesAndChangesOnlyTheirOwnProgram() {
        var year = year();
        var mine = group("Mon groupe", StructureKind.PRAYER_GROUP);
        var theirs = group("Autre groupe", StructureKind.MOVEMENT);
        programs.addLines(parish, theirs, year, List.of(weekly("Réunion privée", 18, "Chapelle")));
        var confirmed = programs.addLines(parish, mine, year, List.of(weekly("Déjà validée", 10, "Chapelle"))).get(0);
        var foreign = line(theirs, year, "Réunion privée");
        var link = programs.link(parish, mine, year, false).token();
        assertThat(programs.link(parish, mine, year, false).token()).isEqualTo(link);
        SecurityContextHolder.clearContext();
        leaders.add(link, List.of(once("Récollection", thursday, "Salle paroissiale")));
        var seen = leaders.program(link);
        assertThat(seen.lines()).extracting(Line::title).containsExactlyInAnyOrder("Déjà validée", "Récollection");
        var own = seen.lines().stream().filter(l -> l.title().equals("Récollection")).findFirst().orElseThrow();
        assertThatThrownBy(() -> leaders.update(link, own.id(), new LineInput("Ancienne page", Frequency.ONCE, thursday, null, null, null, null, "Chapelle", own.version() + 1))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("Rechargez");
        leaders.update(link, own.id(), new LineInput("Récollection de carême", Frequency.ONCE, thursday, null, null, LocalTime.of(18, 0), 60, "Chapelle", own.version()));
        assertThatThrownBy(() -> leaders.update(link, confirmed.id(), once("Changée", thursday, "Chapelle"))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("déjà validé");
        assertThatThrownBy(() -> leaders.remove(link, foreign.id())).isInstanceOf(ResourceNotFoundException.class);
        leaders.submit(link);
        assertThat(leaders.program(link).status()).isEqualTo(ProgramStatus.SUBMITTED);
        assertThat(jdbc.queryForObject("SELECT submitted_by FROM pastoral_program WHERE structure_id=?", String.class, mine)).isEqualTo("Ama Fictive");
        priest();
        var waiting = line(mine, year, "Récollection de carême");
        // Le programme voisin tient la chapelle ce jour-là à la même heure.
        assertThat(waiting.conflict()).isNotNull();
        programs.sendBack(parish, mine, year, waiting.id(), new ReturnInput(waiting.version(), "Choisissez une autre salle."));
        SecurityContextHolder.clearContext();
        assertThat(leaders.program(link).lines()).anyMatch(l -> "Choisissez une autre salle.".equals(l.note()));
        leaders.remove(link, waiting.id());
        for (var wrong : List.of("", "abc", link.substring(1), link.substring(0, link.length() - 2) + (link.endsWith("AA") ? "BB" : "AA"))) {
            assertThatThrownBy(() -> leaders.program(wrong)).isInstanceOf(ResourceNotFoundException.class);
        }
        priest();
        var renewed = programs.link(parish, mine, year, true).token();
        assertThatThrownBy(() -> leaders.program(link)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(leaders.program(renewed).name()).isEqualTo("Mon groupe");
        jdbc.update("UPDATE paroisse SET parish_life=false WHERE id=?", pid);
        assertThatThrownBy(() -> leaders.program(renewed)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void theAgendaShowsMassesAndActivitiesAndAMovedDateStaysReadable() {
        var year = year();
        jdbc.update("INSERT INTO horaire(public_id,jour_semaine,heure_celebration,libelle,is_active,paroisse_id,nature_honoraire) VALUES (?,'JEUDI','06:00','Messe du matin',true,?,'NORMALE')", UUID.randomUUID(), pid);
        var id = group("Groupe", StructureKind.PRAYER_GROUP);
        var meeting = programs.addLines(parish, id, year, List.of(weekly("Prière", 18, "Chapelle"))).get(0);
        var retreat = programs.addLines(parish, id, year, List.of(new LineInput("Retraite", Frequency.ONCE, thursday, thursday.plusDays(2), null, null, null, "Ailleurs", 0))).get(0);
        secretary();
        programs.addLines(parish, id, year, List.of(once("Pas encore validée", thursday, "Ailleurs")));
        var items = agenda.agenda(parish, thursday, thursday.plusDays(6)).items();
        assertThat(items).extracting(AgendaItem::title).containsExactly("Messe du matin", "Prière", "Retraite", "Retraite", "Retraite");
        assertThat(items.get(3).day()).isEqualTo(2);
        assertThat(items.get(3).days()).isEqualTo(3);
        agenda.note(parish, meeting.id(), thursday, new OutcomeInput(Outcome.MOVED, thursday.plusDays(1), LocalTime.of(17, 0)));
        agenda.note(parish, retreat.id(), thursday.plusDays(1), new OutcomeInput(Outcome.CANCELLED, null, null));
        items = agenda.agenda(parish, thursday, thursday.plusDays(6)).items();
        assertThat(items.stream().filter(i -> i.title().equals("Prière"))).hasSize(2).anyMatch(i -> thursday.equals(i.movedFrom()) && i.time().equals(LocalTime.of(17, 0))).anyMatch(i -> i.outcome() == Outcome.MOVED);
        assertThat(items.stream().filter(i -> i.title().equals("Retraite"))).allMatch(i -> i.outcome() == Outcome.CANCELLED);
        // La salle libérée se propose de nouveau.
        priest();
        var other = group("Autre", StructureKind.MOVEMENT);
        assertThat(programs.addLines(parish, other, year, List.of(once("Prend la place", thursday, "Chapelle"))).get(0).state()).isEqualTo(State.CONFIRMED);
        agenda.note(parish, meeting.id(), thursday, new OutcomeInput(null, null, null));
        assertThat(agenda.agenda(parish, thursday, thursday).items()).noneMatch(i -> i.outcome() == Outcome.MOVED);
        assertThatThrownBy(() -> agenda.note(parish, meeting.id(), thursday.plusDays(1), new OutcomeInput(Outcome.CANCELLED, null, null))).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> agenda.note(parish, meeting.id(), thursday, new OutcomeInput(Outcome.HELD, null, null))).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> agenda.agenda(parish, thursday, thursday.plusDays(80))).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void theReportCountsWhatHappenedAndAsksOnlyAboutSingleEvents() {
        var year = year();
        var id = group("Groupe", StructureKind.PRAYER_GROUP);
        var meeting = programs.addLines(parish, id, year, List.of(weekly("Prière", 18, "Chapelle"))).get(0);
        var day = today.minusDays(20);
        var party = programs.addLines(parish, id, year, List.of(once("Kermesse", day, "Ailleurs"))).get(0);
        programs.addLines(parish, id, year, List.of(once("À venir", today.plusDays(5), "Ailleurs")));
        var past = today.minusDays(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.THURSDAY));
        agenda.note(parish, meeting.id(), past, new OutcomeInput(Outcome.CANCELLED, null, null));
        agenda.note(parish, meeting.id(), past.minusWeeks(1), new OutcomeInput(Outcome.MOVED, past.minusWeeks(1).plusDays(1), null));
        var report = agenda.report(parish, past.minusWeeks(3), today.plusDays(60));
        var row = report.groups().stream().filter(g -> id.equals(g.groupId())).findFirst().orElseThrow();
        assertThat(List.of(row.planned(), row.held(), row.moved(), row.cancelled(), row.toConfirm())).isEqualTo(day.isBefore(past.minusWeeks(3)) ? List.of(4, 2, 1, 1, 0) : List.of(5, 2, 1, 1, 1));
        agenda.note(parish, party.id(), day, new OutcomeInput(Outcome.HELD, null, null));
        assertThat(agenda.report(parish, day, today).toConfirm()).isEmpty();
    }

    @Test
    void aClosedParishAndANeighbourSeeNothing() {
        assertThatThrownBy(() -> programs.groups(other)).isInstanceOf(AccessDeniedException.class);
        var year = year();
        var foreign = UUID.randomUUID();
        jdbc.update("INSERT INTO pastoral_structure(public_id,paroisse_id,name,kind) VALUES (?,?,'Ailleurs','MOVEMENT')", foreign, otherPid);
        assertThatThrownBy(() -> programs.program(parish, foreign, year)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> programs.addLines(parish, foreign, year, List.of(once("Intrus", thursday, "Ailleurs")))).isInstanceOf(ResourceNotFoundException.class);
        jdbc.update("UPDATE paroisse SET parish_life=false WHERE id=?", pid);
        entities.clear();
        assertThatThrownBy(() -> programs.groups(parish)).isInstanceOf(ResourceNotFoundException.class).hasMessageContaining("pas encore ouverte");
        assertThatThrownBy(() -> agenda.agenda(parish, today, today)).isInstanceOf(ResourceNotFoundException.class);
    }
}
