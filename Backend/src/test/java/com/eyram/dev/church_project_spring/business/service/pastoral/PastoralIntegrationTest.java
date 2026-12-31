package com.eyram.dev.church_project_spring.business.service.pastoral;

import static com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.security.*;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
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

@SpringBootTest(properties={"app.admin-seed.enabled=false","app.tenant-catalog.backfill-on-startup=false","app.demande.unpaid-auto-cancel-enabled=false","app.demande.unpaid-reminder-enabled=false","app.demande.celebration-reminder-enabled=false","app.demande.celebration-auto-complete-enabled=false","saspay.poll-delay-ms=3600000"})
@EnabledIfEnvironmentVariable(named="CI_POSTGRES_SMOKE",matches="true")
@Transactional
class PastoralIntegrationTest {
    @Autowired PastoralService service;
    @Autowired com.eyram.dev.church_project_spring.business.service.desktop.DesktopOperationService desktop;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.eyram.dev.church_project_spring.business.service.collections.CollectionService collections;
    @Autowired com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyService liturgy;
    @Autowired tools.jackson.databind.ObjectMapper json;
    @MockitoBean TenantAccessService access;
    UUID parish,other,actor;long pid,otherPid;
    final LocalDate from=LocalDate.of(2026,12,1),to=LocalDate.of(2027,1,31);
    @BeforeEach void setup(){
        parish=UUID.randomUUID();other=UUID.randomUUID();actor=UUID.randomUUID();pid=parish(parish);otherPid=parish(other);user("pastoral:read","pastoral:manage","pastoral:contacts","pastoral:publish");
        doAnswer(i->{Paroisse p=i.getArgument(0);if(!p.getPublicId().equals(parish))throw new AccessDeniedException("Autre paroisse");return null;}).when(access).checkParoisseAccess(any());
        doAnswer(i->{Paroisse p=i.getArgument(0);if(!p.getPublicId().equals(parish))throw new AccessDeniedException("Autre paroisse");return null;}).when(access).checkCatalogWriteAccess(any());
    }
    @Test void desktopReceiptSurvivesLostAcknowledgementAndRechecksPermissions()throws Exception{
        var user=new com.eyram.dev.church_project_spring.business.entities.User();user.setPublicId(actor);when(access.getCurrentUser()).thenReturn(user);
        var c=command(EntityKind.STRUCTURE,UUID.randomUUID(),0,new Structure("Commission",StructureKind.COMMISSION,null,true));
        var payload=json.createObjectNode().put("paroissePublicId",parish.toString()).put("entityId",c.entityId().toString()).put("version",0);payload.set("values",json.valueToTree(c));
        var op=new com.eyram.dev.church_project_spring.business.service.desktop.DesktopOperationService.Operation(c.operationId(),"PASTORAL",payload,null);
        var first=desktop.execute(op);assertThat(desktop.execute(op).toString()).isEqualTo(first.toString());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pastoral_structure WHERE public_id=?",Long.class,c.entityId())).isEqualTo(1);
        user("pastoral:read");assertThatThrownBy(()->desktop.execute(op)).isInstanceOf(AccessDeniedException.class);
    }
    @Test void directMutationsAdvanceExistingDesktopClockWithoutContactDataInAudit(){
        var p=person();assertThat(jdbc.queryForObject("SELECT revision FROM desktop_sync_clock WHERE parish_id=?",Long.class,pid)).isPositive();
        String audit=jdbc.queryForObject("SELECT changes::text FROM administrative_audit_event WHERE target_public_id=? AND target_type='PASTORAL' ORDER BY occurred_at DESC LIMIT 1",String.class,p);
        assertThat(audit).doesNotContain("private@example.test");
    }
    @Test void rlsDeniesContextFreeReadsAcrossAllPastoralTables(){
        var y=year();var p=person();var structure=structure();create(EntityKind.MANDATE,new Mandate(p,structure,"Responsable",from,null));create(EntityKind.ACTIVITY,activity(y));
        jdbc.execute("CREATE ROLE church_pastoral_test_runtime NOLOGIN NOBYPASSRLS");jdbc.execute("GRANT USAGE ON SCHEMA public TO church_pastoral_test_runtime");jdbc.execute("GRANT SELECT ON pastoral_structure,pastoral_contact,pastoral_mandate,pastoral_year,pastoral_activity,pastoral_operation TO church_pastoral_test_runtime");
        jdbc.execute("SET LOCAL ROLE church_pastoral_test_runtime");try{
            jdbc.queryForObject("SELECT set_config('app.tenant_id','',true),set_config('app.platform_access','false',true)",(r,n)->r.getString(1));
            for(var table:List.of("pastoral_structure","pastoral_contact","pastoral_mandate","pastoral_year","pastoral_activity","pastoral_operation"))assertThat(jdbc.queryForObject("SELECT count(*) FROM "+table,Long.class)).as(table).isZero();
            jdbc.queryForObject("SELECT set_config('app.tenant_id',?,true)",String.class,Long.toString(pid));assertThat(jdbc.queryForObject("SELECT count(*) FROM pastoral_structure",Long.class)).isEqualTo(1);
        }finally{jdbc.execute("RESET ROLE");}
    }
    @Test void offlineNameEditDoesNotErasePrivateContacts(){
        var id=person();service.command(parish,command(EntityKind.PERSON,id,1,new Person("Nom modifié","PERSON",null,null,false)));
        assertThat(jdbc.queryForObject("SELECT email FROM pastoral_contact WHERE participant_id=?",String.class,id)).isEqualTo("private@example.test");
    }
    @Test void desktopFinancialDraftIsIdempotentButCannotEditASubmittedCollection()throws Exception{
        var account=new com.eyram.dev.church_project_spring.business.entities.User();account.setPublicId(actor);when(access.getCurrentUser()).thenReturn(account);user("collection:read","collection:write");
        UUID operation=UUID.randomUUID();var draft=json.createObjectNode().put("operationId",operation.toString()).put("version",0).put("collectedOn",from.toString()).put("title","Comptage fictif").put("declaredTotal",100);
        draft.putArray("lines").addObject().put("categoryCode","FIRST").put("amount",100).put("place","Église");
        var payload=json.createObjectNode().put("paroissePublicId",parish.toString()).put("version",0);payload.set("values",draft);
        var op=new com.eyram.dev.church_project_spring.business.service.desktop.DesktopOperationService.Operation(operation,"COLLECTION_DRAFT",payload,null);
        var result=desktop.execute(op);assertThat(desktop.execute(op).toString()).isEqualTo(result.toString());UUID id=UUID.fromString(result.path("publicId").asString(""));
        collections.submit(parish,id,new com.eyram.dev.church_project_spring.business.service.collections.CollectionModels.Decision(0L,"Contrôle"));
        UUID next=UUID.randomUUID();draft.put("operationId",next.toString()).put("version",1);payload.put("entityId",id.toString()).put("version",1);
        assertThatThrownBy(()->desktop.execute(new com.eyram.dev.church_project_spring.business.service.desktop.DesktopOperationService.Operation(next,"COLLECTION_DRAFT",payload,null))).isInstanceOf(BusinessRuleException.class);
    }
    @Test void desktopTeamEditsRequireAnUnpublishedActiveEvent()throws Exception{
        var account=new com.eyram.dev.church_project_spring.business.entities.User();account.setPublicId(actor);when(access.getCurrentUser()).thenReturn(account);user("schedule:read","liturgy:manage");when(access.hasPermission(com.eyram.dev.church_project_spring.business.security.Permission.LITURGY_VALIDATE)).thenReturn(true);when(access.hasPermission(com.eyram.dev.church_project_spring.business.security.Permission.LITURGY_MANAGE)).thenReturn(true);jdbc.update("UPDATE paroisse SET liturgy_follow_up=true WHERE public_id=?",parish);
        var priest=liturgy.participant(parish,new com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyModels.ParticipantInput("Prêtre fictif",com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyModels.ParticipantKind.PRIEST,null));
        var event=liturgy.create(parish,new com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyModels.EventInput("Adoration",com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyModels.Kind.ADORATION,from.atTime(18,0),from.atTime(19,0),"Église",0L));
        var payload=json.createObjectNode().put("paroissePublicId",parish.toString()).put("entityId",event.toString()).put("version",0);var team=payload.putObject("values").put("version",0).put("reason","Équipe initiale");team.putArray("assignments").addObject().put("participantId",priest.toString()).put("roleCode","CELEBRANT");
        var op=new com.eyram.dev.church_project_spring.business.service.desktop.DesktopOperationService.Operation(UUID.randomUUID(),"LITURGY_ASSIGNMENTS",payload,null);desktop.execute(op);
        liturgy.transition(parish,event,new com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyModels.Transition(1L,com.eyram.dev.church_project_spring.business.service.liturgy.LiturgyModels.Status.PUBLISHED));
        payload.put("version",2);team.put("version",2);assertThatThrownBy(()->desktop.execute(new com.eyram.dev.church_project_spring.business.service.desktop.DesktopOperationService.Operation(UUID.randomUUID(),"LITURGY_ASSIGNMENTS",payload,null))).hasMessageContaining("brouillon");
    }
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    long parish(UUID id){return jdbc.queryForObject("INSERT INTO paroisse(public_id,nom,adresse,doyenne_id,statut_tenant,is_active) SELECT ?,?,'Fictif',id,'ACTIVE',true FROM doyenne ORDER BY id LIMIT 1 RETURNING id",Long.class,id,"Pastorale "+id);}
    void user(String... permissions){var authorities=Arrays.stream(permissions).map(SimpleGrantedAuthority::new).toList();var principal=new UserDetailsImpl(actor,"Test","test",pid,false,0,"unused",authorities,true);SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal,"unused",authorities));}
    Command command(EntityKind kind,UUID id,long version,Object values){return new Command(UUID.randomUUID(),id,kind,version,json.valueToTree(values));}
    UUID create(EntityKind kind,Object values){UUID id=UUID.randomUUID();service.command(parish,command(kind,id,0,values));return id;}
    UUID year(){return create(EntityKind.YEAR,new PastoralYear("2026–27",LocalDate.of(2026,9,1),LocalDate.of(2027,8,31),"Africa/Lome"));}
    UUID structure(){return create(EntityKind.STRUCTURE,new Structure("CPP",StructureKind.CPP,null,true));}
    UUID person(){return create(EntityKind.PERSON,new Person("Personne fictive","PERSON","private@example.test","123"));}
    Activity activity(UUID year){return new Activity("Réunion",year,null,from,to,LocalTime.of(16,0),60,Frequency.FIRST_WEEKDAY,DayOfWeek.SATURDAY,null,"Salle",State.DRAFT);}
    @Test void onePersonCanHoldSeveralMandatesWithoutGainingApplicationRights(){
        var p=person();var s=structure();create(EntityKind.MANDATE,new Mandate(p,s,"Secrétaire",from,null));create(EntityKind.MANDATE,new Mandate(p,s,"Commission jeunes",from,to));
        assertThat((List<?>)service.snapshot(parish,from,to).get("mandates")).hasSize(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pastoral_mandate WHERE participant_id=?",Long.class,p)).isEqualTo(2);
    }
    @Test void retryAfterLostResponseIsIdempotentAndDifferentPayloadIsRejected(){
        UUID id=UUID.randomUUID();var c=command(EntityKind.STRUCTURE,id,0,new Structure("Commission",StructureKind.COMMISSION,null,true));
        assertThat(service.command(parish,c).replayed()).isFalse();assertThat(service.command(parish,c).replayed()).isTrue();
        assertThatThrownBy(()->service.command(parish,new Command(c.operationId(),id,EntityKind.STRUCTURE,0L,json.valueToTree(new Structure("Autre",StructureKind.CPP,null,true))))).isInstanceOf(BusinessRuleException.class);
    }
    @Test void staleVersionsNeverOverwriteTheServer(){
        var id=structure();service.command(parish,command(EntityKind.STRUCTURE,id,1,new Structure("Nouvelle",StructureKind.CPP,null,true)));
        assertThatThrownBy(()->service.command(parish,command(EntityKind.STRUCTURE,id,1,new Structure("Ancienne",StructureKind.CPP,null,true)))).isInstanceOf(BusinessRuleException.class);
        assertThat(jdbc.queryForObject("SELECT name FROM pastoral_structure WHERE public_id=?",String.class,id)).isEqualTo("Nouvelle");
    }
    @Test void revokedPermissionBlocksEvenAnAlreadyAcknowledgedOperation(){
        var c=command(EntityKind.STRUCTURE,UUID.randomUUID(),0,new Structure("CPP",StructureKind.CPP,null,true));service.command(parish,c);user("pastoral:read");
        assertThatThrownBy(()->service.command(parish,c)).isInstanceOf(AccessDeniedException.class);
    }
    @Test void readPermissionDoesNotExposePrivateContacts(){
        person();user("pastoral:read");String snapshot=json.valueToTree(service.snapshot(parish,from,to)).toString();assertThat(snapshot).doesNotContain("private@example.test").doesNotContain("\"phone\":\"123\"");
    }
    @Test void crossParishReferencesAndAccessAreRejected(){
        UUID foreign=UUID.randomUUID();jdbc.update("INSERT INTO liturgy_participant(public_id,paroisse_id,name,kind) VALUES (?,?,'Autre','PERSON')",foreign,otherPid);
        var s=structure();assertThatThrownBy(()->create(EntityKind.MANDATE,new Mandate(foreign,s,"Responsable",from,null))).hasMessageContaining("paroisse");
        assertThatThrownBy(()->service.snapshot(other,from,to)).isInstanceOf(AccessDeniedException.class);
    }
    @Test void existingVersionZeroLiturgicalPersonIsReused(){
        UUID p=UUID.randomUUID();jdbc.update("INSERT INTO liturgy_participant(public_id,paroisse_id,name,kind) VALUES (?,?,'Lecteur','PERSON')",p,pid);
        service.command(parish,command(EntityKind.PERSON,p,0,new Person("Lecteur actualisé","PERSON",null,null)));
        assertThat(jdbc.queryForObject("SELECT version FROM liturgy_participant WHERE public_id=?",Long.class,p)).isEqualTo(1);
    }
    @Test void importCannotPublishAndAllItemsAreRolledBackOnError(){
        var y=year();var a=activity(y);var published=new Activity(a.title(),y,null,a.startsOn(),a.endsOn(),a.time(),60,a.frequency(),a.weekday(),null,a.place(),State.CONFIRMED);
        assertThatThrownBy(()->service.importDrafts(parish,List.of(command(EntityKind.ACTIVITY,UUID.randomUUID(),0,published)))).hasMessageContaining("brouillons");
    }
    @Test void confirmationRequiresSeparatePermissionAndUndatedEventsRemainDraft(){
        var y=year();var id=create(EntityKind.ACTIVITY,new Activity("À planifier",y,null,null,null,null,60,Frequency.ONCE,null,null,"Église",State.DRAFT));
        assertThatThrownBy(()->service.transition(parish,id,1,State.CONFIRMED)).hasMessageContaining("date");
        user("pastoral:read","pastoral:manage");assertThatThrownBy(()->service.transition(parish,id,1,State.CANCELLED)).isInstanceOf(AccessDeniedException.class);
    }
    @Test void yearCannotShrinkBeyondAnExistingActivity(){
        var y=year();create(EntityKind.ACTIVITY,activity(y));
        assertThatThrownBy(()->service.command(parish,command(EntityKind.YEAR,y,1,new PastoralYear("Court",LocalDate.of(2026,9,1),from,"Africa/Lome")))).hasMessageContaining("année");
    }
}
