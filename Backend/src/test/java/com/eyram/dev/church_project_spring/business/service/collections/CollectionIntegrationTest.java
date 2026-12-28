package com.eyram.dev.church_project_spring.business.service.collections;

import static com.eyram.dev.church_project_spring.business.service.collections.CollectionModels.*;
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
class CollectionIntegrationTest {
    @Autowired CollectionService service;
    @Autowired JdbcTemplate jdbc;
    @MockitoBean TenantAccessService access;
    UUID parish,other,clerk,reviewer;long pid,otherPid;
    final LocalDate day=LocalDate.of(2026,9,13);
    @BeforeEach void setup(){
        parish=UUID.randomUUID();other=UUID.randomUUID();clerk=UUID.randomUUID();reviewer=UUID.randomUUID();pid=parish(parish);otherPid=parish(other);user(clerk,"collection:read","collection:write","collection:validate","collection:close");
        doAnswer(i->{Paroisse p=i.getArgument(0);if(!p.getPublicId().equals(parish))throw new AccessDeniedException("Autre paroisse");return null;}).when(access).checkParoisseAccess(any());
    }
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    long parish(UUID id){return jdbc.queryForObject("INSERT INTO paroisse(public_id,nom,adresse,doyenne_id,statut_tenant,is_active) SELECT ?,?,'Fictif',id,'ACTIVE',true FROM doyenne ORDER BY id LIMIT 1 RETURNING id",Long.class,id,"Collecte "+id);}
    void user(UUID id,String... permissions){var authorities=Arrays.stream(permissions).map(SimpleGrantedAuthority::new).toList();var principal=new UserDetailsImpl(id,"Test","test",pid,false,0,"unused",authorities,true);SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal,"unused",authorities));}
    Draft draft(UUID op,Long amount,Long declared,long version){return new Draft(op,day,"Comptage fictif",declared,version,List.of(new Line("FIRST",amount,null,LocalTime.of(6,0),"Église")));}
    Entry get(UUID id,LocalDate month){return service.page(parish,month,0,100).entries().stream().filter(e->e.id().equals(id)).findFirst().orElseThrow();}
    Decision d(long version){return new Decision(version,"Contrôle fictif");}
    void validated(UUID id){service.submit(parish,id,d(0));user(reviewer,"collection:read","collection:validate","collection:close");service.validate(parish,id,d(1));}
    @Test void absentAmountIsNotZeroAndMismatchedTotalsCannotBeSubmitted(){
        var op=UUID.randomUUID();var id=service.create(parish,draft(op,null,null,0));assertThat(get(id,day).computedTotal()).isNull();assertThatThrownBy(()->service.submit(parish,id,d(0))).isInstanceOf(BusinessRuleException.class);
        service.update(parish,id,draft(op,100L,101L,0));assertThatThrownBy(()->service.submit(parish,id,d(1))).isInstanceOf(BusinessRuleException.class);
        service.update(parish,id,draft(op,0L,0L,1));service.submit(parish,id,d(2));assertThat(get(id,day).computedTotal()).isZero();
    }
    @Test void operationReplayIsIdempotentButDifferentPayloadIsRejected(){
        var op=UUID.randomUUID();var input=draft(op,100L,100L,0);var id=service.create(parish,input);assertThat(service.create(parish,input)).isEqualTo(id);
        assertThat(service.page(parish,day,0,100).total()).isEqualTo(1);
        assertThatThrownBy(()->service.create(parish,draft(op,101L,101L,0))).isInstanceOf(BusinessRuleException.class);
    }
    @Test void validationRequiresAnotherPersonAndExcludesPendingMoneyFromReports(){
        var id=service.create(parish,draft(UUID.randomUUID(),100L,100L,0));assertThat(service.report(parish,day,day).total()).isZero();service.submit(parish,id,d(0));
        assertThatThrownBy(()->service.validate(parish,id,d(1))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("autre personne");
        user(reviewer,"collection:read","collection:validate");service.validate(parish,id,d(1));assertThat(service.report(parish,day,day).total()).isEqualTo(100);
        assertThat(get(id,day).validatedBy()).isEqualTo(reviewer);
    }
    @Test void closureRetainsOriginalAndReversalPostsInAnOpenMonthWithItsOwnValidation(){
        var id=service.create(parish,draft(UUID.randomUUID(),100L,100L,0));validated(id);service.close(parish,day);
        user(clerk,"collection:read","collection:write");assertThatThrownBy(()->service.create(parish,draft(UUID.randomUUID(),1L,1L,0))).isInstanceOf(BusinessRuleException.class);
        var next=day.plusMonths(1);var op=UUID.randomUUID();var reversal=service.reverse(parish,id,new Reversal(op,next,"Correction fictive"));
        assertThat(service.reverse(parish,id,new Reversal(op,next,"Correction fictive"))).isEqualTo(reversal);
        assertThat(service.report(parish,next,next).total()).isZero();user(reviewer,"collection:read","collection:validate");service.validate(parish,reversal,d(1));
        assertThat(service.report(parish,day,day).total()).isEqualTo(100);assertThat(service.report(parish,next,next).total()).isEqualTo(-100);assertThat(service.report(parish,day,next).total()).isZero();
    }
    @Test void closedMonthCannotHavePendingEntriesAndStaleVersionsCannotOverwrite(){
        var op=UUID.randomUUID();var id=service.create(parish,draft(op,100L,100L,0));assertThatThrownBy(()->service.close(parish,day)).isInstanceOf(BusinessRuleException.class);
        service.update(parish,id,draft(op,200L,200L,0));assertThatThrownBy(()->service.update(parish,id,draft(op,300L,300L,0))).isInstanceOf(BusinessRuleException.class);
        service.cancel(parish,id,d(1));service.close(parish,day);assertThat(service.page(parish,day,0,100).closed()).isTrue();
    }
    @Test void permissionAndParishIsolationAreEnforced(){
        assertThatThrownBy(()->service.page(other,day,0,30)).isInstanceOf(AccessDeniedException.class);
        user(clerk,"collection:read");assertThatThrownBy(()->service.create(parish,draft(UUID.randomUUID(),1L,1L,0))).isInstanceOf(AccessDeniedException.class);
    }
    @Test void validatedRowsAndLinesCannotBeChangedEvenThroughSql(){
        var id=service.create(parish,draft(UUID.randomUUID(),100L,100L,0));validated(id);
        jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection->{
            var point=connection.setSavepoint();assertThatThrownBy(()->jdbc.update("UPDATE parish_collection SET declared_total=1 WHERE public_id=?",id)).isInstanceOf(org.springframework.dao.DataAccessException.class);connection.rollback(point);connection.releaseSavepoint(point);
            point=connection.setSavepoint();assertThatThrownBy(()->jdbc.update("UPDATE parish_collection_line SET amount=1 WHERE collection_id=?",id)).isInstanceOf(org.springframework.dao.DataAccessException.class);connection.rollback(point);connection.releaseSavepoint(point);return null;
        });assertThat(get(id,day).computedTotal()).isEqualTo(100);
    }
    @Test void localCollectionsDoNotCreditOnlinePayoutAccounts(){
        long before=jdbc.queryForObject("SELECT count(*) FROM ecriture_comptable",Long.class);
        var id=service.create(parish,draft(UUID.randomUUID(),100L,100L,0));validated(id);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ecriture_comptable",Long.class)).isEqualTo(before);
        assertThat(service.report(parish,day,day).total()).isEqualTo(100);
    }
    @Test void negativeOrdinaryAmountsAndFutureSubmissionsAreRejected(){
        assertThatThrownBy(()->service.create(parish,draft(UUID.randomUUID(),-1L,1L,0))).isInstanceOf(BusinessRuleException.class);
        var input=new Draft(UUID.randomUUID(),LocalDate.now(ZoneId.of("Africa/Lome")).plusDays(1),"Recette future",100L,0L,List.of(new Line("FIRST",100L,null,null,"Église")));
        var id=service.create(parish,input);assertThatThrownBy(()->service.submit(parish,id,d(0))).isInstanceOf(BusinessRuleException.class);
    }
    @Test void databaseRlsHidesCollectionsWithoutContextAndSensitiveAuditOmitsTitles(){
        var id=service.create(parish,draft(UUID.randomUUID(),100L,100L,0));
        jdbc.execute("CREATE ROLE church_collection_test_runtime NOLOGIN NOBYPASSRLS");jdbc.execute("GRANT USAGE ON SCHEMA public TO church_collection_test_runtime");jdbc.execute("GRANT SELECT ON parish_collection,parish_collection_line,parish_collection_category,parish_collection_closure TO church_collection_test_runtime");
        jdbc.execute("SET LOCAL ROLE church_collection_test_runtime");try{
            jdbc.queryForObject("SELECT set_config('app.tenant_id','',true),set_config('app.platform_access','false',true)",(r,n)->r.getString(1));assertThat(jdbc.queryForObject("SELECT count(*) FROM parish_collection",Long.class)).isZero();
            jdbc.queryForObject("SELECT set_config('app.tenant_id',?,true)",String.class,Long.toString(pid));assertThat(jdbc.queryForObject("SELECT count(*) FROM parish_collection",Long.class)).isEqualTo(1);
        }finally{jdbc.execute("RESET ROLE");}
        var changes=jdbc.queryForObject("SELECT changes::text FROM administrative_audit_event WHERE target_public_id=? AND action='DB_INSERT_PARISH_COLLECTION'",String.class,id);
        assertThat(changes).contains("declared_total").doesNotContain("Comptage fictif");
    }
    private List<Category> names(){return service.page(parish,day,0,100).categories().stream().filter(Category::active).toList();}
    private Category named(String label){return names().stream().filter(c->c.label().equals(label)).findFirst().orElseThrow();}
    @Test void aNewParishStartsWithTheOffertoryAndTheFirstSundayOrder(){
        assertThat(names()).extracting(Category::label).containsExactly("Quête d’offertoire","Quête impérée","Natifs du lundi","Natifs du mardi","Natifs du mercredi","Natifs du jeudi","Natifs du vendredi","Natifs du samedi","Natifs du dimanche","Quête de remerciement");
        assertThat(names().get(0).moment()).isEqualTo(Moment.OTHER_DAYS);assertThat(names().subList(1,10)).allMatch(c->c.moment()==Moment.FIRST_SUNDAY);
        service.categories(parish,List.of(new Category("C_ROOF","Toiture",Moment.SUNDAYS,true)));
        assertThat(names()).hasSize(11).last().extracting(Category::label,Category::moment).containsExactly("Toiture",Moment.SUNDAYS);
    }
    @Test void renamingACountedCollectionKeepsItsNameInThePast(){
        var id=service.create(parish,draft(UUID.randomUUID(),100L,100L,0));
        service.category(parish,new Category("FIRST","Offrande"));assertThat(named("Offrande").code()).isEqualTo("FIRST");
        validated(id);user(clerk,"collection:read","collection:write");
        service.categories(parish,List.of(new Category("FIRST","Quête du peuple",Moment.EVERY_MASS,true)));
        assertThat(service.report(parish,day,day).rows()).extracting(ReportRow::category).containsExactly("Offrande");
        assertThat(names().get(0).label()).isEqualTo("Quête du peuple");assertThat(names()).extracting(Category::label).doesNotContain("Offrande");
        var next=named("Quête du peuple");assertThat(next.code()).isNotEqualTo("FIRST");assertThat(next.moment()).isEqualTo(Moment.EVERY_MASS);
        service.categories(parish,List.of(new Category(next.code(),"Offrande",null,true)));assertThat(named("Offrande").code()).isEqualTo("FIRST");
    }
    @Test void aRemovedCollectionCanComeBackButTwoCannotShareAName(){
        service.categories(parish,List.of(new Category("THANKS","Quête de remerciement",null,false)));assertThat(names()).extracting(Category::label).doesNotContain("Quête de remerciement");
        service.categories(parish,List.of(new Category("C_NEW","quête de remerciement",Moment.EVERY_MASS,true)));assertThat(named("Quête de remerciement").code()).isEqualTo("THANKS");
        assertThatThrownBy(()->service.categories(parish,List.of(new Category("C_TWICE","Quête Impérée",null,true)))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("déjà une quête");
        assertThatThrownBy(()->service.categories(other,List.of(new Category("C_X","Autre",null,true)))).isInstanceOf(AccessDeniedException.class);
    }
}
