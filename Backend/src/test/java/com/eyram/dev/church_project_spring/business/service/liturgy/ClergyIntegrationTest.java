package com.eyram.dev.church_project_spring.business.service.liturgy;

import static com.eyram.dev.church_project_spring.business.service.liturgy.ClergyModels.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.security.Permission;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyModels.*;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties={"app.admin-seed.enabled=false","app.tenant-catalog.backfill-on-startup=false","app.demande.unpaid-auto-cancel-enabled=false","app.demande.unpaid-reminder-enabled=false","app.demande.celebration-reminder-enabled=false","app.demande.celebration-auto-complete-enabled=false","saspay.poll-delay-ms=3600000"})
@EnabledIfEnvironmentVariable(named = "CI_POSTGRES_SMOKE", matches = "true")
@Transactional
@WithMockUser(authorities = {"schedule:read", "liturgy:manage"})
class ClergyIntegrationTest {
    @Autowired ClergyService service;
    @Autowired LiturgyService liturgy;
    @Autowired JdbcTemplate jdbc;
    @Autowired jakarta.persistence.EntityManager entities;
    @MockitoBean TenantAccessService access;
    final LocalDate today = LocalDate.now(ZoneId.of("Africa/Lome"));
    UUID parish, other;

    @BeforeEach void setup() {
        parish = UUID.randomUUID();
        other = UUID.randomUUID();
        for (var id : List.of(parish, other)) {
            jdbc.update("INSERT INTO paroisse(public_id,nom,adresse,doyenne_id,statut_tenant,is_active,liturgy_follow_up) SELECT ?,?,'Fictif',id,'ACTIVE',true,true FROM doyenne ORDER BY id LIMIT 1", id, "Clergé " + id);
        }
        doAnswer(call -> {
            if (!((Paroisse) call.getArgument(0)).getPublicId().equals(parish)) throw new AccessDeniedException("Autre paroisse");
            return null;
        }).when(access).checkParoisseAccess(any());
        when(access.hasPermission(Permission.LITURGY_MANAGE)).thenReturn(true);
    }

    UUID add(String name, Duty duty, LocalDate from, LocalDate to, UUID user) {
        return service.add(parish, new MemberInput(0L, name, duty, from, to, user));
    }

    Member member(UUID id) {
        return service.list(parish).members().stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow();
    }

    UUID account(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users(public_id,nom,prenom,username,password,role,is_global,is_active) VALUES (?,'Fictif','Jean',?,'x',?,false,true)", id, "pretre-" + id, role);
        jdbc.update("INSERT INTO paroisse_access(public_id,user_id,paroisse_id,role_paroisse,active) SELECT ?,u.id,p.id,'VICAIRE',true FROM users u,paroisse p WHERE u.public_id=? AND p.public_id=?", UUID.randomUUID(), id, parish);
        return id;
    }

    UUID mass(LocalDate date, UUID celebrant) {
        UUID id = liturgy.create(parish, new EventInput("Office", Kind.OTHER, date.atTime(9, 0), date.atTime(10, 0), "Église", 0L));
        liturgy.assign(parish, id, new AssignmentsInput(0L, List.of(new Assignment(celebrant, "CELEBRANT")), "Initial"));
        return id;
    }

    @Test void onlyOneCureAtATimeAndPriestsBecomeCelebrants() {
        UUID cure = add("Père Paul Fictif", Duty.CURE, today.minusYears(3), null, null);
        assertThatThrownBy(() -> add("Père Luc Fictif", Duty.CURE, today, null, null)).isInstanceOf(BusinessRuleException.class).hasMessageContaining("Paul");
        assertThat(member(cure).participantId()).isNotNull();
        assertThat(member(add("Marc Fictif", Duty.DIACRE, today, null, null)).participantId()).isNull();
        UUID known = liturgy.participant(parish, new ParticipantInput("P. Koffi André", ParticipantKind.PRIEST, null));
        assertThat(member(add("Père André Koffi", Duty.VICAIRE, today, null, null)).participantId()).isEqualTo(known);
    }

    @Test void aNominationFreesLaterMassesAndWelcomesTheSuccessor() {
        UUID cure = add("Père Paul Fictif", Duty.CURE, today.minusYears(3), null, null);
        UUID celebrant = member(cure).participantId();
        UUID before = mass(today.plusDays(5), celebrant), after = mass(today.plusDays(12), celebrant);
        var result = service.depart(parish, cure, new DepartureInput(0L, today.plusDays(8), "Père Luc Fictif"));
        assertThat(result.massesToReassign()).isEqualTo(1);
        assertThat(answer(before)).isEqualTo("PENDING");
        assertThat(answer(after)).isEqualTo("UNAVAILABLE");
        assertThat(service.list(parish).members()).filteredOn(m -> m.duty() == Duty.CURE).extracting(Member::startedOn)
                .containsExactlyInAnyOrder(today.minusYears(3), today.plusDays(9));
        assertThatThrownBy(() -> mass(today.plusDays(13), celebrant)).isInstanceOf(BusinessRuleException.class).hasMessageContaining("quitté");
        assertThatThrownBy(() -> service.depart(parish, cure, new DepartureInput(0L, today, null))).isInstanceOf(BusinessRuleException.class);
    }

    String answer(UUID event) {
        return jdbc.queryForObject("SELECT answer FROM liturgy_assignment WHERE event_id=?", String.class, event);
    }

    @Test void onlyAnAccountManagerClosesTheAccount() {
        UUID user = account("VICAIRE");
        assertThat(service.list(parish).suggestions()).singleElement().satisfies(s -> assertThat(s.userId()).isEqualTo(user));
        UUID vicar = add("Père Jean Fictif", Duty.VICAIRE, today.minusYears(1), null, user);
        assertThat(service.list(parish).suggestions()).isEmpty();
        var kept = service.depart(parish, vicar, new DepartureInput(0L, today.plusDays(8), null));
        assertThat(kept.accountClosed()).isFalse();
        assertThat(kept.accountRemains()).isTrue();
        assertThat(end(user)).isNull();
        when(access.hasPermission(Permission.USER_MANAGE)).thenReturn(true);
        assertThat(service.depart(parish, vicar, new DepartureInput(1L, today.plusDays(9), null)).accountClosed()).isTrue();
        assertThat(end(user)).isEqualTo(today.plusDays(9));
        service.update(parish, vicar, new MemberInput(2L, "Père Jean Fictif", Duty.VICAIRE, today.minusYears(1), null, user));
        assertThat(end(user)).isNull();
    }

    LocalDate end(UUID user) {
        entities.flush();
        return jdbc.queryForObject("SELECT stage_fin FROM users WHERE public_id=?", LocalDate.class, user);
    }

    @Test void theFaithfulSeeOnlyCurrentNamesAndOnlyIfTheParishAgrees() {
        add("Père Paul Fictif", Duty.CURE, today.minusYears(3), today.minusDays(1), null);
        add("Marc Fictif", Duty.DIACRE, null, null, null);
        add("Père Luc Fictif", Duty.CURE, today, null, null);
        assertThat(service.publicList(parish)).containsExactly(new PublicMember("Père Luc Fictif", Duty.CURE), new PublicMember("Marc Fictif", Duty.DIACRE));
        service.visibility(parish, false);
        assertThat(service.publicList(parish)).isEmpty();
        service.visibility(parish, true);
        jdbc.update("UPDATE paroisse SET statut_tenant='SUSPENDUE',is_active=false WHERE public_id=?", parish);
        assertThat(service.publicList(parish)).isEmpty();
    }

    @Test void anotherParishStaysOutOfReach() {
        assertThatThrownBy(() -> service.list(other)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.add(other, new MemberInput(0L, "Père X", Duty.CURE, null, null, null))).isInstanceOf(AccessDeniedException.class);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO clergy_member(public_id,paroisse_id,name,duty) SELECT ?,id,'Autre','CURE' FROM paroisse WHERE public_id=?", id, other);
        assertThatThrownBy(() -> service.remove(parish, id)).isInstanceOf(com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException.class);
    }

    @Test @WithMockUser(authorities = "schedule:read") void readersCannotChangeTheClergy() {
        assertThatThrownBy(() -> add("Père X", Duty.CURE, null, null, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.visibility(parish, false)).isInstanceOf(AccessDeniedException.class);
    }

    @Test void aClosedParishShowsNothingAndKeepsItsData() {
        add("Père Paul Fictif", Duty.CURE, today.minusYears(3), null, null);
        open(false);
        assertThat(service.publicList(parish)).isEmpty();
        assertThatThrownBy(() -> service.list(parish)).isInstanceOf(ResourceNotFoundException.class).hasMessageContaining("pas encore ouverte");
        assertThatThrownBy(() -> add("Marc Fictif", Duty.DIACRE, null, null, null)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.visibility(parish, true)).isInstanceOf(ResourceNotFoundException.class);
        open(true);
        assertThat(service.list(parish).members()).hasSize(1);
    }

    void open(boolean open) {
        entities.flush();
        entities.clear();
        jdbc.update("UPDATE paroisse SET liturgy_follow_up=? WHERE public_id=?", open, parish);
    }
}
