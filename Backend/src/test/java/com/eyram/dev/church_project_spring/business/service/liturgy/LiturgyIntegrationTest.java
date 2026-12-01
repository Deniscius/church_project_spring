package com.eyram.dev.church_project_spring.business.service.liturgy;

import static com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyModels.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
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
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties={"app.admin-seed.enabled=false","app.tenant-catalog.backfill-on-startup=false","app.demande.unpaid-auto-cancel-enabled=false","app.demande.unpaid-reminder-enabled=false","app.demande.celebration-reminder-enabled=false","app.demande.celebration-auto-complete-enabled=false","saspay.poll-delay-ms=3600000"})
@EnabledIfEnvironmentVariable(named="CI_POSTGRES_SMOKE",matches="true")
@Transactional
@WithMockUser(authorities={"schedule:read","schedule:manage"})
class LiturgyIntegrationTest {
    @Autowired LiturgyService service;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean TenantAccessService access;
    UUID parish,other;
    long pid,otherPid;
    final LocalDate day=LocalDate.of(2027,3,27);
    @BeforeEach void setup(){
        parish=UUID.randomUUID();other=UUID.randomUUID();pid=parish(parish);otherPid=parish(other);
        doAnswer(invocation->{Paroisse p=invocation.getArgument(0);if(!p.getPublicId().equals(parish))throw new AccessDeniedException("Autre paroisse");return null;}).when(access).checkParoisseAccess(any());
        doAnswer(invocation->{Paroisse p=invocation.getArgument(0);if(!p.getPublicId().equals(parish))throw new AccessDeniedException("Autre paroisse");return null;}).when(access).checkCatalogWriteAccess(any());
    }
    @AfterEach void clear(){TenantContext.clear();}
    long parish(UUID id){return jdbc.queryForObject("INSERT INTO paroisse(public_id,nom,adresse,doyenne_id,statut_tenant,is_active) SELECT ?,?,'Fictif',id,'ACTIVE',true FROM doyenne ORDER BY id LIMIT 1 RETURNING id",Long.class,id,"Planning "+id);}
    EventInput input(int hour,long version){return new EventInput("Veillée",Kind.MASS,day.atTime(hour,0),day.atTime(hour+1,0),"Église",version);}
    UUID priest(){return service.participant(parish,new ParticipantInput("Prêtre fictif",ParticipantKind.PRIEST,null));}
    UUID event(int hour){return service.create(parish,input(hour,0));}
    Snapshot read(){return service.snapshot(parish,day,day);}
    @Test void publishesMassWithEightReadersAndRetainsReplacementHistory(){
        UUID event=event(20),priest=priest();var links=new ArrayList<Assignment>();links.add(new Assignment(priest,"CELEBRANT"));
        for(int i=0;i<8;i++)links.add(new Assignment(service.participant(parish,new ParticipantInput("Lecteur "+i,ParticipantKind.PERSON,null)),"FIRST_READING"));
        service.assign(parish,event,new AssignmentsInput(0L,links,"Équipe initiale"));
        service.transition(parish,event,new Transition(1L,Status.PUBLISHED));
        assertThat(read().events().get(0).assignments()).hasSize(9);
        assertThatThrownBy(()->service.assign(parish,event,new AssignmentsInput(2L,List.of(),"Modification publiée"))).isInstanceOf(BusinessRuleException.class);
        service.transition(parish,event,new Transition(2L,Status.DRAFT));
        UUID replacement=priest();links.set(0,new Assignment(replacement,"CELEBRANT"));
        service.assign(parish,event,new AssignmentsInput(3L,links,"Remplacement"));
        assertThat(service.history(parish,event)).hasSize(2);
        var prior=service.history(parish,event).get(0);
        assertThat(prior.get("before").toString()).contains(priest.toString());
        assertThat(prior.get("after").toString()).contains(replacement.toString());
    }
    @Test void rejectsAbsencesOverlapAndStaleVersionButAllowsConsecutiveMasses(){
        UUID priest=priest(),one=event(6),two=event(6),three=event(7);
        service.assign(parish,one,new AssignmentsInput(0L,List.of(new Assignment(priest,"CELEBRANT")),"Initial"));
        assertThatThrownBy(()->service.assign(parish,two,new AssignmentsInput(0L,List.of(new Assignment(priest,"CELEBRANT")),"Conflit"))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("déjà affecté");
        service.assign(parish,three,new AssignmentsInput(0L,List.of(new Assignment(priest,"CELEBRANT")),"Messe suivante"));
        assertThatThrownBy(()->service.update(parish,one,input(10,0))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("changé");
        assertThatThrownBy(()->service.absence(parish,new AbsenceInput(priest,day.atTime(6,0),day.atTime(7,0)))).isInstanceOf(BusinessRuleException.class);
        service.absence(parish,new AbsenceInput(priest,day.atTime(10,0),day.atTime(11,0)));
        UUID absentEvent=event(10);
        assertThatThrownBy(()->service.assign(parish,absentEvent,new AssignmentsInput(0L,List.of(new Assignment(priest,"CELEBRANT")),"Absent"))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("absent");
    }
    @Test void refusesWrongParishObjectsAndCrossTenantForeignKeys(){
        assertThatThrownBy(()->service.snapshot(other,day,day)).isInstanceOf(AccessDeniedException.class);
        UUID foreign=UUID.randomUUID();jdbc.update("INSERT INTO liturgy_participant(public_id,paroisse_id,name,kind) VALUES (?,?,'Autre','PERSON')",foreign,otherPid);
        UUID event=event(9);
        assertThatThrownBy(()->service.assign(parish,event,new AssignmentsInput(0L,List.of(new Assignment(foreign,"FIRST_READING")),"Test"))).isInstanceOf(BusinessRuleException.class);
    }
    @Test void publicationAndCancelledArchivesHaveExplicitRules(){
        UUID event=event(9);
        assertThatThrownBy(()->service.transition(parish,event,new Transition(0L,Status.PUBLISHED))).isInstanceOf(BusinessRuleException.class);
        service.transition(parish,event,new Transition(0L,Status.CANCELLED));
        assertThatThrownBy(()->service.transition(parish,event,new Transition(1L,Status.DRAFT))).isInstanceOf(BusinessRuleException.class);
        var passion=service.create(parish,new EventInput("Passion",Kind.PASSION,day.atTime(15,0),day.atTime(16,0),"Église",0L));
        service.transition(parish,passion,new Transition(0L,Status.PUBLISHED));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM demande WHERE code_suivie='Passion'",Long.class)).isZero();
    }
    @Test @WithMockUser(authorities="schedule:read") void readOnlyCannotMutate(){
        assertThat(read().events()).isEmpty();
        assertThatThrownBy(()->event(9)).isInstanceOf(AccessDeniedException.class);
    }
    @Test void rowLevelSecurityHidesDataWithoutTenantAndRestrictsItToOwnParish(){
        priest();jdbc.update("INSERT INTO liturgy_participant(public_id,paroisse_id,name,kind) VALUES (?,?,'Other','PERSON')",UUID.randomUUID(),otherPid);
        jdbc.execute("CREATE ROLE church_liturgy_test_runtime NOLOGIN NOBYPASSRLS");
        jdbc.execute("GRANT USAGE ON SCHEMA public TO church_liturgy_test_runtime");
        jdbc.execute("GRANT SELECT ON liturgy_participant,liturgy_event,liturgy_assignment,liturgy_role,liturgy_absence,liturgy_revision TO church_liturgy_test_runtime");
        jdbc.execute("SET LOCAL ROLE church_liturgy_test_runtime");
        try {
            jdbc.queryForObject("SELECT set_config('app.tenant_id','',true),set_config('app.platform_access','false',true)",(r,n)->r.getString(1));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM liturgy_participant",Long.class)).isZero();
            jdbc.queryForObject("SELECT set_config('app.tenant_id',?,true)",String.class,Long.toString(pid));
            assertThat(jdbc.queryForObject("SELECT count(*) FROM liturgy_participant",Long.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM liturgy_participant WHERE paroisse_id=?",Long.class,otherPid)).isZero();
        } finally {jdbc.execute("RESET ROLE");}
    }
    @Test void databaseRejectsCrossParishAssignmentAndHistoryTampering(){
        UUID priest=priest(),event=event(9),foreign=UUID.randomUUID();
        jdbc.update("INSERT INTO liturgy_participant(public_id,paroisse_id,name,kind) VALUES (?,?,'Other','PERSON')",foreign,otherPid);
        service.assign(parish,event,new AssignmentsInput(0L,List.of(new Assignment(priest,"CELEBRANT")),"Initial"));
        jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection->{
            var point=connection.setSavepoint();
            assertThatThrownBy(()->jdbc.update("INSERT INTO liturgy_assignment(event_id,paroisse_id,participant_id,role_code) VALUES (?,?,?,'FIRST_READING')",event,pid,foreign)).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
            connection.rollback(point);connection.releaseSavepoint(point);
            point=connection.setSavepoint();
            assertThatThrownBy(()->jdbc.update("UPDATE liturgy_revision SET reason='changed' WHERE event_id=?",event)).isInstanceOf(org.springframework.dao.DataAccessException.class);
            connection.rollback(point);connection.releaseSavepoint(point);return null;
        });
        assertThat(service.history(parish,event).get(0).get("reason")).isEqualTo("Initial");
    }
    @Test void periodIncludesEventsStartedBeforeTheMonth(){
        service.create(parish,new EventInput("Office de nuit",Kind.OTHER,day.minusDays(1).atTime(23,30),day.atTime(1,0),"Église",0L));
        assertThat(read().events()).hasSize(1);
    }
}
