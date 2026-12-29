package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.shared.PlatformDatabaseContext;
import com.eyram.dev.church_project_spring.shared.TenantContext;

import com.eyram.dev.church_project_spring.business.context.*;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties={"app.admin-seed.enabled=false", "app.tenant-catalog.backfill-on-startup=false",
        "spring.datasource.hikari.maximum-pool-size=2", "spring.datasource.hikari.minimum-idle=0",
        "app.demande.unpaid-auto-cancel-enabled=false", "saspay.poll-delay-ms=3600000"})
@EnabledIfEnvironmentVariable(named="CI_POSTGRES_SMOKE", matches="true")
class DatabaseTenantIsolationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager manager;
    long first, second;

    @BeforeEach void fixtures() {
        SecurityContextHolder.clearContext(); TenantContext.clear();
        if (!jdbc.queryForObject("select current_database()", String.class).startsWith("church_"))
            throw new IllegalStateException("Use an isolated church_* test database only");
        jdbc.execute("""
                DO $$ BEGIN
                IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='ci_rls_runtime') THEN
                    CREATE ROLE ci_rls_runtime NOLOGIN NOSUPERUSER NOBYPASSRLS NOCREATEROLE;
                END IF; END $$
                """);
        jdbc.execute("GRANT USAGE ON SCHEMA public TO ci_rls_runtime");
        jdbc.execute("GRANT SELECT,INSERT,UPDATE,DELETE ON ALL TABLES IN SCHEMA public TO ci_rls_runtime");
        jdbc.execute("GRANT USAGE,SELECT ON ALL SEQUENCES IN SCHEMA public TO ci_rls_runtime");
        jdbc.execute("REVOKE UPDATE,DELETE,TRUNCATE ON administrative_audit_event FROM ci_rls_runtime");
        first = parish(); second = parish();
        for (long parish : new long[]{first, second}) {
            jdbc.update("INSERT INTO compte_paroisse(public_id,paroisse_id,solde_disponible,solde_en_attente) VALUES(?,?,1000,0)",UUID.randomUUID(),parish);
            jdbc.update("INSERT INTO ecriture_comptable(public_id,paroisse_id,type_ecriture,montant,libelle) VALUES(?,?,'CREDIT_MESSE',1000,'RLS test')",UUID.randomUUID(),parish);
        }
    }
    private long parish() {
        return jdbc.queryForObject("""
                INSERT INTO paroisse(public_id,nom,adresse,doyenne_id,statut_tenant,is_active)
                SELECT ?,?,'Test',id,'ACTIVE',true FROM doyenne ORDER BY id LIMIT 1 RETURNING id
                """,Long.class,UUID.randomUUID(),"RLS "+UUID.randomUUID());
    }
    private <T> T scoped(Long tenant, boolean platform, Supplier<T> action) {
        Long previous=TenantContext.getCurrentTenant();
        if (tenant==null) TenantContext.clear(); else TenantContext.setCurrentTenant(tenant);
        try {
            Supplier<T> transaction=()->new TransactionTemplate(manager).execute(status->{
                jdbc.execute("SET LOCAL ROLE ci_rls_runtime"); return action.get();
            });
            return platform ? PlatformDatabaseContext.run(transaction) : transaction.get();
        } finally { if(previous==null)TenantContext.clear();else TenantContext.setCurrentTenant(previous); }
    }
    @Test void nativeQueriesCannotReadOrChangeAnotherParish() {
        scoped(first,false,()->{
            assertThat(jdbc.queryForList("SELECT paroisse_id FROM ecriture_comptable",Long.class)).containsOnly(first);
            assertThat(jdbc.update("UPDATE compte_paroisse SET solde_disponible=0 WHERE paroisse_id=?",second)).isZero();
            return null;
        });
        assertThatThrownBy(()->scoped(first,false,()->jdbc.update(
                "INSERT INTO ecriture_comptable(public_id,paroisse_id,type_ecriture,montant,libelle) VALUES(?,?,'CREDIT_MESSE',1,'forbidden')",UUID.randomUUID(),second)))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }
    @Test void missingContextDeniesAndPoolReuseDoesNotCarryTenant() {
        for(int i=0;i<4;i++) {
            assertThat(scoped(first,false,()->jdbc.queryForObject("SELECT count(*) FROM compte_paroisse",Long.class))).isEqualTo(1L);
            assertThat(scoped(second,false,()->jdbc.queryForObject("SELECT count(*) FROM compte_paroisse",Long.class))).isEqualTo(1L);
            assertThat(scoped(null,false,()->jdbc.queryForObject("SELECT count(*) FROM compte_paroisse",Long.class))).isZero();
        }
        assertThat(scoped(null,true,()->jdbc.queryForObject("SELECT count(*) FROM compte_paroisse",Long.class))).isGreaterThanOrEqualTo(2L);
        assertThat(scoped(null,false,()->jdbc.queryForObject("SELECT count(*) FROM compte_paroisse",Long.class))).isZero();
    }
    @Test void requiresNewRestoresOuterScopeAfterPlatformWork() {
        scoped(first,false,()->{
            var inner=new TransactionTemplate(manager);
            inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            Long previous=TenantContext.getCurrentTenant(); TenantContext.clear();
            try {
                long all=PlatformDatabaseContext.run(()->inner.execute(status->{
                    jdbc.execute("SET LOCAL ROLE ci_rls_runtime");
                    return jdbc.queryForObject("SELECT count(*) FROM compte_paroisse",Long.class);
                }));
                assertThat(all).isGreaterThanOrEqualTo(2L);
            } finally { TenantContext.setCurrentTenant(previous); }
            assertThat(jdbc.queryForList("SELECT paroisse_id FROM compte_paroisse",Long.class)).containsOnly(first);
            return null;
        });
    }
    @Test void runtimeCannotAlterOrEraseAudit() {
        for(String sql : java.util.List.of("DELETE FROM administrative_audit_event", "TRUNCATE administrative_audit_event",
                "ALTER TABLE administrative_audit_event DISABLE TRIGGER administrative_audit_append_only")) {
            assertThatThrownBy(()->scoped(null,true,()->{jdbc.execute(sql); return null;}))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
        }
    }
    @Autowired com.eyram.dev.church_project_spring.audit.AdministrativeAuditService audit;
    @Test void parishPrincipalCanAppendAuditThroughIdentityReturning() {
        var principal=new UserDetailsImpl(UUID.randomUUID(),"Audit Actor","audit-user",null,true,
                first,"unused",java.util.Set.of(),false);
        SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,java.util.Set.of()));
        try {
            scoped(first,false,()->{
                audit.record("USER_UPDATED","USER",UUID.randomUUID(),null,"role change");
                assertThat(jdbc.queryForObject("SELECT count(*) FROM administrative_audit_event WHERE actor_public_id=?",
                        Long.class,principal.getPublicId())).isEqualTo(1L);
                return null;
            });
        } finally { SecurityContextHolder.clearContext(); }
    }
    @Test void aParishReadsItsOwnHistoryAndNeverAnotherOne() {
        var own=jdbc.queryForObject("SELECT public_id FROM paroisse WHERE id=?",UUID.class,first);
        var other=jdbc.queryForObject("SELECT public_id FROM paroisse WHERE id=?",UUID.class,second);
        for(UUID parish : java.util.List.of(own,other)) audit.record("PAYOUT_REQUESTED","PAYOUT",UUID.randomUUID(),parish,"montant=1");
        audit.record("USER_UPDATED","USER",UUID.randomUUID(),null,"hors paroisse");
        String visible="SELECT DISTINCT paroisse_public_id FROM administrative_audit_event";
        assertThat(scoped(first,false,()->jdbc.queryForList(visible,UUID.class))).containsExactly(own);
        assertThat(scoped(second,false,()->jdbc.queryForList(visible,UUID.class))).containsExactly(other);
        assertThat(scoped(null,false,()->jdbc.queryForList(visible,UUID.class))).isEmpty();
    }
    @Test void compositeForeignKeysRejectCrossParishEvenForOwner() {
        var type=jdbc.queryForObject("INSERT INTO type_demande(public_id,paroisse_id,type_principal,libelle) VALUES(?,?,'EUCHARISTIE','RLS') RETURNING id",Long.class,UUID.randomUUID(),first);
        var tariff=jdbc.queryForObject("INSERT INTO forfait_tarif(public_id,type_demande_id,code_forfait,nom_forfait,nature_forfait,montant_forfait) VALUES(?,?,?,'RLS','NORMALE',1000) RETURNING id",Long.class,UUID.randomUUID(),type,UUID.randomUUID().toString());
        assertThatThrownBy(()->jdbc.update("""
                INSERT INTO demande(public_id,code_suivie,paroisse_id,type_demande_id,forfait_tarif_id,
                nom_fidele,prenom_fidele,tel_fidele,intention,montant,statut_demande,statut_paiement,statut_validation)
                VALUES(?,?,?, ?,?,'Test','Test','000','Test',1000,'EN_ATTENTE','NON_PAYE','EN_ATTENTE')
                """,UUID.randomUUID(),UUID.randomUUID().toString(),second,type,tariff))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test void databaseSecurityStampTracksAccessAndCannotBeDecreased() {
        var id=UUID.randomUUID();
        var userId=jdbc.queryForObject("INSERT INTO users(public_id,nom,prenom,username,password,role,is_global,is_active) VALUES(?,'Test','Test',?,'test','SECRETAIRE',false,true) RETURNING id",Long.class,id,"stamp-"+id);
        long before=jdbc.queryForObject("SELECT token_version FROM users WHERE id=?",Long.class,userId);
        jdbc.update("INSERT INTO paroisse_access(public_id,user_id,paroisse_id,role_paroisse,active) VALUES(?,?,?,'SECRETAIRE',true)",UUID.randomUUID(),userId,first);
        long granted=jdbc.queryForObject("SELECT token_version FROM users WHERE id=?",Long.class,userId);
        assertThat(granted).isGreaterThan(before);
        jdbc.update("UPDATE paroisse_access SET active=false WHERE user_id=?",userId);
        long revoked=jdbc.queryForObject("SELECT token_version FROM users WHERE id=?",Long.class,userId);
        assertThat(revoked).isGreaterThan(granted);
        jdbc.update("UPDATE users SET token_version=0 WHERE id=?",userId);
        assertThat(jdbc.queryForObject("SELECT token_version FROM users WHERE id=?",Long.class,userId)).isEqualTo(revoked);
    }

    @Test void databaseAuditCapturesPasswordChangeWithoutSecretOrContactValues() {
        var id=UUID.randomUUID();
        var user=jdbc.queryForObject("INSERT INTO users(public_id,nom,prenom,username,password,role,is_global,is_active) VALUES(?,'PrivateName','PrivateFirstName',?,'initial-secret','SECRETAIRE',false,true) RETURNING id",Long.class,id,"native-audit-"+id);
        jdbc.update("UPDATE users SET password='new-private-secret' WHERE id=?",user);
        String json=jdbc.queryForObject("SELECT changes::text FROM administrative_audit_event WHERE target_public_id=? AND action='DB_UPDATE_USERS' ORDER BY id DESC LIMIT 1",String.class,id);
        assertThat(json).contains("password_changed").doesNotContain("initial-secret","new-private-secret","PrivateName","PrivateFirstName");
    }

}
