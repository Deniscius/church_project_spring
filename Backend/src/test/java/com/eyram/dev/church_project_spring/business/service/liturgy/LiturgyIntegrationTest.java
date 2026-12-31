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
@WithMockUser(authorities={"schedule:read","schedule:manage","liturgy:manage"})
class LiturgyIntegrationTest {
    @Autowired LiturgyService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.eyram.dev.church_project_spring.business.service.HoraireService schedules;
    @MockitoBean TenantAccessService access;
    UUID parish,other;
    long pid,otherPid;
    final LocalDate day=LocalDate.of(2027,3,27);
    @BeforeEach void setup(){
        parish=UUID.randomUUID();other=UUID.randomUUID();pid=parish(parish);otherPid=parish(other);
        doAnswer(invocation->{Paroisse p=invocation.getArgument(0);if(!p.getPublicId().equals(parish))throw new AccessDeniedException("Autre paroisse");return null;}).when(access).checkParoisseAccess(any());
        doAnswer(invocation->{Paroisse p=invocation.getArgument(0);if(!p.getPublicId().equals(parish))throw new AccessDeniedException("Autre paroisse");return null;}).when(access).checkCatalogWriteAccess(any());
        when(access.hasPermission(com.eyram.dev.church_project_spring.business.security.Permission.LITURGY_VALIDATE)).thenReturn(true);
        when(access.hasPermission(com.eyram.dev.church_project_spring.business.security.Permission.LITURGY_MANAGE)).thenReturn(true);
        jdbc.update("UPDATE paroisse SET liturgy_follow_up=true WHERE public_id=?",parish);
    }
    @AfterEach void clear(){TenantContext.clear();}
    long parish(UUID id){return jdbc.queryForObject("INSERT INTO paroisse(public_id,nom,adresse,doyenne_id,statut_tenant,is_active) SELECT ?,?,'Fictif',id,'ACTIVE',true FROM doyenne ORDER BY id LIMIT 1 RETURNING id",Long.class,id,"Planning "+id);}
    EventInput input(int hour,long version){return new EventInput("Veillée",Kind.MASS,day.atTime(hour,0),day.atTime(hour+1,0),"Église",version);}
    UUID priest(){return service.participant(parish,new ParticipantInput("Prêtre fictif",ParticipantKind.PRIEST,null));}
    UUID event(int hour){
        if(jdbc.queryForObject("SELECT count(*) FROM horaire WHERE paroisse_id=? AND date_specifique=? AND heure_celebration=?",Long.class,pid,day,day.atTime(hour,0).toLocalTime())==0)
            jdbc.update("INSERT INTO horaire(public_id,jour_semaine,heure_celebration,libelle,is_active,paroisse_id,date_specifique,nature_honoraire) VALUES (?,'SAMEDI',?,'Veillée',true,?,?,'NORMALE')",UUID.randomUUID(),day.atTime(hour,0).toLocalTime(),pid,day);
        return service.create(parish,input(hour,0));
    }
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
        UUID priest=priest(),one=event(6),two=service.create(parish,new EventInput("Autre office",Kind.OTHER,day.atTime(6,0),day.atTime(7,0),"Chapelle",0L)),three=event(7);
        service.assign(parish,one,new AssignmentsInput(0L,List.of(new Assignment(priest,"CELEBRANT")),"Initial"));
        assertThatThrownBy(()->service.assign(parish,two,new AssignmentsInput(0L,List.of(new Assignment(priest,"CELEBRANT")),"Conflit"))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("déjà affecté");
        service.assign(parish,three,new AssignmentsInput(0L,List.of(new Assignment(priest,"CELEBRANT")),"Messe suivante"));
        assertThatThrownBy(()->service.update(parish,one,input(10,0))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("changé");
        service.absence(parish,new AbsenceInput(priest,day.atTime(6,0),day.atTime(7,0)));
        assertThat(planned(one).follow()).singleElement().satisfies(f->assertThat(f.answer()).isEqualTo(Answer.UNAVAILABLE));
        assertThat(planned(three).follow()).singleElement().satisfies(f->assertThat(f.answer()).isEqualTo(Answer.PENDING));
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
        assertThatThrownBy(()->service.transition(parish,event,new Transition(0L,Status.CANCELLED))).isInstanceOf(BusinessRuleException.class);
        UUID cancelled=service.create(parish,new EventInput("Office",Kind.OTHER,day.atTime(11,0),day.atTime(12,0),"Chapelle",0L));
        service.transition(parish,cancelled,new Transition(0L,Status.CANCELLED));
        assertThatThrownBy(()->service.transition(parish,cancelled,new Transition(1L,Status.DRAFT))).isInstanceOf(BusinessRuleException.class);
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
        jdbc.execute("GRANT SELECT ON liturgy_participant,liturgy_event,liturgy_assignment,liturgy_role,liturgy_absence,liturgy_revision,liturgy_group_member,clergy_member TO church_liturgy_test_runtime");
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
    com.eyram.dev.church_project_spring.business.DTO.request.HoraireRequest weekly(int hour){return new com.eyram.dev.church_project_spring.business.DTO.request.HoraireRequest(com.eyram.dev.church_project_spring.business.enums.JourSemaine.SAMEDI,day.atTime(hour,0).toLocalTime(),"Messe du samedi",true,parish,null,false,null);}
    Event planned(UUID id){return read().events().stream().filter(e->e.id().equals(id)).findFirst().orElseThrow();}
    @Test void weeklyProgrammeAutomaticallyCreatesMassesAndMovesTheirTeamsWithoutDuplicates(){
        UUID source=schedules.create(weekly(6)).publicId();var snapshot=service.snapshot(parish,day,day.plusDays(7));assertThat(snapshot.events()).hasSize(2);
        var first=snapshot.events().get(0);UUID priest=priest();service.assign(parish,first.id(),new AssignmentsInput(first.version(),List.of(new Assignment(priest,"CELEBRANT")),"Initial"));service.transition(parish,first.id(),new Transition(first.version()+1,Status.PUBLISHED));
        schedules.update(source,weekly(8));
        var shifted=service.snapshot(parish,day,day.plusDays(7));assertThat(shifted.events()).hasSize(2);
        var same=shifted.events().stream().filter(e->e.id().equals(first.id())).findFirst().orElseThrow();
        assertThat(same.startsAt()).isEqualTo(day.atTime(8,0));assertThat(same.endsAt()).isEqualTo(day.atTime(9,0));assertThat(same.status()).isEqualTo(Status.DRAFT);assertThat(same.assignments()).containsExactly(new Assignment(priest,"CELEBRANT"));
        assertThatThrownBy(()->service.update(parish,same.id(),new EventInput(same.title(),Kind.MASS,day.atTime(10,0),day.atTime(11,0),"Église",same.version()))).isInstanceOf(BusinessRuleException.class);
    }
    @Test void datedOverrideAndResetKeepStableTeamsThroughExplicitSourceLineage(){
        UUID early=schedules.create(weekly(6)).publicId(),late=schedules.create(weekly(8)).publicId();
        var before=read().events();assertThat(before).hasSize(2);var first=before.get(0);UUID priest=priest();service.assign(parish,first.id(),new AssignmentsInput(first.version(),List.of(new Assignment(priest,"CELEBRANT")),"Initial"));
        schedules.updateProgrammeForDate(parish,day,new com.eyram.dev.church_project_spring.business.DTO.request.ProgrammeJourUpdateRequest(List.of(
            new com.eyram.dev.church_project_spring.business.DTO.request.ProgrammeJourUpdateRequest.Creneau(day.atTime(9,0).toLocalTime(),"Solennité",com.eyram.dev.church_project_spring.business.enums.NatureForfaitEnum.SPECIALE,early),
            new com.eyram.dev.church_project_spring.business.DTO.request.ProgrammeJourUpdateRequest.Creneau(day.atTime(11,0).toLocalTime(),"Autre messe",com.eyram.dev.church_project_spring.business.enums.NatureForfaitEnum.SPECIALE,late))));
        assertThat(planned(first.id()).startsAt()).isEqualTo(day.atTime(9,0));assertThat(read().events()).hasSize(2);
        schedules.resetProgrammeForDate(parish,day);
        assertThat(planned(first.id()).startsAt()).isEqualTo(day.atTime(6,0));assertThat(planned(first.id()).sourceHoraireId()).isEqualTo(early);assertThat(planned(first.id()).assignments()).hasSize(1);assertThat(read().events()).hasSize(2);
    }
    @Test void changedProgrammeFlagsConflictsAndRemovalPreservesTheTeam(){
        UUID source=schedules.create(weekly(6)).publicId();var first=read().events().get(0);UUID priest=priest();service.assign(parish,first.id(),new AssignmentsInput(first.version(),List.of(new Assignment(priest,"CELEBRANT")),"Initial"));
        var office=service.create(parish,new EventInput("Office",Kind.OTHER,day.atTime(8,0),day.atTime(9,0),"Chapelle",0L));service.assign(parish,office,new AssignmentsInput(0L,List.of(new Assignment(priest,"CELEBRANT")),"Office"));
        schedules.update(source,weekly(8));var conflicted=planned(first.id());assertThat(conflicted.sourceState()).isEqualTo("REVIEW");assertThat(conflicted.assignments()).hasSize(1);
        assertThatThrownBy(()->service.transition(parish,first.id(),new Transition(conflicted.version(),Status.PUBLISHED))).isInstanceOf(BusinessRuleException.class);
        schedules.deleteByPublicId(source);var removed=planned(first.id());assertThat(removed.sourceState()).isEqualTo("REMOVED");assertThat(removed.assignments()).hasSize(1);
        assertThatThrownBy(()->service.transition(parish,first.id(),new Transition(removed.version(),Status.PUBLISHED))).isInstanceOf(BusinessRuleException.class);
    }
    @Test void aDatedMassCanMoveToAnotherDateWithoutLosingItsTeam(){
        var initial=new com.eyram.dev.church_project_spring.business.DTO.request.HoraireRequest(com.eyram.dev.church_project_spring.business.enums.JourSemaine.SAMEDI,day.atTime(6,0).toLocalTime(),"Messe ponctuelle",true,parish,day,false,com.eyram.dev.church_project_spring.business.enums.NatureForfaitEnum.SPECIALE);
        UUID source=schedules.create(initial).publicId();var mass=read().events().get(0);UUID priest=priest();service.assign(parish,mass.id(),new AssignmentsInput(mass.version(),List.of(new Assignment(priest,"CELEBRANT")),"Initial"));
        var next=day.plusDays(2);
        schedules.update(source,new com.eyram.dev.church_project_spring.business.DTO.request.HoraireRequest(null,next.atTime(9,0).toLocalTime(),"Messe déplacée",true,parish,next,false,com.eyram.dev.church_project_spring.business.enums.NatureForfaitEnum.SPECIALE));
        assertThat(read().events()).isEmpty();var moved=service.snapshot(parish,next,next).events();assertThat(moved).hasSize(1);assertThat(moved.get(0).id()).isEqualTo(mass.id());assertThat(moved.get(0).assignments()).hasSize(1);assertThat(moved.get(0).startsAt()).isEqualTo(next.atTime(9,0));
    }
    @Test void programmeChangesDoNotRewritePastMassesOrAllowIndependentNewMasses(){
        assertThatThrownBy(()->service.create(parish,input(5,0))).isInstanceOf(BusinessRuleException.class);
        UUID source=schedules.create(weekly(6)).publicId(),pastId=UUID.randomUUID();var past=LocalDate.now(java.time.ZoneId.of("Africa/Lome")).minusWeeks(1).with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.SATURDAY));
        jdbc.update("INSERT INTO liturgy_event(public_id,paroisse_id,title,kind,starts_at,ends_at,place,source_horaire_id,source_origin_id,source_date,source_state) VALUES (?,?,'Historique','MASS',?,?,'Église',?,?,?,'SYNCED')",pastId,pid,past.atTime(6,0),past.atTime(7,0),source,source,past);
        schedules.update(source,weekly(8));var historical=service.snapshot(parish,past,past).events().get(0);assertThat(historical.id()).isEqualTo(pastId);assertThat(historical.startsAt()).isEqualTo(past.atTime(6,0));
    }
    @Test void participantServicesAndArchivalRespectAssignmentsAndChoirsAreReused(){
        UUID id=service.participant(parish,new ParticipantInput("Lecteur",ParticipantKind.PERSON,null,List.of("FIRST_READING")));UUID mass=event(9);
        assertThatThrownBy(()->service.assign(parish,mass,new AssignmentsInput(0L,List.of(new Assignment(id,"PSALM")),"Mauvais service"))).isInstanceOf(BusinessRuleException.class);
        service.updateParticipant(parish,id,new ParticipantUpdate(new ParticipantInput("Lecteur renommé",ParticipantKind.PERSON,null,List.of("FIRST_READING","PSALM")),0L));
        service.assign(parish,mass,new AssignmentsInput(0L,List.of(new Assignment(id,"PSALM")),"Psaume"));
        assertThatThrownBy(()->service.activateParticipant(parish,id,new ParticipantActivation(false,1L))).isInstanceOf(BusinessRuleException.class);
        service.assign(parish,mass,new AssignmentsInput(1L,List.of(),"Remplacement"));service.activateParticipant(parish,id,new ParticipantActivation(false,1L));
        assertThat(read().participants().stream().filter(p->p.id().equals(id)).findFirst().orElseThrow().active()).isFalse();
        var choir=UUID.randomUUID();jdbc.update("INSERT INTO chorale(public_id,nom,is_active,paroisse_id) VALUES (?,'Chorale source',true,?)",choir,pid);
        var input=new ParticipantInput("Chorale source",ParticipantKind.GROUP,choir,List.of("CHOIR"));assertThat(service.participant(parish,input)).isEqualTo(service.participant(parish,input));
    }
    @Test void periodIncludesEventsStartedBeforeTheMonth(){
        service.create(parish,new EventInput("Office de nuit",Kind.OTHER,day.minusDays(1).atTime(23,30),day.atTime(1,0),"Église",0L));
        assertThat(read().events()).hasSize(1);
    }

    UUID person(String name){return service.participant(parish,new ParticipantInput(name,ParticipantKind.PERSON,null));}
    UUID group(String name){return service.participant(parish,new ParticipantInput(name,ParticipantKind.GROUP,null,List.of("CHOIR")));}
    Answer answerOf(UUID event,UUID participant){return planned(event).follow().stream().filter(f->f.participantId().equals(participant)).findFirst().orElseThrow().answer();}
    @Test void answersSurviveOtherChangesAndAnUnavailablePersonReopensTheTeam(){
        UUID event=event(9),priest=priest(),reader=person("Lectrice"),other=person("Lecteur");
        service.assign(parish,event,new AssignmentsInput(0L,List.of(new Assignment(priest,"CELEBRANT"),new Assignment(reader,"FIRST_READING")),"Initial"));
        service.answer(parish,event,new AnswerInput(1L,priest,Answer.CONFIRMED));
        service.transition(parish,event,new Transition(2L,Status.PUBLISHED));
        service.answer(parish,event,new AnswerInput(3L,reader,Answer.UNAVAILABLE));
        assertThat(planned(event).status()).isEqualTo(Status.DRAFT);
        assertThatThrownBy(()->service.transition(parish,event,new Transition(4L,Status.PUBLISHED))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("indisponibles");
        service.assign(parish,event,new AssignmentsInput(4L,List.of(new Assignment(priest,"CELEBRANT"),new Assignment(other,"FIRST_READING")),"Remplacement"));
        assertThat(answerOf(event,priest)).isEqualTo(Answer.CONFIRMED);
        assertThat(answerOf(event,other)).isEqualTo(Answer.PENDING);
        service.transition(parish,event,new Transition(5L,Status.PUBLISHED));
        assertThatThrownBy(()->service.answer(parish,event,new AnswerInput(1L,priest,Answer.CONFIRMED))).isInstanceOf(BusinessRuleException.class);
    }
    @Test void onlyTheClergyValidatesATeam(){
        UUID event=event(9);service.assign(parish,event,new AssignmentsInput(0L,List.of(new Assignment(priest(),"CELEBRANT")),"Initial"));
        when(access.hasPermission(any())).thenReturn(false);
        assertThatThrownBy(()->service.transition(parish,event,new Transition(1L,Status.PUBLISHED))).isInstanceOf(AccessDeniedException.class);
    }
    @Test void aMovedMassAsksEveryoneAgain(){
        UUID source=schedules.create(weekly(6)).publicId();var first=read().events().get(0);UUID priest=priest();
        service.assign(parish,first.id(),new AssignmentsInput(first.version(),List.of(new Assignment(priest,"CELEBRANT")),"Initial"));
        service.answer(parish,first.id(),new AnswerInput(first.version()+1,priest,Answer.CONFIRMED));
        schedules.update(source,weekly(8));
        assertThat(planned(first.id()).startsAt()).isEqualTo(day.atTime(8,0));
        assertThat(answerOf(first.id(),priest)).isEqualTo(Answer.PENDING);
    }
    @Test void unitedChoirsAnswerSeparately(){
        UUID a=group("Chorale A"),b=group("Chorale B"),event=event(9);
        UUID united=service.participant(parish,new ParticipantInput("Chorales réunies",ParticipantKind.GROUP,null,List.of("CHOIR"),List.of(a,b)));
        service.assign(parish,event,new AssignmentsInput(0L,List.of(new Assignment(united,"CHOIR")),"Fête"));
        assertThat(planned(event).assignments()).containsExactlyInAnyOrder(new Assignment(a,"CHOIR"),new Assignment(b,"CHOIR"));
        service.answer(parish,event,new AnswerInput(1L,a,Answer.CONFIRMED));
        assertThat(answerOf(event,b)).isEqualTo(Answer.PENDING);
        assertThatThrownBy(()->service.participant(parish,new ParticipantInput("Trop",ParticipantKind.GROUP,null,List.of("CHOIR"),List.of(united,a)))).isInstanceOf(BusinessRuleException.class);
        UUID foreign=UUID.randomUUID();jdbc.update("INSERT INTO liturgy_participant(public_id,paroisse_id,name,kind) VALUES (?,?,'Autre','GROUP')",foreign,otherPid);
        assertThatThrownBy(()->service.participant(parish,new ParticipantInput("Étranger",ParticipantKind.GROUP,null,List.of("CHOIR"),List.of(foreign,a)))).isInstanceOf(BusinessRuleException.class);
    }
    @Test void attendanceKeepsThePlannedTeamAndCountsTheReplacement(){
        UUID event=event(9),priest=priest(),reader=person("Lectrice"),other=person("Lecteur");
        service.assign(parish,event,new AssignmentsInput(0L,List.of(new Assignment(priest,"CELEBRANT"),new Assignment(reader,"FIRST_READING")),"Initial"));
        assertThatThrownBy(()->service.attendance(parish,event,new AttendanceInput(1L,List.of()))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("commencée");
        jdbc.update("UPDATE liturgy_event SET starts_at='2026-01-04 09:00',ends_at='2026-01-04 10:00',source_horaire_id=NULL,source_date=NULL,source_state='MANUAL',kind='OTHER' WHERE public_id=?",event);
        var past=LocalDate.of(2026,1,4);
        service.attendance(parish,event,new AttendanceInput(1L,List.of(new Absentee(reader,"FIRST_READING",other))));
        // Corriger ne laisse pas de trace de la première saisie dans le décompte.
        service.attendance(parish,event,new AttendanceInput(2L,List.of(new Absentee(reader,"FIRST_READING",other))));
        var done=service.snapshot(parish,past,past).events().get(0);
        assertThat(done.attendanceAt()).isNotNull();assertThat(done.assignments()).hasSize(2);assertThat(done.follow()).hasSize(3);
        assertThat(done.follow()).filteredOn(f->Boolean.TRUE.equals(f.served())).extracting(Follow::participantId).containsExactlyInAnyOrder(priest,other);
        assertThatThrownBy(()->service.attendance(parish,event,new AttendanceInput(3L,List.of(new Absentee(other,"PSALM",null))))).isInstanceOf(BusinessRuleException.class);
    }
    @Test void aSmallParishHidesTheServicesItDoesNotUse(){
        service.role(parish,new Role("FIDEI_CUSTOS","Fidei custos",Need.HIDDEN));
        assertThat(read().roles()).filteredOn(r->r.code().equals("FIDEI_CUSTOS")).singleElement().satisfies(r->assertThat(r.need()).isEqualTo(Need.HIDDEN));
        assertThatThrownBy(()->service.role(parish,new Role("CELEBRANT","Célébrant",Need.HIDDEN))).isInstanceOf(BusinessRuleException.class);
    }
}
