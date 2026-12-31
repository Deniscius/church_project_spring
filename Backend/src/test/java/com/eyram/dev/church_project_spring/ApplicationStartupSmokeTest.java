package com.eyram.dev.church_project_spring;

import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.audit.SecurityAuditRecorder;
import com.eyram.dev.church_project_spring.notifications.internal.MailOutbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

import com.eyram.dev.church_project_spring.business.entities.ForfaitTarif;
import com.eyram.dev.church_project_spring.business.entities.Horaire;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.entities.TypeDemande;
import com.eyram.dev.church_project_spring.business.entities.TypePaiement;
import com.eyram.dev.church_project_spring.business.entities.User;
import com.eyram.dev.church_project_spring.business.enums.JourSemaine;
import com.eyram.dev.church_project_spring.business.enums.ModePaiement;
import com.eyram.dev.church_project_spring.business.enums.NatureForfaitEnum;
import com.eyram.dev.church_project_spring.business.enums.StatutTenant;
import com.eyram.dev.church_project_spring.business.enums.UserRole;
import com.eyram.dev.church_project_spring.business.repositories.ForfaitTarifRepository;
import com.eyram.dev.church_project_spring.business.repositories.HoraireRepository;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.repositories.TypeDemandeRepository;
import com.eyram.dev.church_project_spring.business.repositories.TypePaiementRepository;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.business.service.tenant.TenantCatalogBootstrapService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

@org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.admin-seed.enabled=false",
                "app.rate-limit.auth-sensitive-per-minute=100",
                "app.tenant-catalog.backfill-on-startup=false",
                "app.demande.unpaid-auto-cancel-enabled=false",
                "app.demande.unpaid-reminder-enabled=false",
                "app.demande.celebration-reminder-enabled=false",
                "app.demande.celebration-auto-complete-enabled=false",
                "saspay.poll-delay-ms=3600000",
                "spring.flyway.repair-on-migrate=false"
        }
)
@EnabledIfEnvironmentVariable(named = "CI_POSTGRES_SMOKE", matches = "true")
class ApplicationStartupSmokeTest {

    @org.springframework.boot.test.context.TestConfiguration
    static class RuntimeRoleTransactions {
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        com.eyram.dev.church_project_spring.business.config.TenantJpaDialect restrictedHttpDialect() {
            return new com.eyram.dev.church_project_spring.business.config.TenantJpaDialect() {
                @Override public Object beginTransaction(jakarta.persistence.EntityManager em,
                        org.springframework.transaction.TransactionDefinition definition) throws java.sql.SQLException {
                    Object data=super.beginTransaction(em,definition);
                    if (org.springframework.web.context.request.RequestContextHolder.getRequestAttributes()!=null) {
                        em.unwrap(org.hibernate.Session.class).doWork(connection->{
                            try(var statement=connection.createStatement()){statement.execute("SET LOCAL ROLE ci_http_runtime");}
                        });
                    }
                    return data;
                }
            };
        }
    }

    @Autowired private com.eyram.dev.church_project_spring.audit.AdministrativeAuditService auditService;

    @Autowired private com.eyram.dev.church_project_spring.audit.SecurityAuditRecorder securityAudit;
    @Test void deniedAuditSurvivesBusinessRollback() {
        var request=java.util.UUID.randomUUID();
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status->{
            securityAudit.denied(403,"POST","/demandes/{id}",request);
            status.setRollbackOnly(); return null;
        });
        assertThat(jdbc.queryForObject("SELECT outcome FROM administrative_audit_event WHERE target_public_id=?",
                String.class,request)).isEqualTo("DENIED");
    }

    @Test
    void auditEventRollsBackWithBusinessTransaction() {
        var target = java.util.UUID.randomUUID();
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status -> {
            auditService.record("USER_UPDATED", "USER", target, null, "role change");
            // Flush is required to test the SQL write, rather than only the persistence context.
            entityManager.flush();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM administrative_audit_event WHERE target_public_id=?",
                    Long.class, target)).isEqualTo(1L);
            status.setRollbackOnly();
            return null;
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM administrative_audit_event WHERE target_public_id=?",
                Long.class, target)).isZero();
    }

    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager entityManager;

    @Test
    void databaseRejectsAuditUpdateDeleteAndTruncate() {
        for (String sql : java.util.List.of(
                "UPDATE administrative_audit_event SET details='changed'",
                "DELETE FROM administrative_audit_event",
                "TRUNCATE administrative_audit_event")) {
            var failure = org.junit.jupiter.api.Assertions.assertThrows(
                    org.springframework.dao.DataAccessException.class,
                    () -> new org.springframework.transaction.support.TransactionTemplate(transactionManager)
                            .execute(status -> {
                                // INSERT remains allowed; both it and the denied mutation roll back.
                                jdbc.update("""
                                        INSERT INTO administrative_audit_event
                                        (public_id,action,target_type,target_public_id,actor_username,actor_name)
                                        VALUES (?, 'TEST', 'USER', ?, 'SYSTEM', 'Test')
                                        """, java.util.UUID.randomUUID(), java.util.UUID.randomUUID());
                                jdbc.execute(sql);
                                return null;
                            }));
            assertThat(((java.sql.SQLException) failure.getMostSpecificCause()).getSQLState())
                    .isEqualTo("42501");
        }
    }

    private static final String USERNAME = "ci-platform-admin";
    private static final String PASSWORD = "CiStrongPassword-2026!";

    @Autowired private com.eyram.dev.church_project_spring.notifications.internal.MailOutbox mailOutbox;
    @Autowired private com.eyram.dev.church_project_spring.notifications.SmsProperties smsProperties;
    @Autowired private com.eyram.dev.church_project_spring.notifications.SmsService smsService;
    @Autowired private com.eyram.dev.church_project_spring.notifications.internal.SmsOutboxWorker smsWorker;

    @Test
    void outboxInsertRollsBackWithBusinessTransaction() {
        long before=jdbc.queryForObject("SELECT count(*) FROM mail_outbox",Long.class);
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status->{
            mailOutbox.enqueue("rollback@example.test","Subject","Body");
            status.setRollbackOnly();return null;
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM mail_outbox",Long.class)).isEqualTo(before);
    }

    @Test
    void syncCursorSerializesConcurrentCommits() throws Exception {
        long parish=jdbc.queryForObject("SELECT id FROM paroisse ORDER BY id LIMIT 1",Long.class);
        var first=java.util.UUID.randomUUID();var second=java.util.UUID.randomUUID();
        var held=new java.util.concurrent.CountDownLatch(1);var commit=new java.util.concurrent.CountDownLatch(1);
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try{
            var one=pool.submit(()->new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status->{
                jdbc.queryForObject("SELECT desktop_record_demand_change(?,?)",String.class,parish,first);
                long cursor=jdbc.queryForObject("SELECT revision FROM desktop_sync_clock WHERE parish_id=?",Long.class,parish);
                held.countDown();try{if(!commit.await(5,java.util.concurrent.TimeUnit.SECONDS))throw new IllegalStateException("test timeout");}catch(InterruptedException e){throw new IllegalStateException(e);}return cursor;
            }));
            assertThat(held.await(5,java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            var two=pool.submit(()->new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status->{
                jdbc.queryForObject("SELECT desktop_record_demand_change(?,?)",String.class,parish,second);
                return jdbc.queryForObject("SELECT revision FROM desktop_sync_clock WHERE parish_id=?",Long.class,parish);
            }));
            org.junit.jupiter.api.Assertions.assertThrows(java.util.concurrent.TimeoutException.class,()->two.get(150,java.util.concurrent.TimeUnit.MILLISECONDS));
            commit.countDown();
            assertThat(two.get(5,java.util.concurrent.TimeUnit.SECONDS)).isGreaterThan(one.get(5,java.util.concurrent.TimeUnit.SECONDS));
        }finally{
            commit.countDown();pool.shutdownNow();
            jdbc.update("DELETE FROM desktop_demand_change WHERE demand_public_id IN (?,?)",first,second);
        }
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void mailOutboxEncryptsRetriesAndErasesDeliveredPayload() throws Exception {
        mailOutbox.enqueue("outbox@example.test","Test","private-token-not-in-cleartext");
        var id=jdbc.queryForObject("SELECT id FROM mail_outbox ORDER BY created_at DESC LIMIT 1",java.util.UUID.class);
        byte[] payload=jdbc.queryForObject("SELECT payload FROM mail_outbox WHERE id=?",byte[].class,id);
        assertThat(new String(payload,StandardCharsets.ISO_8859_1)).doesNotContain("private-token","outbox@example.test");
        var first=mailOutbox.claim().stream().filter(m->m.id().equals(id)).findFirst().orElseThrow();
        assertThat(mailOutbox.decode(first).body()).isEqualTo("private-token-not-in-cleartext");
        var forged=new com.eyram.dev.church_project_spring.notifications.internal.MailOutbox.Claimed(java.util.UUID.randomUUID(),first.payload(),first.attempts(),first.token());
        org.junit.jupiter.api.Assertions.assertThrows(javax.crypto.AEADBadTagException.class,()->mailOutbox.decode(forged));
        assertThat(mailOutbox.claim()).noneMatch(m->m.id().equals(id));
        mailOutbox.failed(first,new IllegalStateException("sensitive-provider-error"));
        assertThat(jdbc.queryForObject("SELECT last_error FROM mail_outbox WHERE id=?",String.class,id)).isEqualTo("IllegalStateException");
        jdbc.update("UPDATE mail_outbox SET available_at=CURRENT_TIMESTAMP-INTERVAL '1 minute' WHERE id=?",id);
        var retry=mailOutbox.claim().stream().filter(m->m.id().equals(id)).findFirst().orElseThrow();
        assertThat(retry.attempts()).isEqualTo(2);
        mailOutbox.sent(first); // A previous lease cannot acknowledge a newer attempt.
        assertThat(jdbc.queryForObject("SELECT state FROM mail_outbox WHERE id=?",String.class,id)).isEqualTo("SENDING");
        mailOutbox.sent(retry);
        assertThat(jdbc.queryForObject("SELECT payload FROM mail_outbox WHERE id=?",byte[].class,id)).isNull();
    }

    @Autowired
    private org.springframework.context.ApplicationContext applicationContext;

    @Test
    void backendStartsWithoutLegacyPaymentConfigurationOrWebhookRoute() {
        assertThat(applicationContext.getEnvironment().getProperty("fedapay.enabled")).isNull();
        assertThat(applicationContext.getBeanDefinitionNames())
                .noneMatch(name -> name.toLowerCase(java.util.Locale.ROOT).contains("fedapay"));
        var mappings = applicationContext.getBean("requestMappingHandlerMapping",
                org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping.class);
        assertThat(mappings.getHandlerMethods().keySet())
                .noneMatch(mapping -> mapping.getPatternValues().contains("/webhooks/fedapay"));
    }

    @Autowired
    private TestRestTemplate restTemplate;
    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private ParoisseRepository paroisseRepository;
    @Autowired
    private TypeDemandeRepository typeDemandeRepository;
    @Autowired
    private ForfaitTarifRepository forfaitTarifRepository;
    @Autowired
    private HoraireRepository horaireRepository;
    @Autowired
    private TypePaiementRepository typePaiementRepository;
    @Autowired
    private TenantCatalogBootstrapService tenantCatalogBootstrapService;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Test
    void storagePlacementFollowsNewParishTransaction() {
        var id=java.util.UUID.randomUUID();
        new org.springframework.transaction.support.TransactionTemplate(transactionManager)
                .execute(
                        status -> {
                            jdbc.update(
                                    "INSERT INTO"
                                        + " paroisse(public_id,nom,adresse,doyenne_id,statut_tenant,is_active)"
                                        + " SELECT ?, 'CI storage', 'Test', id, 'ACTIVE', TRUE FROM"
                                        + " doyenne ORDER BY id LIMIT 1",
                                    id);
                            assertThat(
                                            jdbc.queryForObject(
                                                    "SELECT shard_key FROM parish_storage_placement"
                                                        + " WHERE parish_id=?",
                                                    String.class,
                                                    id))
                                    .isEqualTo("primary");
                            status.setRollbackOnly();
                            return null;
                        });
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM paroisse WHERE public_id=?", Long.class, id))
                .isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM parish_storage_placement WHERE parish_id=?",
                                Long.class,
                                id))
                .isZero();
    }

    private void assertIncrementalSync(Paroisse parish,String demandId,HttpHeaders headers)throws Exception{
        String base="/desktop/paroisses/"+parish.getPublicId();
        var state=restTemplate.exchange(base+"/sync/state",HttpMethod.GET,new HttpEntity<>(headers),String.class);
        assertThat(state.getStatusCode().value()).isEqualTo(200);
        long cursor=objectMapper.readTree(state.getBody()).path("cursor").asLong();
        var changes=restTemplate.exchange(base+"/sync/changes?after=0",HttpMethod.GET,new HttpEntity<>(headers),String.class);
        assertThat(changes.getStatusCode().value()).isEqualTo(200);
        var feed=objectMapper.readTree(changes.getBody());
        assertThat(feed.path("upserts").findValuesAsString("publicId")).contains(demandId);
        assertThat(feed.path("upserts").findValuesAsString("statutPaiement")).contains("PAYE");
        var synthetic=new java.util.ArrayList<java.util.UUID>();
        try{
            new org.springframework.transaction.support.TransactionTemplate(transactionManager).execute(status->{
                for(int i=0;i<101;i++){
                    var id=java.util.UUID.randomUUID();synthetic.add(id);
                    jdbc.queryForObject("SELECT desktop_record_demand_change(?,?)",String.class,parish.getId(),id);
                }
                return null;
            });
            var pageOne=objectMapper.readTree(restTemplate.exchange(base+"/sync/changes?after="+cursor,HttpMethod.GET,new HttpEntity<>(headers),String.class).getBody());
            assertThat(pageOne.path("deleted").size()).isEqualTo(100);
            assertThat(pageOne.path("hasMore").asBoolean()).isTrue();
            var pageTwo=objectMapper.readTree(restTemplate.exchange(base+"/sync/changes?after="+pageOne.path("cursor").asLong(),HttpMethod.GET,new HttpEntity<>(headers),String.class).getBody());
            assertThat(pageTwo.path("deleted").size()).isEqualTo(1);
            assertThat(pageTwo.path("hasMore").asBoolean()).isFalse();
        }finally{synthetic.forEach(id->jdbc.update("DELETE FROM desktop_demand_change WHERE demand_public_id=?",id));}
        try{
            jdbc.update("UPDATE demande SET status_del=true WHERE public_id=?",java.util.UUID.fromString(demandId));
            var removed=restTemplate.exchange(base+"/sync/changes?after="+cursor,HttpMethod.GET,new HttpEntity<>(headers),String.class);
            assertThat(removed.getStatusCode().value()).isEqualTo(200);
            assertThat(objectMapper.readTree(removed.getBody()).path("deleted").toString()).contains(demandId);
        }finally{jdbc.update("UPDATE demande SET status_del=false WHERE public_id=?",java.util.UUID.fromString(demandId));}
        var request=java.net.http.HttpRequest.newBuilder(java.net.URI.create(restTemplate.getRootUri()+base+"/events"))
            .header("Cookie",headers.getFirst(HttpHeaders.COOKIE)).header("Accept","text/event-stream").timeout(java.time.Duration.ofSeconds(10)).build();
        var response=java.net.http.HttpClient.newHttpClient().send(request,java.net.http.HttpResponse.BodyHandlers.ofInputStream());
        assertThat(response.statusCode()).isEqualTo(200);
        try(var reader=new java.io.BufferedReader(new java.io.InputStreamReader(response.body(),StandardCharsets.UTF_8))){
            var event=new StringBuilder();String line;
            while((line=reader.readLine())!=null&&!line.isEmpty())event.append(line).append('\n');
            assertThat(event.toString()).contains("event:revision","data:").doesNotContain("nomFidele");
        }
    }

    private void assertTenantObjectIsolation(Paroisse target,String demandId,HttpHeaders adminHeaders)throws Exception{
        // Real cookie-authenticated HTTP requests: knowing another tenant's UUID grants no access.
        var other=new Paroisse();
        other.setNom("CI IDOR isolated parish");
        other.setAdresse("Test");
        other.setDoyenne(target.getDoyenne());other.appliquerStatut(StatutTenant.ACTIVE);other=paroisseRepository.save(other);
        var user=new User();
        user.setNom("Local");
        user.setPrenom("IDOR");
        user.setUsername("ci-idor-secretary");
        user.setEmail("ci-idor@example.test");
        user.setPassword(passwordEncoder.encode(PASSWORD));user.setRole(UserRole.SECRETAIRE);user.setIsGlobal(false);user.setIsActive(true);user.setStatusDel(false);user=userRepository.save(user);
        jdbc.update(
                "INSERT INTO"
                    + " paroisse_access(public_id,user_id,paroisse_id,role_paroisse,active,status_del)"
                    + " VALUES (?,?,?,'SECRETAIRE',true,false)",
                java.util.UUID.randomUUID(),
                user.getId(),
                other.getId());
        var loginHeaders=new HttpHeaders();loginHeaders.setContentType(MediaType.APPLICATION_JSON);
        var login =
                restTemplate.postForEntity(
                        "/auth/login",
                        new HttpEntity<>(
                                Map.of("username", "ci-idor-secretary", "password", PASSWORD),
                                loginHeaders),
                        String.class);
        assertThat(login.getStatusCode().value()).isEqualTo(200);
        var headers=new HttpHeaders();
        headers.set(
                HttpHeaders.COOKIE,
                sessionCookie(login).split(";", 2)[0]);
        headers.setOrigin("http://localhost:5173");
        headers.set("X-Requested-With", "XMLHttpRequest");
        headers.setContentType(MediaType.APPLICATION_JSON);
        // Prime the target's real caches as an authorized user before the cross-tenant reads.
        for(String path:java.util.List.of("/demandes/paroisse/"+target.getPublicId()+"?page=0&size=20", "/demandes/paroisse/"+target.getPublicId()+"/stats", "/demandes/paroisse/"+target.getPublicId()+"/impayees-proches?page=0&size=10")){
            assertThat(restTemplate.exchange(path,HttpMethod.GET,new HttpEntity<>(adminHeaders),String.class).getStatusCode().value()).isEqualTo(200);
        }
        var allowed =
                restTemplate.exchange(
                        "/desktop/paroisses/" + other.getPublicId() + "/receipt-branding",
                        HttpMethod.GET,
                        new HttpEntity<>(headers),
                        String.class);
        assertThat(allowed.getStatusCode().value()).isEqualTo(200);
        var deniedBranding =
                restTemplate.exchange(
                        "/desktop/paroisses/" + target.getPublicId() + "/receipt-branding",
                        HttpMethod.GET,
                        new HttpEntity<>(headers),
                        String.class);
        assertThat(deniedBranding.getStatusCode().value()).isIn(403,404);assertThat(deniedBranding.getBody()).doesNotContain(target.getNom());
        var deniedRead =
                restTemplate.exchange(
                        "/demandes/" + demandId,
                        HttpMethod.GET,
                        new HttpEntity<>(headers),
                        String.class);
        assertThat(deniedRead.getStatusCode().value()).isIn(403,404);
        for(String path:java.util.List.of("/demandes/paroisse/"+target.getPublicId()+"?page=0&size=20", "/demandes/paroisse/"+target.getPublicId()+"/stats", "/demandes/paroisse/"+target.getPublicId()+"/impayees-proches?page=0&size=10")){
            assertThat(restTemplate.exchange(path,HttpMethod.GET,new HttpEntity<>(headers),String.class).getStatusCode().value()).isIn(403,404);
        }
        assertThat(
                        restTemplate
                                .exchange(
                                        "/desktop/paroisses/" + target.getPublicId() + "/revision",
                                        HttpMethod.GET,
                                        new HttpEntity<>(headers),
                                        String.class)
                                .getStatusCode()
                                .value())
                .isIn(403, 404);
        var deniedWrite =
                restTemplate.exchange("/desktop/paroisses/"+target.getPublicId()+"/sync/changes?after=0",HttpMethod.GET,new HttpEntity<>(headers),String.class);
        assertThat(deniedWrite.getStatusCode().value()).isIn(403,404);
        assertThat(restTemplate.exchange("/desktop/paroisses/"+target.getPublicId()+"/sync/state",HttpMethod.GET,new HttpEntity<>(headers),String.class).getStatusCode().value()).isIn(403,404);
        assertThat(restTemplate.exchange("/desktop/paroisses/"+target.getPublicId()+"/events",HttpMethod.GET,new HttpEntity<>(headers),String.class).getStatusCode().value()).isIn(403,404);
        deniedWrite =
                restTemplate.exchange(
                        "/demandes/" + demandId + "/intention",
                        HttpMethod.PATCH,
                        new HttpEntity<>(
                                Map.of(
                                        "intention",
                                        "Tentative de modification par une autre paroisse"),
                                headers),
                        String.class);
        assertThat(deniedWrite.getStatusCode().value()).isIn(403,404);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT intention FROM demande WHERE public_id=?",
                                String.class,
                                java.util.UUID.fromString(demandId)))
                .isEqualTo("Action de grâce pour le parcours automatisé");
    }

    @BeforeEach
    void ensurePlatformUserExists() {
        jdbc.execute("""
                DO $$ BEGIN IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname='ci_http_runtime') THEN
                    CREATE ROLE ci_http_runtime NOLOGIN NOSUPERUSER NOBYPASSRLS NOCREATEROLE;
                END IF; END $$
                """);
        jdbc.execute("GRANT USAGE ON SCHEMA public TO ci_http_runtime");
        jdbc.execute("GRANT SELECT,INSERT,UPDATE,DELETE ON ALL TABLES IN SCHEMA public TO ci_http_runtime");
        jdbc.execute("GRANT USAGE,SELECT ON ALL SEQUENCES IN SCHEMA public TO ci_http_runtime");
        jdbc.execute("REVOKE UPDATE,DELETE,TRUNCATE ON administrative_audit_event FROM ci_http_runtime");
        if (!userRepository.existsByUsernameIgnoreCaseAndStatusDelFalse(USERNAME)) {
            User user = new User();
            user.setNom("Administrateur");
            user.setPrenom("CI");
            user.setUsername(USERNAME);
            user.setEmail("ci-admin@example.test");
            user.setPassword(passwordEncoder.encode(PASSWORD));
            user.setRole(UserRole.SUPER_ADMIN);
            user.setIsGlobal(true);
            user.setIsActive(true);
            user.setStatusDel(false);
            userRepository.save(user);
        }
    }


    @Test
    void publicDemandCanBeCreatedAndTrackedWithoutExposingClearContactData() throws Exception {
        Paroisse parish = paroisseRepository
                .findAllByStatusDelFalseAndIsSystemFalseOrderByNomAsc()
                .stream()
                .findFirst()
                .orElseThrow();
        parish.appliquerStatut(StatutTenant.ACTIVE);
        paroisseRepository.save(parish);
        tenantCatalogBootstrapService.seedDefaultsIfEmpty(parish);

        Horaire schedule = horaireRepository
                .findByParoisseAndIsActiveTrueAndStatusDelFalseAndDateSpecifiqueIsNull(parish)
                .stream()
                .filter(value -> value.getJourSemaine() != JourSemaine.DIMANCHE)
                .findFirst()
                .orElseThrow();

        TypeDemande requestType = typeDemandeRepository
                .findByParoisseAndStatusDelFalse(parish)
                .stream()
                .filter(value -> Boolean.TRUE.equals(value.getIsActive()))
                .filter(value -> value.getJoursCelebrationAutorises().isEmpty()
                        || value.getJoursCelebrationAutorises().contains(schedule.getJourSemaine()))
                .filter(value -> forfaitTarifRepository
                        .findByTypeDemandeAndIsActiveTrueAndStatusDelFalse(value)
                        .stream()
                        .anyMatch(price -> Integer.valueOf(1).equals(price.getNombreCelebration())
                                && price.getNatureForfait() == NatureForfaitEnum.NORMALE
                                && (price.getJoursCelebrationAutorises().isEmpty()
                                || price.getJoursCelebrationAutorises().contains(schedule.getJourSemaine()))))
                .findFirst()
                .orElseThrow();

        ForfaitTarif price = forfaitTarifRepository
                .findByTypeDemandeAndIsActiveTrueAndStatusDelFalse(requestType)
                .stream()
                .filter(value -> Integer.valueOf(1).equals(value.getNombreCelebration()))
                .filter(value -> value.getNatureForfait() == NatureForfaitEnum.NORMALE)
                .filter(value -> value.getJoursCelebrationAutorises().isEmpty()
                        || value.getJoursCelebrationAutorises().contains(schedule.getJourSemaine()))
                .findFirst()
                .orElseThrow();

        TypePaiement paymentType = typePaiementRepository
                .findByModeAndStatusDelFalse(ModePaiement.ESPECES)
                .orElseThrow();

        LocalDate celebrationDate = LocalDate.now().plusDays(30);
        while (JourSemaine.fromDayOfWeek(celebrationDate.getDayOfWeek()) != schedule.getJourSemaine()) {
            celebrationDate = celebrationDate.plusDays(1);
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("intention", "Action de grâce pour le parcours automatisé");
        payload.put("nomFidele", "Testeur");
        payload.put("prenomFidele", "CI");
        payload.put("telFidele", "+22890123456");
        payload.put("emailFidele", "fidele-ci@example.test");
        payload.put("dateDebut", celebrationDate.toString());
        payload.put("joursConsecutifs", false);
        payload.put("paroissePublicId", parish.getPublicId());
        payload.put("typeDemandePublicId", requestType.getPublicId());
        payload.put("forfaitTarifPublicId", price.getPublicId());
        payload.put("horairePublicId", schedule.getPublicId());
        payload.put("typePaiementPublicId", paymentType.getPublicId());

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        // Espèces : refusées depuis le site public, réservées au secrétariat.
        ResponseEntity<String> publicCash = restTemplate.postForEntity(
                "/demandes",
                new HttpEntity<>(payload, headers),
                String.class
        );
        assertThat(publicCash.getStatusCode().is4xxClientError()).isTrue();
        assertThat(publicCash.getBody()).contains("auprès du secrétariat");

        Map<String, Object> cashPayload = new LinkedHashMap<>(payload);
        cashPayload.put("telFidele", "+22890123458");
        payload.put("typePaiementPublicId", typePaiementRepository
                .findByModeAndStatusDelFalse(ModePaiement.FLOOZ).orElseThrow().getPublicId());
        ResponseEntity<String> creation = restTemplate.postForEntity(
                "/demandes",
                new HttpEntity<>(payload, headers),
                String.class
        );

        assertThat(creation.getStatusCode().value()).isEqualTo(201);
        JsonNode created = objectMapper.readTree(creation.getBody());
        String trackingCode = created.path("codeSuivie").asString("");
        assertThat(trackingCode).matches("^MS-[A-Z0-9]+-[A-Z0-9]{10}$");
        assertThat(created.path("facturePublicId").asString("")).isNotBlank();

        ResponseEntity<String> tracking =
                restTemplate.getForEntity("/demandes/code/" + trackingCode, String.class);

        assertThat(tracking.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(tracking.getBody())
                .contains(trackingCode)
                .doesNotContain("+22890123456")
                .doesNotContain("fidele-ci@example.test");

        ResponseEntity<String> phoneLookup = restTemplate.postForEntity(
                "/demandes/suivi/par-telephone",
                new HttpEntity<>(Map.of("telephone", "+22890123456"), headers),
                String.class
        );

        assertThat(phoneLookup.getStatusCode().is2xxSuccessful()).isTrue();
        // Le code part par e-mail : rien à l'écran, ni même si ce numéro est connu.
        ResponseEntity<String> unknownPhone = restTemplate.postForEntity(
                "/demandes/suivi/par-telephone",
                new HttpEntity<>(Map.of("telephone", "+22899999999"), headers),
                String.class
        );
        assertThat(unknownPhone.getBody()).isEqualTo(phoneLookup.getBody());
        assertThat(phoneLookup.getBody())
                .doesNotContain(trackingCode)
                .doesNotContain("+22890123456")
                .doesNotContain("fidele-ci@example.test")
                .doesNotContain("Action de grâce")
                .doesNotContain("Testeur");

        HttpHeaders loginHeaders = new HttpHeaders();
        loginHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> login = restTemplate.postForEntity(
                "/auth/login",
                new HttpEntity<>(
                        Map.of("username", USERNAME, "password", PASSWORD),
                        loginHeaders
                ),
                String.class
        );
        String setCookie = sessionCookie(login);
        assertThat(setCookie).isNotBlank();

        HttpHeaders adminHeaders = new HttpHeaders();
        adminHeaders.set(HttpHeaders.COOKIE, setCookie.split(";", 2)[0]);
        adminHeaders.setOrigin("http://localhost:5173");
        adminHeaders.set("X-Requested-With", "XMLHttpRequest");
        adminHeaders.setContentType(MediaType.APPLICATION_JSON);
        String demandPublicId = created.path("publicId").asString("");
        assertTenantObjectIsolation(parish, demandPublicId,adminHeaders);

        // Même l'administrateur de la plateforme ne traite pas une demande : c'est le travail du secrétariat.
        assertThat(restTemplate.postForEntity("/demandes", new HttpEntity<>(cashPayload, adminHeaders), String.class)
                .getStatusCode().is4xxClientError()).isTrue();
        assertThat(restTemplate.exchange("/details-paiement/caisse/" + demandPublicId, HttpMethod.POST,
                new HttpEntity<>(adminHeaders), String.class).getStatusCode().value()).isEqualTo(403);
        HttpHeaders cashHeaders = parishSession("ci-counter-secretary", UserRole.SECRETAIRE, parish);

        ResponseEntity<String> counterCreation = restTemplate.postForEntity(
                "/demandes",
                new HttpEntity<>(cashPayload, cashHeaders),
                String.class
        );
        assertThat(counterCreation.getStatusCode().value()).isEqualTo(201);
        assertThat(objectMapper.readTree(counterCreation.getBody()).path("enregistreParNom").asString("")).isEqualTo("CI Local");
        assertThat(created.has("enregistreParNom")).isFalse();

        assertThat(created.path("natureForfait").asString("")).isEqualTo("NORMALE");
        assertThat(created.path("validationRequise").asBoolean()).isFalse();
        assertThat(created.path("statutValidation").asString("")).isEqualTo("VALIDEE");
        assertThat(created.path("statutDemande").asString("")).isEqualTo("VALIDEE");
        assertThat(created.path("paiementDisponible").asBoolean()).isTrue();

        ResponseEntity<String> cashPayment = restTemplate.exchange(
                "/details-paiement/caisse/" + demandPublicId,
                HttpMethod.POST,
                new HttpEntity<>(cashHeaders),
                String.class
        );

        assertThat(cashPayment.getStatusCode().is2xxSuccessful()).isTrue();
        assertIncrementalSync(parish,demandPublicId,cashHeaders);
        JsonNode paid = objectMapper.readTree(cashPayment.getBody());
        assertThat(paid.path("statutPaiement").asString("")).isEqualTo("PAYE");
        assertThat(paid.path("modePaiement").asString("")).isEqualTo("ESPECES");
        assertThat(paid.path("provider").asString("")).isEqualTo("CAISSE_LOCALE");
        assertThat(paid.path("facturePublicId").asString(""))
                .isEqualTo(created.path("facturePublicId").asString(""));

        ResponseEntity<String> duplicateCashPayment = restTemplate.exchange(
                "/details-paiement/caisse/" + demandPublicId,
                HttpMethod.POST,
                new HttpEntity<>(cashHeaders),
                String.class
        );

        assertThat(duplicateCashPayment.getStatusCode().is4xxClientError()).isTrue();
        assertThat(duplicateCashPayment.getBody()).contains("déjà payée");

        ResponseEntity<String> paidTracking =
                restTemplate.getForEntity("/demandes/code/" + trackingCode, String.class);
        assertThat(paidTracking.getBody()).contains("\"statutPaiement\":\"PAYE\"");

        ResponseEntity<byte[]> receipt =
                restTemplate.getForEntity(
                        "/demandes/code/" + trackingCode + "/recu.pdf", byte[].class);
        assertThat(receipt.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(receipt.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(receipt.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains("recu-" + trackingCode + ".pdf");
        assertThat(receipt.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL))
                .isEqualTo("no-store, private");
        assertThat(new String(receipt.getBody(), 0, 5, StandardCharsets.US_ASCII))
                .isEqualTo("%PDF-");

        HttpHeaders sheetHeaders = new HttpHeaders();
        sheetHeaders.set(HttpHeaders.COOKIE, setCookie.split(";", 2)[0]);
        ResponseEntity<byte[]> celebrationSheet = restTemplate.exchange(
                "/celebrations/paroisse/" + parish.getPublicId()
                        + "/feuille.pdf?date=" + celebrationDate,
                HttpMethod.GET,
                new HttpEntity<>(sheetHeaders),
                byte[].class
        );
        assertThat(celebrationSheet.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(celebrationSheet.getHeaders().getContentType())
                .isEqualTo(MediaType.APPLICATION_PDF);
        assertThat(celebrationSheet.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains("feuille-intentions-" + celebrationDate + ".pdf");
        assertThat(celebrationSheet.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL))
                .isEqualTo("no-store, private");
        assertThat(new String(celebrationSheet.getBody(), 0, 5, StandardCharsets.US_ASCII))
                .isEqualTo("%PDF-");

        // Desktop offline replay: create once even after repeated/concurrent submissions.
        payload.put("telFidele", "+22890123457");
        payload.put("typePaiementPublicId", paymentType.getPublicId());
        String operationId = java.util.UUID.randomUUID().toString();
        Map<String, Object> operation =
                Map.of("operationId", operationId, "kind", "CREATE_DEMANDE", "payload", payload);
        var onlineDesktopPayload=new LinkedHashMap<>(payload);
        onlineDesktopPayload.put("typePaiementPublicId",typePaiementRepository.findByModeAndStatusDelFalse(ModePaiement.FLOOZ).orElseThrow().getPublicId());
        var deniedDesktopPayment=restTemplate.postForEntity("/desktop/operations",new HttpEntity<>(Map.of("operationId",java.util.UUID.randomUUID().toString(),"kind","CREATE_DEMANDE","payload",onlineDesktopPayload),cashHeaders),String.class);
        assertThat(deniedDesktopPayment.getStatusCode().value()).isEqualTo(409);
        assertThat(deniedDesktopPayment.getBody()).contains("seul le paiement en espèces");
        var desktopCreated =
                restTemplate.postForEntity(
                        "/desktop/operations",
                        new HttpEntity<>(operation, cashHeaders),
                        String.class);
        assertThat(desktopCreated.getStatusCode().value()).isEqualTo(200);
        JsonNode desktopDemand=objectMapper.readTree(desktopCreated.getBody());
        assertThat(
                        jdbc.queryForObject(
                                "SELECT shard_key FROM parish_storage_placement WHERE parish_id=?",
                                String.class,
                                parish.getPublicId()))
                .isEqualTo("primary");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () ->
                                jdbc.update(
                                        "UPDATE parish_storage_placement SET"
                                            + " shard_key='unconfigured' WHERE parish_id=?",
                                        parish.getPublicId()))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM paroisse p WHERE NOT EXISTS (SELECT 1 FROM"
                                    + " parish_storage_placement s WHERE s.parish_id=p.public_id)",
                                Long.class))
                .isZero();
        jdbc.update("DELETE FROM parish_storage_placement WHERE parish_id=?",parish.getPublicId());
        try {
            var unavailablePlacement =
                    restTemplate.postForEntity(
                            "/desktop/operations",
                            new HttpEntity<>(operation, cashHeaders),
                            String.class);
            assertThat(unavailablePlacement.getStatusCode().value()).isEqualTo(503);
        } finally {
            jdbc.update(
                    "INSERT INTO parish_storage_placement(parish_id) VALUES (?)",
                    parish.getPublicId());
        }
        var branding =
                restTemplate.exchange(
                        "/desktop/paroisses/" + parish.getPublicId() + "/receipt-branding",
                        HttpMethod.GET,
                        new HttpEntity<>(cashHeaders),
                        String.class);
        assertThat(branding.getStatusCode().value()).isEqualTo(200);
        assertThat(objectMapper.readTree(branding.getBody()).path("nom").asString(""))
                .isEqualTo(parish.getNom());
        assertThat(branding.getBody()).doesNotContain("ibanOrRib", "nomBanque");
        String revisionUrl="/desktop/paroisses/"+parish.getPublicId()+"/revision";
        var revision=restTemplate.exchange(revisionUrl,HttpMethod.GET,new HttpEntity<>(cashHeaders),String.class);
        assertThat(revision.getStatusCode().value()).isEqualTo(200);
        String revisionValue = objectMapper.readTree(revision.getBody()).path("revision").asString("");
        assertThat(revisionValue).matches("[a-f0-9]{64}");
        var conditional=new HttpHeaders();conditional.putAll(cashHeaders);conditional.setIfNoneMatch(revision.getHeaders().getETag());
        assertThat(restTemplate.exchange(revisionUrl,HttpMethod.GET,new HttpEntity<>(conditional),String.class).getStatusCode().value()).isEqualTo(304);
        jdbc.update(
                "UPDATE horaire SET updated_at=CURRENT_TIMESTAMP WHERE paroisse_id=?",
                parish.getId());
        var revised=restTemplate.exchange(revisionUrl,HttpMethod.GET,new HttpEntity<>(conditional),String.class);
        assertThat(revised.getStatusCode().value()).isEqualTo(200);
        assertThat(objectMapper.readTree(revised.getBody()).path("revision").asString(""))
                .isNotEqualTo(revisionValue);
        var anonymousBranding =
                restTemplate.getForEntity(
                        "/desktop/paroisses/" + parish.getPublicId() + "/receipt-branding",
                        String.class);
        assertThat(anonymousBranding.getStatusCode().is4xxClientError()).isTrue();
        String localReference="MSL-"+operationId.toUpperCase(java.util.Locale.ROOT);
        assertThat(desktopDemand.path("localReference").asString("")).isEqualTo(localReference);
        var localTracking =
                restTemplate.getForEntity(
                        "/demandes/code/" + localReference.toLowerCase(java.util.Locale.ROOT),
                        String.class);
        assertThat(localTracking.getStatusCode().value()).isEqualTo(200);
        assertThat(objectMapper.readTree(localTracking.getBody()).path("codeSuivie").asString(""))
                .isEqualTo(desktopDemand.path("codeSuivie").asString(""));
        // Simulate a V31 response: upgrade/replay backfills its reference without recreating the demand.
        jdbc.update("DELETE FROM desktop_tracking_reference WHERE reference=?",localReference);
        var legacy=(tools.jackson.databind.node.ObjectNode)desktopDemand.deepCopy();
        legacy.remove("localReference");
        jdbc.update(
                "UPDATE desktop_operation SET response=? WHERE operation_id=?",
                legacy.toString(),
                java.util.UUID.fromString(operationId));
        var replay =
                restTemplate.postForEntity(
                        "/desktop/operations",
                        new HttpEntity<>(operation, cashHeaders),
                        String.class);
        assertThat(replay.getStatusCode().value()).isEqualTo(200);
        assertThat(objectMapper.readTree(replay.getBody())).isEqualTo(desktopDemand);
        HttpHeaders colleagueHeaders = parishSession("ci-colleague", UserRole.SECRETAIRE, parish);
        var colleagueReplay =
                restTemplate.postForEntity(
                        "/desktop/operations",
                        new HttpEntity<>(operation, colleagueHeaders),
                        String.class);
        assertThat(colleagueReplay.getStatusCode().value()).isEqualTo(200);assertThat(objectMapper.readTree(colleagueReplay.getBody())).isEqualTo(desktopDemand);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM desktop_operation WHERE parish_id=? AND"
                                    + " operation_id=?",
                                Long.class,
                                parish.getPublicId(),
                                java.util.UUID.fromString(operationId)))
                .isEqualTo(1L);
        var changed=new LinkedHashMap<>(payload);
        changed.put("intention", "Une autre intention après le premier envoi");
        var conflict =
                restTemplate.postForEntity(
                        "/desktop/operations",
                        new HttpEntity<>(
                                Map.of(
                                        "operationId",
                                        operationId,
                                        "kind",
                                        "CREATE_DEMANDE",
                                        "payload",
                                        changed),
                                cashHeaders),
                        String.class);
        assertThat(conflict.getStatusCode().value()).isEqualTo(409);
        var anonymous =
                restTemplate.postForEntity(
                        "/desktop/operations", new HttpEntity<>(operation, headers), String.class);
        assertThat(anonymous.getStatusCode().value()).isEqualTo(401);

        String cashId=java.util.UUID.randomUUID().toString();
        var wrongCash =
                Map.of(
                        "operationId",
                        cashId,
                        "kind",
                        "CASH_PAYMENT",
                        "payload",
                        Map.of(
                                "demandePublicId",
                                desktopDemand.path("publicId").asString(""),
                                "expectedMontant",
                                desktopDemand.path("montant").asInt() + 1));
        var wrongAmount =
                restTemplate.postForEntity(
                        "/desktop/operations",
                        new HttpEntity<>(wrongCash, cashHeaders),
                        String.class);
        assertThat(wrongAmount.getStatusCode().value()).isEqualTo(409);
        var cashOperation =
                Map.of(
                        "operationId",
                        cashId,
                        "kind",
                        "CASH_PAYMENT",
                        "payload",
                        Map.of(
                                "demandePublicId",
                                desktopDemand.path("publicId").asString(""),
                                "expectedMontant",
                                desktopDemand.path("montant").asInt()));
        // The rejected transaction was rolled back: the same ID can now be claimed successfully.
        var first =
                java.util.concurrent.CompletableFuture.supplyAsync(
                        () ->
                                restTemplate.postForEntity(
                                        "/desktop/operations",
                                        new HttpEntity<>(cashOperation, cashHeaders),
                                        String.class));
        var second =
                java.util.concurrent.CompletableFuture.supplyAsync(
                        () ->
                                restTemplate.postForEntity(
                                        "/desktop/operations",
                                        new HttpEntity<>(cashOperation, cashHeaders),
                                        String.class));
        var firstPaid=first.get(30,java.util.concurrent.TimeUnit.SECONDS);
        var secondPaid=second.get(30,java.util.concurrent.TimeUnit.SECONDS);
        assertThat(firstPaid.getStatusCode().value()).isEqualTo(200);
        assertThat(secondPaid.getStatusCode().value()).isEqualTo(200);
        assertThat(objectMapper.readTree(firstPaid.getBody()).path("statutPaiement").asString(""))
                .isEqualTo("PAYE");
        assertThat(objectMapper.readTree(secondPaid.getBody())).isEqualTo(objectMapper.readTree(firstPaid.getBody()));
        var colleagueCashReplay =
                restTemplate.postForEntity(
                        "/desktop/operations",
                        new HttpEntity<>(cashOperation, colleagueHeaders),
                        String.class);
        assertThat(colleagueCashReplay.getStatusCode().value()).isEqualTo(200);assertThat(objectMapper.readTree(colleagueCashReplay.getBody())).isEqualTo(objectMapper.readTree(firstPaid.getBody()));
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM desktop_operation WHERE parish_id=? AND"
                                    + " operation_id=?",
                                Long.class,
                                parish.getPublicId(),
                                java.util.UUID.fromString(cashId)))
                .isEqualTo(1L);
        var localReceipt =
                restTemplate.getForEntity(
                        "/demandes/code/" + localReference + "/recu.pdf", byte[].class);
        assertThat(localReceipt.getStatusCode().value()).isEqualTo(200);
        assertThat(new String(localReceipt.getBody(), 0, 5, StandardCharsets.US_ASCII))
                .isEqualTo("%PDF-");
        try(var pdf=new com.lowagie.text.pdf.PdfReader(localReceipt.getBody())) {
            assertThat(
                            new com.lowagie.text.pdf.parser.PdfTextExtractor(pdf)
                                    .getTextFromPage(1)
                                    .replaceAll("\\s+", ""))
                    .contains(localReference)
                    .contains("EnregistréetencaisséparCILocal");
        }
        var localInvoice =
                restTemplate.getForEntity("/facture/code-suivie/" + localReference, String.class);
        assertThat(localInvoice.getStatusCode().value()).isEqualTo(200);
        assertSasPayHostedCheckout(payload,headers,adminHeaders,cashHeaders,parish);
    }

    @Autowired private com.eyram.dev.church_project_spring.business.config.SasPayProperties sasPayProperties;

    @Autowired
    private com.eyram.dev.church_project_spring.business.service.payment.saspay.SasPayCheckoutStore
            sasPayStore;

    @Autowired
    private com.eyram.dev.church_project_spring.business.service.payment.saspay.SasPayPaymentService
            sasPayPayments;

    private void assertSasPayHostedCheckout(
            Map<String, Object> original,
            HttpHeaders publicHeaders,
            HttpHeaders adminHeaders,
            HttpHeaders cashHeaders,
            Paroisse parish)
            throws Exception {
        var posted = new java.util.concurrent.ConcurrentHashMap<String, JsonNode>();
        var transactionSessions = new java.util.concurrent.ConcurrentHashMap<String, String>();
        var paid = new java.util.concurrent.atomic.AtomicBoolean(false);
        var wrongCurrency = new java.util.concurrent.atomic.AtomicBoolean(false);
        var creations = new java.util.concurrent.atomic.AtomicInteger();
        var creationAttempts = new java.util.concurrent.atomic.AtomicInteger();
        var failCreation = new java.util.concurrent.atomic.AtomicBoolean(false);
        var server =
                com.sun.net.httpserver.HttpServer.create(
                        new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/api/v1/",
                exchange -> {
                    assertThat(exchange.getRequestHeaders().getFirst("Authorization"))
                            .isEqualTo("Bearer sk_test_integration");
                    var response = objectMapper.createObjectNode();
                    JsonNode rates = null;
                    int status = 200;
                    String path = exchange.getRequestURI().getPath();
                    if (path.equals("/api/v1/checkout-sessions/")
                            && exchange.getRequestMethod().equals("POST")) {
                        creationAttempts.incrementAndGet();
                        if (failCreation.get()) {
                            byte[] failure = "{}".getBytes(StandardCharsets.UTF_8);
                            exchange.getResponseHeaders().set("Content-Type", "application/json");
                            exchange.sendResponseHeaders(503, failure.length);
                            exchange.getResponseBody().write(failure);
                            exchange.close();
                            return;
                        }
                        String id = java.util.UUID.randomUUID().toString();
                        var request = objectMapper.readTree(exchange.getRequestBody());
                        assertThat(request.path("amount").isTextual()).isTrue();
                        assertThat(request.path("fee_charge_mode").asString("")).isEqualTo("ADD_ON");
                        assertThat(request.path("metadata").path("missanye_reference").asString(""))
                                .isNotBlank();
                        posted.put(id, request);
                        creations.incrementAndGet();
                        response.put("id", id)
                                .put("checkout_url", "https://pay.saspay.me/checkout/" + id);
                        status = 201;
                    } else if (path.endsWith("/pricing/my-rates/")) {
                        rates = objectMapper.readTree("""
                                [{"country_code":"TG","network_code":"moov_tg","payin":{"available":true,"tiers":[
                                {"min_amount":"0.00","max_amount":null,"currency":"XOF","percent":"2.000","fixed":"0.00"}]}}]
                                """);;
                    } else if (path.contains("checkout-sessions/") && path.endsWith("/status/")) {
                        String id = path.split("/")[4];
                        String tx =
                                transactionSessions.entrySet().stream()
                                        .filter(e -> e.getValue().equals(id))
                                        .map(Map.Entry::getKey)
                                        .findFirst()
                                        .orElseGet(
                                                () -> {
                                                    String key =
                                                            java.util.UUID.randomUUID().toString();
                                                    transactionSessions.put(key, id);
                                                    return key;
                                                });
                        response.put("id", id)
                                .put("status", paid.get() ? "PAID" : "PENDING")
                                .put("transaction_status", paid.get() ? "SUCCESS" : "PENDING")
                                .put("transaction_id", tx);
                    } else if (path.contains("payments/") && path.endsWith("/verify/")) {
                        String id = path.split("/")[4];
                        var request = posted.get(transactionSessions.get(id));
                        var amount = new java.math.BigDecimal(request.path("amount").asString(""));
                        response.put("id", id)
                                .put("status", "SUCCESS")
                                .put("transaction_type", "PAIEMENT")
                                .put("flow_direction", "INBOUND")
                                .put("currency", wrongCurrency.get() ? "EUR" : "XOF")
                                .put("requested_amount", amount.toPlainString())
                                .put("net_amount", amount.toPlainString())
                                .put("client_fee", "37.50")
                                .put(
                                        "debited_amount",
                                        amount.add(new java.math.BigDecimal("37.50"))
                                                .toPlainString())
                                .put("fee_charge_mode", "ADD_ON");
                    } else {
                        status = 404;
                    }
                    byte[] bytes =
                            objectMapper.writeValueAsBytes(
                                    Map.of("success", true, "data", rates == null ? response : rates));
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(status, bytes.length);
                    exchange.getResponseBody().write(bytes);
                    exchange.close();
                });
        server.start();
        String previousUrl = sasPayProperties.getApiBaseUrl();
        try {
            sasPayProperties.setApiBaseUrl(
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1");
            sasPayProperties.setApiKey("sk_test_integration");
            sasPayProperties.setWebhookSecret("integration-signing-secret");
            sasPayProperties.setEnabled(true);
            var payload = new LinkedHashMap<>(original);
            payload.put(
                    "typePaiementPublicId",
                    typePaiementRepository
                            .findByModeAndStatusDelFalse(ModePaiement.FLOOZ)
                            .orElseThrow()
                            .getPublicId());
            payload.put("intention", "Paiement SasPay simulé pour vérifier les encaissements");
            payload.remove("emailFidele");
            var created =
                    restTemplate.postForEntity(
                            "/demandes", new HttpEntity<>(payload, publicHeaders), String.class);
            assertThat(created.getStatusCode().value()).isEqualTo(201);
            var demand = objectMapper.readTree(created.getBody());
            String code = demand.path("codeSuivie").asString("");
            String endpoint = "/paiements/checkout/" + code;
            var quote = restTemplate.getForEntity("/paiements/quote/" + code, String.class);
            // Frais SasPay compris dans le total annoncé, jamais dans le montant envoyé à SasPay.
            var announced = objectMapper.readTree(quote.getBody());
            int facture = announced.path("montantFacture").asInt();
            // Part plateforme fixe : 150 F CFA par demande, quel que soit le prix.
            assertThat(announced.path("montantFraisPlateforme").asInt()).isEqualTo(150);
            assertThat(objectMapper.readTree(restTemplate.getForEntity("/paiements/frais?montant=90000", String.class)
                    .getBody()).get(1).path("montantFraisPlateforme").asInt()).isEqualTo(150);
            int sousTotal = facture + announced.path("montantFraisPlateforme").asInt();
            int frais = (int) Math.ceil(sousTotal * 0.02);
            assertThat(announced.path("providerFeesPending").asBoolean()).isFalse();
            assertThat(announced.path("montantFraisAgregeateur").asInt()).isEqualTo(frais);
            assertThat(announced.path("montantCharge").asInt()).isEqualTo(sousTotal + frais);
            var estimate = objectMapper.readTree(
                    restTemplate.getForEntity("/paiements/frais?montant=" + facture, String.class).getBody());
            assertThat(estimate.get(1).path("mode").asString("")).isEqualTo("FLOOZ");
            assertThat(estimate.get(1).path("montantCharge").asInt()).isEqualTo(sousTotal + frais);
            assertThat(estimate.get(2).path("providerFeesPending").asBoolean()).isTrue();
            assertThat(restTemplate.getForEntity("/paiements/frais?montant=0", String.class)
                    .getStatusCode().is4xxClientError()).isTrue();
            assertThat(
                            restTemplate
                                    .postForEntity(
                                            endpoint,
                                            new HttpEntity<>(Map.of(), publicHeaders),
                                            String.class)
                                    .getStatusCode()
                                    .value())
                    .isEqualTo(409);
            var createOne =
                    java.util.concurrent.CompletableFuture.supplyAsync(
                            () ->
                                    restTemplate.postForEntity(
                                            endpoint,
                                            new HttpEntity<>(
                                                    Map.of("email", "payeur-ci@example.test"),
                                                    publicHeaders),
                                            String.class));
            var createTwo =
                    java.util.concurrent.CompletableFuture.supplyAsync(
                            () ->
                                    restTemplate.postForEntity(
                                            endpoint,
                                            new HttpEntity<>(
                                                    Map.of("email", "payeur-ci@example.test"),
                                                    publicHeaders),
                                            String.class));
            var opened = createOne.get(20, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(
                            createTwo
                                    .get(20, java.util.concurrent.TimeUnit.SECONDS)
                                    .getStatusCode()
                                    .value())
                    .isEqualTo(200);
            assertThat(opened.getStatusCode().value()).isEqualTo(200);
            var checkout = objectMapper.readTree(opened.getBody());
            assertThat(checkout.path("paymentUrl").asString(""))
                    .startsWith("https://pay.saspay.me/checkout/");
            assertThat(opened.getBody()).doesNotContain("sk_test", "integration-signing-secret");
            var reused =
                    restTemplate.postForEntity(
                            endpoint, new HttpEntity<>(Map.of(), publicHeaders), String.class);
            assertThat(reused.getStatusCode().value()).isEqualTo(200);
            assertThat(creations.get()).isEqualTo(1);
            assertThat(
                            restTemplate
                                    .postForEntity(
                                            "/details-paiement/caisse/"
                                                    + demand.path("publicId").asString(""),
                                            new HttpEntity<>(Map.of(), cashHeaders),
                                            String.class)
                                    .getStatusCode()
                                    .value())
                    .isEqualTo(409);
            // Aucun envoi réel : l'adresse ne répond pas, seul le dépôt dans la file est vérifié.
            smsProperties.setApiBaseUrl("http://127.0.0.1:9");
            smsProperties.setApiToken("cle-de-test");
            smsProperties.setEnabled(true);
            paid.set(true);
            wrongCurrency.set(true);
            var rejected =
                    restTemplate.postForEntity(
                            "/paiements/reconcile/" + code,
                            new HttpEntity<>(Map.of(), publicHeaders),
                            String.class);
            assertThat(rejected.getStatusCode().is4xxClientError()).isTrue();
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT statut_paiement FROM demande WHERE code_suivie=?",
                                    String.class,
                                    code))
                    .isEqualTo("EN_ATTENTE");
            wrongCurrency.set(false);
            var firstConfirm =
                    java.util.concurrent.CompletableFuture.supplyAsync(
                            () ->
                                    restTemplate.postForEntity(
                                            "/paiements/reconcile/" + code,
                                            new HttpEntity<>(Map.of(), publicHeaders),
                                            String.class));
            var secondConfirm =
                    java.util.concurrent.CompletableFuture.supplyAsync(
                            () ->
                                    restTemplate.postForEntity(
                                            "/paiements/reconcile/" + code,
                                            new HttpEntity<>(Map.of(), publicHeaders),
                                            String.class));
            var confirmed = firstConfirm.get(20, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(
                            secondConfirm
                                    .get(20, java.util.concurrent.TimeUnit.SECONDS)
                                    .getStatusCode()
                                    .value())
                    .isEqualTo(200);
            assertThat(confirmed.getStatusCode().value()).isEqualTo(200);
            assertThat(objectMapper.readTree(confirmed.getBody()).path("statutPaiement").asString(""))
                    .isEqualTo("PAYE");
            String tx = transactionSessions.keySet().iterator().next();
            var event =
                    objectMapper.writeValueAsBytes(
                            Map.of("event", "transaction.success", "data", Map.of("id", tx)));
            String timestamp = "" + java.time.Instant.now().getEpochSecond();
            var webhookHeaders = new HttpHeaders();
            webhookHeaders.setContentType(MediaType.APPLICATION_JSON);
            webhookHeaders.set("X-Webhook-Event", "transaction.success");
            webhookHeaders.set("X-Webhook-Timestamp", timestamp);
            var mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(
                    new javax.crypto.spec.SecretKeySpec(
                            "integration-signing-secret".getBytes(StandardCharsets.UTF_8),
                            "HmacSHA256"));
            mac.update((timestamp + ".").getBytes(StandardCharsets.UTF_8));
            webhookHeaders.set(
                    "X-Webhook-Signature", java.util.HexFormat.of().formatHex(mac.doFinal(event)));
            for (int i = 0; i < 2; i++)
                assertThat(
                                restTemplate
                                        .postForEntity(
                                                "/webhooks/saspay",
                                                new HttpEntity<>(event, webhookHeaders),
                                                String.class)
                                        .getStatusCode()
                                        .value())
                        .isEqualTo(200);
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM saspay_webhook_event WHERE"
                                        + " transaction_id=?",
                                    Long.class,
                                    java.util.UUID.fromString(tx)))
                    .isEqualTo(1L);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sms_message WHERE reference=?", Long.class, "PAID:" + code))
                    .isEqualTo(1L);
            // Un paiement confirmé deux fois ne rapporte qu'une part ; les espèces n'en rapportent aucune.
            var gains = objectMapper.readTree(restTemplate.exchange("/comptabilite/gains", HttpMethod.GET,
                    new HttpEntity<>(adminHeaders), String.class).getBody());
            for (String period : java.util.List.of("aujourdhui", "duMois", "depuisLeDebut")) {
                assertThat(gains.path(period).path("montant").asInt()).isEqualTo(150);
                assertThat(gains.path(period).path("nombre").asInt()).isEqualTo(1);
            }
            assertThat(gains.path("jours").size()).isEqualTo(1);
            assertThat(gains.path("paroisses").get(0).path("paroissePublicId").asString(""))
                    .isEqualTo(parish.getPublicId().toString());
            assertThat(objectMapper.readTree(restTemplate.exchange("/comptabilite/gains?mois=2020-01", HttpMethod.GET,
                    new HttpEntity<>(adminHeaders), String.class).getBody()).path("duMois").path("montant").asInt()).isZero();
            assertThat(restTemplate.getForEntity("/comptabilite/gains", String.class).getStatusCode().value()).isIn(401, 403);
            webhookHeaders.set("X-Webhook-Timestamp", "1");
            assertThat(
                            restTemplate
                                    .postForEntity(
                                            "/webhooks/saspay",
                                            new HttpEntity<>(event, webhookHeaders),
                                            String.class)
                                    .getStatusCode()
                                    .value())
                    .isEqualTo(401);
            restTemplate.postForEntity(
                    "/paiements/reconcile/" + code,
                    new HttpEntity<>(Map.of(), publicHeaders),
                    String.class);
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM ecriture_comptable WHERE"
                                        + " reference_externe=?",
                                    Long.class,
                                    "SASPAY:" + tx))
                    .isEqualTo(1L);
            var row =
                    jdbc.queryForMap(
                            "SELECT provider,provider_charged,provider_net,provider_fee FROM"
                                + " details_paiement dp JOIN facture f ON f.id=dp.facture_id JOIN"
                                + " demande d ON d.id=f.demande_id WHERE d.code_suivie=?",
                            code);
            assertThat(row.get("provider")).isEqualTo("SASPAY");
            assertThat((java.math.BigDecimal) row.get("provider_fee"))
                    .isEqualByComparingTo("37.50");
            var invoice = restTemplate.getForEntity("/facture/code-suivie/" + code, String.class);
            assertThat(
                            objectMapper
                                    .readTree(invoice.getBody())
                                    .path("reglement")
                                    .path("montantCharge")
                                    .decimalValue())
                    .isEqualByComparingTo((java.math.BigDecimal) row.get("provider_charged"));
            // Subscription creation uses SasPay too; repeated calls reuse the same checkout.
            assertThat(
                            restTemplate
                                    .postForEntity(
                                            "/comptabilite/abonnements/checkout/"
                                                    + parish.getPublicId(),
                                            new HttpEntity<>(Map.of(), cashHeaders),
                                            String.class)
                                    .getStatusCode()
                                    .value())
                    .isEqualTo(403);
            var accountant = new User();
            accountant.setNom("Comptable");
            accountant.setPrenom("SasPay CI");
            accountant.setUsername("ci-saspay-accountant");
            accountant.setEmail("saspay-accountant@example.test");
            accountant.setPassword(passwordEncoder.encode(PASSWORD));
            accountant.setRole(UserRole.COMPTABLE);
            accountant.setIsGlobal(true);
            accountant.setIsActive(true);
            accountant.setStatusDel(false);
            userRepository.save(accountant);
            var login =
                    restTemplate.postForEntity(
                            "/auth/login",
                            new HttpEntity<>(
                                    Map.of(
                                            "username",
                                            "ci-saspay-accountant",
                                            "password",
                                            PASSWORD),
                                    publicHeaders),
                            String.class);
            assertThat(login.getStatusCode().value()).isEqualTo(200);
            var financeHeaders = new HttpHeaders();
            financeHeaders.putAll(adminHeaders);
            financeHeaders.set(
                    HttpHeaders.COOKIE,
                    sessionCookie(login).split(";", 2)[0]);
            parish.setEmail("ci-saspay-parish@missanye.com");
            paroisseRepository.save(parish);
            paid.set(false);
            var sub =
                    restTemplate.postForEntity(
                            "/comptabilite/abonnements/checkout/" + parish.getPublicId(),
                            new HttpEntity<>(Map.of(), financeHeaders),
                            String.class);
            assertThat(sub.getStatusCode().value()).as(sub.getBody()).isEqualTo(200);
            var subscription = objectMapper.readTree(sub.getBody());
            assertThat(subscription.path("providerTransactionId").asString("")).startsWith("SASPAY:");
            var repeat =
                    restTemplate.postForEntity(
                            "/comptabilite/abonnements/checkout/" + parish.getPublicId(),
                            new HttpEntity<>(Map.of(), financeHeaders),
                            String.class);
            assertThat(repeat.getStatusCode().value()).isEqualTo(200);
            assertThat(creations.get()).isEqualTo(2);
            var local =
                    sasPayStore.latest(
                            "ABONNEMENT",
                            java.util.UUID.fromString(
                                    subscription.path("abonnementPublicId").asString("")));
            paid.set(true);
            sasPayPayments.refresh(local);
            var expiry =
                    jdbc.queryForObject(
                            "SELECT subscription_expires_at FROM paroisse WHERE public_id=?",
                            java.sql.Timestamp.class,
                            parish.getPublicId());
            sasPayPayments.refresh(local);
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT subscription_expires_at FROM paroisse WHERE"
                                        + " public_id=?",
                                    java.sql.Timestamp.class,
                                    parish.getPublicId()))
                    .isEqualTo(expiry);
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT activation_source FROM paroisse_abonnement WHERE"
                                        + " public_id=?",
                                    String.class,
                                    local.target()))
                    .isEqualTo("SASPAY");
            failCreation.set(true);
            var target = java.util.UUID.randomUUID();
            var txManager =
                    new org.springframework.transaction.support.TransactionTemplate(
                            transactionManager);
            var ambiguous =
                    txManager.execute(
                            t ->
                                    sasPayStore.start(
                                            "ABONNEMENT",
                                            target,
                                            2500,
                                            0,
                                            new LinkedHashMap<>(
                                                    Map.of(
                                                            "amount",
                                                            "2500.00",
                                                            "currency",
                                                            "XOF"))));
            assertThat(ambiguous.state()).isEqualTo("UNCERTAIN");
            int attempts = creationAttempts.get();
            var preserved =
                    txManager.execute(
                            t ->
                                    sasPayStore.start(
                                            "ABONNEMENT",
                                            target,
                                            2500,
                                            0,
                                            new LinkedHashMap<>(
                                                    Map.of(
                                                            "amount",
                                                            "2500.00",
                                                            "currency",
                                                            "XOF"))));
            assertThat(preserved.id()).isEqualTo(ambiguous.id());
            assertThat(creationAttempts.get()).isEqualTo(attempts);

        } finally {
            sasPayProperties.setEnabled(false);
            sasPayProperties.setApiKey("");
            sasPayProperties.setWebhookSecret("");
            smsProperties.setEnabled(false);
            sasPayProperties.setApiBaseUrl(previousUrl);
            server.stop(0);
        }
    }

    @Test void csrfGuardRefusalIsAlsoDurablyAudited() {
        var login=restTemplate.postForEntity("/auth/login",Map.of("username",USERNAME,"password",PASSWORD),String.class);
        assertThat(login.getStatusCode().value()).isEqualTo(200);
        var headers=new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set(HttpHeaders.COOKIE,sessionCookie(login).split(";",2)[0]);
        var denied=restTemplate.postForEntity("/auth/login",new HttpEntity<>(Map.of("username",USERNAME,"password",PASSWORD),headers),String.class);
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        var request=java.util.UUID.fromString(denied.getHeaders().getFirst("X-Request-ID"));
        assertThat(jdbc.queryForObject("SELECT outcome FROM administrative_audit_event WHERE target_public_id=? AND action='ACCESS_DENIED'",String.class,request)).isEqualTo("DENIED");
    }

    @Test void securityRevocationIsImmediateEvenWithWarmAuthenticationCache() {
        var user=new User();
        user.setNom("Security"); user.setPrenom("Test");
        user.setUsername("ci-revoke-"+java.util.UUID.randomUUID());
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setRole(UserRole.COMPTABLE); user.setIsGlobal(true); user.setIsActive(true);
        user=userRepository.save(user);
        var login=restTemplate.postForEntity("/auth/login",Map.of("username",user.getUsername(),"password",PASSWORD),String.class);
        assertThat(login.getStatusCode().value()).isEqualTo(200);
        var headers=new HttpHeaders();
        headers.set(HttpHeaders.COOKIE,sessionCookie(login).split(";",2)[0]);
        assertThat(restTemplate.exchange("/auth/me",HttpMethod.GET,new HttpEntity<>(headers),String.class).getStatusCode().value()).isEqualTo(200);
        jdbc.update("UPDATE users SET is_active=false WHERE id=?",user.getId());
        assertThat(restTemplate.exchange("/auth/me",HttpMethod.GET,new HttpEntity<>(headers),String.class).getStatusCode().value()).isEqualTo(401);
        jdbc.update("UPDATE users SET is_active=true WHERE id=?",user.getId());
        var fresh=restTemplate.postForEntity("/auth/login",Map.of("username",user.getUsername(),"password",PASSWORD),String.class);
        assertThat(fresh.getStatusCode().value()).isEqualTo(200);
        headers.set(HttpHeaders.COOKIE,sessionCookie(fresh).split(";",2)[0]);
        assertThat(restTemplate.exchange("/auth/me",HttpMethod.GET,new HttpEntity<>(headers),String.class).getStatusCode().value()).isEqualTo(200);
    }

    @Test void globalAuditSupportsPaginationAndProtectedCsv() throws Exception {
        String action="TEST_PAGE_"+java.util.UUID.randomUUID();
        for(int i=0;i<3;i++) auditService.record(action,"USER",java.util.UUID.randomUUID(),null,"test");
        var login=restTemplate.postForEntity("/auth/login",Map.of("username",USERNAME,"password",PASSWORD),String.class);
        assertThat(login.getStatusCode().value()).isEqualTo(200);
        var headers=new HttpHeaders();
        headers.set(HttpHeaders.COOKIE,sessionCookie(login).split(";",2)[0]);
        var first=restTemplate.exchange("/administrative-audit/search?size=2&action="+action,HttpMethod.GET,new HttpEntity<>(headers),String.class);
        assertThat(first.getStatusCode().value()).isEqualTo(200);
        var body=objectMapper.readTree(first.getBody());
        assertThat(body.path("content").size()).isEqualTo(2);
        assertThat(body.path("totalElements").asInt()).isEqualTo(3);
        assertThat(body.path("last").asBoolean()).isFalse();
        var second=restTemplate.exchange("/administrative-audit/search?size=2&page=1&action="+action,HttpMethod.GET,new HttpEntity<>(headers),String.class);
        assertThat(objectMapper.readTree(second.getBody()).path("content").size()).isEqualTo(1);
        var csv=restTemplate.exchange("/administrative-audit/export?action="+action,HttpMethod.GET,new HttpEntity<>(headers),String.class);
        assertThat(csv.getStatusCode().value()).isEqualTo(200);
        assertThat(csv.getBody()).startsWith("eventId,date,action").contains(action);
        assertThat(csv.getHeaders().getCacheControl()).contains("no-store");
        assertThat(csv.getHeaders().getFirst("X-Export-Has-More")).isEqualTo("false");
        assertThat(restTemplate.getForEntity("/administrative-audit/export",String.class).getStatusCode().value()).isEqualTo(401);
    }

    /** La paroisse invite ; la chorale utilise le code ; la paroisse voit qu'elle est reliée. */
    @Test
    void aChoirShowsAsLinkedOnlyOnceItHasUsedItsCode(
            @Autowired com.eyram.dev.church_project_spring.business.service.ChoraleService choirs) throws Exception {
        var parish = isolatedParish("CI choir link");
        var admin = parishSession("ci-choir-admin", UserRole.ADMIN, parish);
        assertThat(write(HttpMethod.POST, parish, "/chorales", Map.of("nom", "Chorale CI"), admin)).isEqualTo(201);
        assertThat(write(HttpMethod.POST, parish, "/chorales", Map.of("nom", "Chorale CI seule"), admin)).isEqualTo(201);
        String url = "/paroisses/" + parish.getPublicId() + "/chorales";
        java.util.function.Supplier<tools.jackson.databind.JsonNode> list = () ->
                restTemplate.exchange(url, HttpMethod.GET, new HttpEntity<>(admin), tools.jackson.databind.JsonNode.class).getBody();
        String id = list.get().get(0).path("publicId").asString("");
        assertThat(list.get().get(0).path("linkedAt").isNull()).isTrue();

        var invitation = restTemplate.exchange("/chorales/" + id + "/invitations", HttpMethod.POST,
                new HttpEntity<>(admin), tools.jackson.databind.JsonNode.class).getBody();
        var token = Map.of("token", invitation.path("token").asString(""));
        String api = "/integrations/chorale-management/invitations/";
        assertThat(restTemplate.postForEntity(api + "resolve", token, String.class).getStatusCode().value()).isEqualTo(200);
        assertThat(list.get().get(0).path("linkedAt").isNull()).isTrue();
        assertThat(restTemplate.postForEntity(api + "consume", token, String.class).getStatusCode().value()).isEqualTo(200);
        assertThat(restTemplate.postForEntity(api + "consume", token, String.class).getStatusCode().value()).isEqualTo(404);

        assertThat(list.get().get(0).path("linkedAt").isNull()).isFalse();
        assertThat(list.get().get(1).path("linkedAt").isNull()).isTrue();
    }

    /** Planning, quêtes et vie pastorale : la règle globale /paroisses/** ne doit pas bloquer la paroisse. */
    @Test
    void parishRolesCanChangeOnlyTheirOwnParishScreens() throws Exception {
        var own = isolatedParish("CI write own");
        var foreign = isolatedParish("CI write foreign");
        var admin = parishSession("ci-write-admin", UserRole.ADMIN, own);
        var secretary = parishSession("ci-write-secretary", UserRole.SECRETAIRE, own);
        var priest = parishSession("ci-write-priest", UserRole.CURE, own);
        var accountant = parishSession("ci-write-accountant", UserRole.COMPTABLE_LOCAL, own);
        var unknown = java.util.UUID.randomUUID();
        String role = "/liturgie/roles";
        String absence = "/liturgie/indisponibilites/" + unknown;
        String category = "/quetes/categories";
        String activity = "/pastorale/activites/" + unknown + "/statut";
        var label = Map.of("code", "CI_WRITE", "label", "Test");
        var transition = Map.of("version", 1, "state", "CONFIRMED");

        // Autorisé dans sa paroisse.
        assertThat(write(HttpMethod.PUT, own, role, label, admin)).isEqualTo(200);
        assertThat(write(HttpMethod.PUT, own, category, label, admin)).isEqualTo(200);
        assertThat(write(HttpMethod.PUT, own, category, label, secretary)).isEqualTo(200);
        // Fiche inexistante : la requête atteint le service, qui répond autre chose qu'un refus d'accès.
        assertThat(write(HttpMethod.DELETE, own, absence, null, admin)).isEqualTo(404);
        assertThat(write(HttpMethod.PUT, own, activity, transition, admin)).isIn(400, 404, 409, 422);
        assertThat(write(HttpMethod.PUT, own, activity, transition, priest)).isIn(400, 404, 409, 422);

        // Les droits de chaque rôle restent ceux de RolePermissions.
        assertThat(write(HttpMethod.PUT, own, role, label, secretary)).isEqualTo(403);
        assertThat(write(HttpMethod.PUT, own, role, label, priest)).isEqualTo(403);
        assertThat(write(HttpMethod.DELETE, own, absence, null, accountant)).isEqualTo(403);
        assertThat(write(HttpMethod.DELETE, own, absence, null, secretary)).isEqualTo(403);
        assertThat(write(HttpMethod.PUT, own, activity, transition, secretary)).isEqualTo(403);
        assertThat(write(HttpMethod.PUT, own, category, label, priest)).isEqualTo(403);
        for (String path : java.util.List.of(role, category, activity)) {
            assertThat(write(HttpMethod.PUT, own, path, path.equals(activity) ? transition : label, accountant))
                    .isEqualTo(403);
        }

        // Jamais dans une autre paroisse, ni sur la fiche paroisse elle-même.
        assertThat(write(HttpMethod.PUT, foreign, role, label, admin)).isIn(403, 404);
        assertThat(write(HttpMethod.PUT, foreign, category, label, admin)).isIn(403, 404);
        assertThat(write(HttpMethod.PUT, foreign, activity, transition, admin)).isIn(403, 404);
        assertThat(write(HttpMethod.DELETE, foreign, absence, null, admin)).isEqualTo(403);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM liturgy_role WHERE paroisse_id=?", Long.class, foreign.getId()))
                .isZero();
        assertThat(write(HttpMethod.PUT, own, "", Map.of("nom", "Interdit"), admin)).isEqualTo(403);
        assertThat(write(HttpMethod.DELETE, own, "", null, admin)).isEqualTo(403);
        assertThat(write(HttpMethod.PUT, own, role, label, new HttpHeaders())).isIn(401, 403);
    }

    /** Le suivi des équipes et le clergé : fermés par défaut, ouverts par la plateforme, une paroisse à la fois. */
    @Test
    void thePlatformOpensTheLiturgyFollowUpParishByParish() {
        var pilot = isolatedParish("CI follow-up pilot");
        var closed = isolatedParish("CI follow-up closed");
        var admin = parishSession("ci-follow-admin", UserRole.ADMIN, pilot);
        var secretary = parishSession("ci-follow-secretary", UserRole.SECRETAIRE, pilot);
        var priest = parishSession("ci-follow-priest", UserRole.CURE, pilot);
        var elsewhere = parishSession("ci-follow-elsewhere", UserRole.SECRETAIRE, closed);
        var platform = parishSession("ci-follow-platform", UserRole.SUPER_ADMIN, pilot, true);
        var accountant = parishSession("ci-follow-accountant", UserRole.COMPTABLE, pilot, true);
        String absence = "/liturgie/indisponibilites/" + java.util.UUID.randomUUID();

        assertThat(session(secretary)).contains("\"liturgyFollowUp\":false").doesNotContain("liturgy:manage");
        assertThat(session(priest)).doesNotContain("liturgy:validate").doesNotContain("liturgy:manage");
        assertThat(session(admin)).contains("liturgy:manage").doesNotContain("liturgy:validate");
        assertThat(write(HttpMethod.GET, pilot, "/clerge", null, admin)).isEqualTo(404);
        assertThat(write(HttpMethod.DELETE, pilot, absence, null, secretary)).isEqualTo(403);

        for (var refused : java.util.List.of(admin, secretary, priest, accountant)) {
            assertThat(followUp(pilot, true, refused)).isEqualTo(403);
        }
        assertThat(followUp(pilot, true, platform)).isEqualTo(204);

        assertThat(session(secretary)).contains("\"liturgyFollowUp\":true").contains("liturgy:manage").doesNotContain("liturgy:validate");
        assertThat(session(priest)).contains("liturgy:validate");
        assertThat(write(HttpMethod.GET, pilot, "/clerge", null, admin)).isEqualTo(200);
        assertThat(write(HttpMethod.DELETE, pilot, absence, null, secretary)).isEqualTo(404);
        // L'autre paroisse n'a rien vu changer.
        assertThat(session(elsewhere)).contains("\"liturgyFollowUp\":false").doesNotContain("liturgy:manage");
        assertThat(write(HttpMethod.GET, closed, "/clerge", null, elsewhere)).isEqualTo(404);

        assertThat(followUp(pilot, false, platform)).isEqualTo(204);
        assertThat(write(HttpMethod.GET, pilot, "/clerge", null, admin)).isEqualTo(404);
        assertThat(session(secretary)).doesNotContain("liturgy:manage");
        assertThat(jdbc.queryForList("SELECT details FROM administrative_audit_event WHERE action='PARISH_LITURGY_FOLLOW_UP' AND paroisse_public_id=? ORDER BY occurred_at", String.class, pilot.getPublicId()))
                .hasSize(2);
    }

    /** L'agenda commun et la catéchèse s'ouvrent séparément, une paroisse à la fois, et se referment sans rien perdre. */
    @Test
    void thePlatformOpensTheAgendaAndTheCatechismSeparately() {
        var pilot = isolatedParish("CI parish life pilot");
        var closed = isolatedParish("CI parish life closed");
        var admin = parishSession("ci-life-admin", UserRole.ADMIN, pilot);
        var priest = parishSession("ci-life-priest", UserRole.CURE, pilot);
        var elsewhere = parishSession("ci-life-elsewhere", UserRole.CURE, closed);
        var platform = parishSession("ci-life-platform", UserRole.SUPER_ADMIN, pilot, true);
        String agenda = "/vie/agenda?from=2030-01-01&to=2030-01-31";

        assertThat(session(priest)).contains("\"parishLife\":false", "\"catechism\":false").doesNotContain("agenda:read", "program:validate", "catechism:");
        assertThat(write(HttpMethod.GET, pilot, agenda, null, priest)).isEqualTo(404);
        for (String feature : java.util.List.of("vie-paroissiale", "catechese")) {
            assertThat(feature(pilot, feature, true, admin)).isEqualTo(403);
            assertThat(feature(pilot, feature, true, priest)).isEqualTo(403);
        }

        assertThat(feature(pilot, "vie-paroissiale", true, platform)).isEqualTo(204);
        assertThat(session(priest)).contains("\"parishLife\":true", "\"catechism\":false", "agenda:read", "program:validate").doesNotContain("catechism:");
        assertThat(session(admin)).contains("agenda:read").doesNotContain("program:validate");
        assertThat(write(HttpMethod.GET, pilot, agenda, null, priest)).isEqualTo(200);
        assertThat(write(HttpMethod.GET, closed, agenda, null, elsewhere)).isEqualTo(404);
        assertThat(write(HttpMethod.GET, pilot, agenda, null, elsewhere)).isEqualTo(403);

        assertThat(feature(pilot, "catechese", true, platform)).isEqualTo(204);
        assertThat(session(priest)).contains("\"catechism\":true", "catechism:manage", "catechism:admit");
        assertThat(session(admin)).contains("catechism:manage").doesNotContain("catechism:admit");
        assertThat(write(HttpMethod.GET, pilot, "/catechese", null, admin)).isEqualTo(200);
        assertThat(write(HttpMethod.DELETE, pilot, "/catechese/personnes/" + java.util.UUID.randomUUID(), null, admin)).isEqualTo(404);
        assertThat(write(HttpMethod.GET, closed, "/catechese", null, elsewhere)).isEqualTo(404);
        // La plateforme ouvre la rubrique, mais ne lit pas les fiches.
        assertThat(write(HttpMethod.GET, pilot, "/catechese", null, platform)).isEqualTo(403);
        var catechist = parishSession("ci-life-catechist", UserRole.CATECHISTE, pilot);
        assertThat(session(catechist)).contains("catechism:teach").doesNotContain("catechism:manage", "demand:read");
        assertThat(write(HttpMethod.GET, pilot, "/catechese/mes-groupes", null, catechist)).isEqualTo(200);
        assertThat(write(HttpMethod.GET, pilot, "/catechese", null, catechist)).isEqualTo(403);
        assertThat(write(HttpMethod.DELETE, pilot, "/catechese/personnes/" + java.util.UUID.randomUUID(), null, catechist)).isEqualTo(403);
        assertThat(feature(pilot, "vie-paroissiale", false, platform)).isEqualTo(204);
        assertThat(write(HttpMethod.GET, pilot, agenda, null, priest)).isEqualTo(404);
        assertThat(session(elsewhere)).contains("\"parishLife\":false", "\"catechism\":false");
    }

    /** Le lien d'un responsable ne passe que par son en-tête : absent ou inventé, la réponse est la même. */
    @Test
    void anUnknownGroupLinkOpensNothing() {
        var headers = new HttpHeaders();
        headers.set("X-Lien-Programme", "lien-invente");
        for (var given : java.util.List.of(headers, new HttpHeaders())) {
            assertThat(restTemplate.exchange("/programmes-groupes", HttpMethod.GET, new HttpEntity<>(given), String.class).getStatusCode().value()).isIn(400, 404);
        }
    }

    private int feature(Paroisse parish, String name, boolean open, HttpHeaders headers) {
        return restTemplate.exchange("/admin/paroisses/" + parish.getPublicId() + "/" + name, HttpMethod.PUT,
                new HttpEntity<>(Map.of("open", open), headers), String.class).getStatusCode().value();
    }

    private String session(HttpHeaders headers) {
        return restTemplate.exchange("/auth/me", HttpMethod.GET, new HttpEntity<>(headers), String.class).getBody();
    }

    private int followUp(Paroisse parish, boolean open, HttpHeaders headers) {
        return restTemplate.exchange("/admin/paroisses/" + parish.getPublicId() + "/suivi-liturgique", HttpMethod.PUT,
                new HttpEntity<>(Map.of("open", open), headers), String.class).getStatusCode().value();
    }

    @Test
    void aFileSurvivesARestartThatEmptiesTheDisk(@Autowired com.eyram.dev.church_project_spring.documents.StoredFileService files) throws Exception {
        byte[] pdf = "%PDF-1.4 mandat".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String path = files.storeInscriptionDocument(new org.springframework.mock.web.MockMultipartFile(
                "mandat", "mandat.pdf", "application/pdf", pdf), "mandat");
        java.nio.file.Files.delete(files.resolveAbsolute(path));
        org.assertj.core.api.Assertions.assertThat(files.loadAsResource(path).getContentAsByteArray()).isEqualTo(pdf);

        files.deleteAfterCommit(path);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> files.loadAsResource(path)).hasMessage("Fichier introuvable");
    }

    @Test
    void anSmsIsPaidOnceAndNeverBeyondTheDailyLimit() throws Exception {
        var answers = new java.util.concurrent.ConcurrentLinkedQueue<>(java.util.List.of(402, 200, 500));
        var bodies = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/messages/v1/send", exchange -> {
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer cle-de-test");
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(answers.remove(), -1);
            exchange.close();
        });
        server.start();
        jdbc.update("DELETE FROM sms_message");
        try {
            smsProperties.setApiBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
            smsProperties.setApiToken("cle-de-test");
            smsProperties.setDailyLimit(2);
            smsProperties.setEnabled(true);
            for (String reference : java.util.List.of("sms-1", "sms-1"))
                smsService.send(reference, "90123456", "Missanye: essai à 6h30");
            assertThat(new String(jdbc.queryForObject("SELECT payload FROM sms_message", byte[].class), StandardCharsets.ISO_8859_1))
                    .doesNotContain("90123456", "essai");

            deliverSms("PENDING");
            jdbc.update("UPDATE sms_message SET available_at=CURRENT_TIMESTAMP");
            deliverSms("SENT");
            var sent = objectMapper.readTree(bodies.get(1));
            assertThat(sent.at("/messages/0/recipients/0").asString("")).isEqualTo("+22890123456");
            assertThat(sent.at("/messages/0/content").asString("")).isEqualTo("Missanye: essai à 6h30");
            assertThat(sent.at("/message_globals/originator").asString("")).isEqualTo("Missanye");

            // Réponse douteuse : peut-être envoyé, donc jamais recommencé.
            smsService.send("sms-2", "90123456", "Deuxième");
            deliverSms("DEAD");
            assertThat(bodies).hasSize(3);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sms_message WHERE payload IS NOT NULL", Long.class)).isZero();
            var now = java.time.LocalDateTime.now();
            assertThat(smsService.usage(now.minusHours(1), now.plusHours(1)).coutEstime()).isEqualTo(25);

            smsService.send("sms-3", "90123456", "Troisième");
            smsService.send("sms-4", "90123456", "De trop");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sms_message WHERE reference='sms-4'", Long.class)).isZero();
        } finally {
            smsProperties.setEnabled(false);
            smsProperties.setDailyLimit(100);
            jdbc.update("DELETE FROM sms_message");
            server.stop(0);
        }
    }

    /** L'envoi automatique peut passer avant l'appel direct : on attend le résultat, pas l'auteur. */
    private void deliverSms(String expected) throws Exception {
        for (int i = 0; i < 50; i++) {
            smsWorker.deliver();
            String state = jdbc.queryForObject("SELECT state FROM sms_message ORDER BY created_at DESC LIMIT 1", String.class);
            Integer attempts = jdbc.queryForObject("SELECT attempts FROM sms_message ORDER BY created_at DESC LIMIT 1", Integer.class);
            if (state.equals(expected) && attempts > 0) return;
            Thread.sleep(100);
        }
        throw new AssertionError("SMS attendu : " + expected);
    }

    /** Le comptable demande, l'administrateur règle le compte bancaire, la plateforme paie. */
    @Test
    void onlyTheParishAccountantRequestsAPayoutToTheAccountSetByTheAdministrator() throws Exception {
        var own = isolatedParish("CI payout own");
        var foreign = isolatedParish("CI payout foreign");
        var admin = parishSession("ci-payout-admin", UserRole.ADMIN, own);
        var secretary = parishSession("ci-payout-secretary", UserRole.SECRETAIRE, own);
        var priest = parishSession("ci-payout-priest", UserRole.CURE, own);
        var accountant = parishSession("ci-payout-accountant", UserRole.COMPTABLE_LOCAL, own);
        jdbc.update("INSERT INTO compte_paroisse(public_id,paroisse_id,solde_disponible,solde_en_attente,status_del)"
                + " VALUES (?,?,10000,0,false)", java.util.UUID.randomUUID(), own.getId());
        var bank = Map.of("nomBanque", "Ecobank Togo", "titulaireCompte", "Paroisse CI", "ibanOrRib", VALID_RIB);

        // Sans compte bancaire, rien ne part.
        assertThat(requestPayout(own, 4000, accountant).getStatusCode().is4xxClientError()).isTrue();
        assertThat(write(HttpMethod.PATCH, own, "/coordonnees", bank, accountant)).isEqualTo(403);
        assertThat(write(HttpMethod.PATCH, own, "/coordonnees", bank, admin)).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM administrative_audit_event WHERE action=? AND paroisse_public_id=?",
                Long.class, "PARISH_BANK_ACCOUNT_CHANGED", own.getPublicId())).isEqualTo(1);
        // Le même compte enregistré de nouveau n'est pas un changement.
        assertThat(write(HttpMethod.PATCH, own, "/coordonnees", bank, admin)).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM administrative_audit_event WHERE action=? AND paroisse_public_id=?",
                Long.class, "PARISH_BANK_ACCOUNT_CHANGED", own.getPublicId())).isEqualTo(1);

        for (var refused : java.util.List.of(admin, secretary, priest)) {
            assertThat(requestPayout(own, 4000, refused).getStatusCode().value()).isEqualTo(403);
        }
        assertThat(requestPayout(foreign, 4000, accountant).getStatusCode().value()).isIn(403, 404);
        assertThat(requestPayout(own, 10001, accountant).getStatusCode().is4xxClientError()).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM demande_reversement WHERE paroisse_id=?", Long.class, own.getId()))
                .isZero();

        var created = requestPayout(own, 4000, accountant);
        assertThat(created.getStatusCode().value()).isEqualTo(201);
        assertThat(created.getBody()).contains("\"demandeParNom\":\"CI Local\"");
        assertThat(jdbc.queryForObject("SELECT solde_disponible FROM compte_paroisse WHERE paroisse_id=?", Integer.class, own.getId()))
                .isEqualTo(6000);
        // Demander ne permet pas de se payer soi-même.
        String id = com.jayway.jsonpath.JsonPath.read(created.getBody(), "$.publicId");
        assertThat(restTemplate.exchange("/comptabilite/reversements/" + id + "/payer", HttpMethod.POST,
                new HttpEntity<>(Map.of("referenceVirement", "X"), accountant), String.class).getStatusCode().value()).isEqualTo(403);

        // Les trois responsables relisent qui a fait quoi, avec la vraie protection de la base.
        for (var reader : java.util.List.of(admin, priest, accountant)) {
            var history = history(own, "ARGENT", reader);
            assertThat(history.getStatusCode().value()).isEqualTo(200);
            assertThat(com.jayway.jsonpath.JsonPath.<java.util.List<String>>read(history.getBody(), "$.content[*].action"))
                    .containsExactly("PAYOUT_REQUESTED", "PARISH_BANK_ACCOUNT_CHANGED");
            assertThat(history.getBody()).contains("\"auteur\":\"CI Local\"", "\"montant\":4000")
                    .doesNotContain(VALID_RIB, "Ecobank", "requestId", "actorUsername");
        }
        assertThat(history(own, "DEMANDES", admin).getBody()).contains("\"totalElements\":0");
        assertThat(history(own, "ARGENT", secretary).getStatusCode().value()).isEqualTo(403);
        assertThat(history(foreign, "ARGENT", admin).getStatusCode().value()).isIn(403, 404);
        assertThat(restTemplate.exchange("/administrative-audit/search", HttpMethod.GET,
                new HttpEntity<>(admin), String.class).getStatusCode().value()).isEqualTo(403);
    }

    private ResponseEntity<String> history(Paroisse parish, String theme, HttpHeaders headers) {
        return restTemplate.exchange("/administrative-audit/paroisses/" + parish.getPublicId() + "?theme=" + theme,
                HttpMethod.GET, new HttpEntity<>(headers), String.class);
    }

    private static final String VALID_RIB = "TG53TG0090604310346500400070";

    private ResponseEntity<String> requestPayout(Paroisse parish, int amount, HttpHeaders headers) {
        return restTemplate.exchange("/comptabilite/reversements", HttpMethod.POST,
                new HttpEntity<>(Map.of("paroissePublicId", parish.getPublicId(), "montant", amount), headers), String.class);
    }

    private Paroisse isolatedParish(String name) {
        var parish = new Paroisse();
        parish.setNom(name);
        parish.setAdresse("Test");
        parish.setDoyenne(paroisseRepository.findById(
                jdbc.queryForObject("SELECT id FROM paroisse ORDER BY id LIMIT 1", Long.class)).orElseThrow().getDoyenne());
        parish.appliquerStatut(StatutTenant.ACTIVE);
        return paroisseRepository.save(parish);
    }

    private HttpHeaders parishSession(String username, UserRole role, Paroisse parish) {
        return parishSession(username, role, parish, false);
    }

    private HttpHeaders parishSession(String username, UserRole role, Paroisse parish, boolean global) {
        var user = new User();
        user.setNom("Local");
        user.setPrenom("CI");
        user.setUsername(username);
        user.setEmail(username + "@example.test");
        user.setPassword(passwordEncoder.encode(PASSWORD));
        user.setRole(role);
        user.setIsGlobal(global);
        user.setIsActive(true);
        user.setStatusDel(false);
        user = userRepository.save(user);
        if (!global) jdbc.update("INSERT INTO paroisse_access(public_id,user_id,paroisse_id,role_paroisse,active,status_del)"
                + " VALUES (?,?,?,?,true,false)", java.util.UUID.randomUUID(), user.getId(), parish.getId(),
                role == UserRole.ADMIN || role == UserRole.SECRETAIRE ? role.name() : "CONSULTATION");
        var json = new HttpHeaders();
        json.setContentType(MediaType.APPLICATION_JSON);
        var login = restTemplate.postForEntity("/auth/login",
                new HttpEntity<>(Map.of("username", username, "password", PASSWORD), json), String.class);
        assertThat(login.getStatusCode().value()).isEqualTo(200);
        json.set(HttpHeaders.COOKIE, sessionCookie(login).split(";", 2)[0]);
        json.setOrigin("http://localhost:5173");
        json.set("X-Requested-With", "XMLHttpRequest");
        return json;
    }

    private int write(HttpMethod method, Paroisse parish, String path, Object body, HttpHeaders headers) {
        return restTemplate.exchange("/paroisses/" + parish.getPublicId() + path, method,
                new HttpEntity<>(body, headers), String.class).getStatusCode().value();
    }

    @Test
    void anAdministratorOpensAnAccountOverHttp() {
        var parish = isolatedParish("CI account");
        var admin = parishSession("ci-account-admin", UserRole.ADMIN, parish);
        var body = Map.of("nom", "Lawson", "prenom", "Esi", "username", "ci-new-secretary", "password", PASSWORD, "role", "SECRETAIRE", "isActive", true, "isGlobal", false,
                "paroisses", java.util.List.of(Map.of("paroisseId", parish.getPublicId(), "roleParoisse", "SECRETAIRE")));
        assertThat(restTemplate.exchange("/users", HttpMethod.POST, new HttpEntity<>(body, admin), String.class).getStatusCode().is2xxSuccessful()).isTrue();
    }

    @Test
    void applicationStartsAndExposesHealthyReadinessEndpoint() {
        ResponseEntity<String> response =
                restTemplate.getForEntity("/actuator/health/readiness", String.class);

        assertThat(response.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(response.getBody()).contains("\"status\":\"UP\"");
    }

    @Test
    void protectedEndpointRejectsAnonymousRequest() {
        ResponseEntity<String> response =
                restTemplate.getForEntity("/admin/users", String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertThat(response.getHeaders().getFirst("X-Content-Type-Options"))
                .isEqualTo("nosniff");
    }

    @Test
    void loginUsesHttpOnlyCookieAndAuthenticatesMeEndpoint() {
        HttpHeaders loginHeaders = new HttpHeaders();
        loginHeaders.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Map<String, String>> loginRequest = new HttpEntity<>(
                Map.of("username", USERNAME, "password", PASSWORD),
                loginHeaders
        );

        ResponseEntity<String> loginResponse =
                restTemplate.postForEntity("/auth/login", loginRequest, String.class);

        assertThat(loginResponse.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(loginResponse.getBody()).doesNotContain("eyJ");

        String setCookie = sessionCookie(loginResponse);
        assertThat(setCookie)
                .isNotBlank()
                .contains("MS_AT=")
                .contains("HttpOnly")
                .contains("SameSite=Lax");

        HttpHeaders authenticatedHeaders = new HttpHeaders();
        authenticatedHeaders.set(HttpHeaders.COOKIE, setCookie.split(";", 2)[0]);

        ResponseEntity<String> meResponse = restTemplate.exchange(
                "/auth/me",
                HttpMethod.GET,
                new HttpEntity<>(authenticatedHeaders),
                String.class
        );

        assertThat(meResponse.getStatusCode().is2xxSuccessful()).isTrue();
        assertThat(meResponse.getBody())
                .contains(USERNAME)
                .contains("\"isGlobal\":true");

        // Une copie du cookie gardée après la déconnexion ne sert plus à rien.
        authenticatedHeaders.set("X-Requested-With", "XMLHttpRequest");
        assertThat(restTemplate.exchange("/auth/logout", HttpMethod.POST,
                new HttpEntity<>(authenticatedHeaders), String.class).getStatusCode().value()).isEqualTo(200);
        assertThat(restTemplate.exchange("/auth/me", HttpMethod.GET,
                new HttpEntity<>(authenticatedHeaders), String.class).getStatusCode().value()).isEqualTo(401);
    }

    /** La connexion pose aussi le cookie qui reconnaît l'appareil : on ne garde que la session. */
    private static String sessionCookie(org.springframework.http.ResponseEntity<?> login) {
        return login.getHeaders().getOrDefault(HttpHeaders.SET_COOKIE, java.util.List.of()).stream()
                .filter(cookie -> cookie.startsWith("MS_AT=") && !cookie.startsWith("MS_AT=;")).findFirst().orElse(null);
    }
}
