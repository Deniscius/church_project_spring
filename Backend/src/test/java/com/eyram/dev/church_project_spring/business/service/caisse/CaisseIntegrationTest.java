package com.eyram.dev.church_project_spring.business.service.caisse;

import static com.eyram.dev.church_project_spring.business.service.caisse.CaisseModels.*;
import static org.assertj.core.api.Assertions.*;

import com.eyram.dev.church_project_spring.business.DTO.request.*;
import com.eyram.dev.church_project_spring.business.enums.*;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.business.security.*;
import com.eyram.dev.church_project_spring.business.security.dto.LoginRequest;
import com.eyram.dev.church_project_spring.business.service.*;
import com.eyram.dev.church_project_spring.business.service.desktop.DesktopOperationService;
import com.eyram.dev.church_project_spring.business.utils.exception.AccountDisabledException;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import com.eyram.dev.church_project_spring.business.utils.exception.InvalidCredentialsException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

/** Du guichet au comptable : qui traite, qui compte, qui reçoit, et ce que devient la caisse d'un stagiaire. */
@SpringBootTest(properties={"app.admin-seed.enabled=false","app.tenant-catalog.backfill-on-startup=false","app.demande.unpaid-auto-cancel-enabled=false","app.demande.unpaid-reminder-enabled=false","app.demande.celebration-reminder-enabled=false","app.demande.celebration-auto-complete-enabled=false","saspay.poll-delay-ms=3600000"})
@EnabledIfEnvironmentVariable(named="CI_POSTGRES_SMOKE",matches="true")
@Transactional
class CaisseIntegrationTest {
    static final LocalDate TODAY=LocalDate.now(ZoneId.of("Africa/Lome"));
    @Autowired CaisseClotureService caisse;
    @Autowired DetailsPaiementService paiements;
    @Autowired DesktopOperationService desktop;
    @Autowired EnhancedUserService users;
    @Autowired MultiTenantAuthService logins;
    @Autowired AuthenticationStampService stamps;
    @Autowired UserRepository accounts;
    @Autowired PasswordEncoder encoder;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entities;
    UUID parish,admin,priest,accountant,afi,kofi;long pid,type,forfait;

    @BeforeEach void setup(){
        parish=UUID.randomUUID();pid=parish(parish);
        type=jdbc.queryForObject("INSERT INTO type_demande(public_id,paroisse_id,type_principal,libelle) VALUES(?,?,'EUCHARISTIE','Fictif') RETURNING id",Long.class,UUID.randomUUID(),pid);
        forfait=jdbc.queryForObject("INSERT INTO forfait_tarif(public_id,type_demande_id,code_forfait,nom_forfait,nature_forfait,montant_forfait,nombre_celebration) VALUES(?,?,?,'Fictif','NORMALE',2000,1) RETURNING id",Long.class,UUID.randomUUID(),type,UUID.randomUUID().toString());
        admin=member("ADMIN","Ama");priest=member("CURE","Paul");accountant=member("COMPTABLE_LOCAL","Yao");afi=member("SECRETAIRE","Afi");kofi=member("SECRETAIRE","Kofi");
    }
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    long parish(UUID id){return jdbc.queryForObject("INSERT INTO paroisse(public_id,nom,adresse,doyenne_id,statut_tenant,is_active) SELECT ?,?,'Fictif',id,'ACTIVE',true FROM doyenne ORDER BY id LIMIT 1 RETURNING id",Long.class,id,"Caisse "+id);}
    UUID member(String role,String first){
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO users(public_id,nom,prenom,username,password,role,is_global,is_active,status_del,token_version) VALUES (?,'Test',?,?,?,?,false,true,false,0)",id,first,"t"+id.toString().substring(0,12),encoder.encode("motdepasse"),role);
        jdbc.update("INSERT INTO paroisse_access(public_id,user_id,paroisse_id,role_paroisse,active,status_del,created_at,updated_at) SELECT gen_random_uuid(),id,?,'CONSULTATION',true,false,now(),now() FROM users WHERE public_id=?",pid,id);
        return id;
    }
    void as(UUID user){
        var principal=UserDetailsImpl.build(accounts.findByPublicId(user).orElseThrow(),pid);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(principal,"unused",principal.getAuthorities()));
    }
    void reload(){entities.flush();entities.clear();}
    UUID request(){
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO demande(public_id,intention,code_suivie,nom_fidele,prenom_fidele,tel_fidele,montant,statut_paiement,statut_validation,statut_demande,paroisse_id,type_demande_id,forfait_tarif_id,type_paiement_id,status_del,created_at,updated_at) SELECT ?,'Action de grâce',?,'Fidèle','Test','+22890000000',2000,'NON_PAYE','VALIDEE','VALIDEE',?,?,?,(SELECT id FROM type_paiement WHERE mode='ESPECES' AND NOT status_del LIMIT 1),false,now(),now()",id,"MS-T-"+id.toString().substring(0,10).toUpperCase(),pid,type,forfait);
        jdbc.update("INSERT INTO demande_date(public_id,demande_id,date_celebration,ordre,heure_personnalisee,celebre,status_del,created_at,updated_at) SELECT gen_random_uuid(),id,?,1,'07:00',false,false,now(),now() FROM demande WHERE public_id=?",TODAY.plusDays(20),id);
        jdbc.update("INSERT INTO facture(public_id,ref_facture,montant,statut_paiement,demande_id,status_del,created_at,updated_at) SELECT gen_random_uuid(),?,2000,'NON_PAYE',id,false,now(),now() FROM demande WHERE public_id=?","F-"+id.toString().substring(0,18),id);
        return id;
    }
    UUID collect(UUID secretary){UUID id=request();as(secretary);paiements.encaisserCaisse(id);reload();return id;}
    CaisseOuverte open(UUID secretary){return caisse.page(parish,0,20).ouvertes().stream().filter(o->o.secretaireId().equals(secretary)).findFirst().orElseThrow();}
    String paid(UUID request){return jdbc.queryForObject("SELECT statut_paiement FROM demande WHERE public_id=?",String.class,request);}

    @Test void eachSecretaryCountsHerOwnCashAndTheAccountantReceivesIt(){
        collect(afi);collect(afi);collect(kofi);as(afi);
        assertThat(open(afi)).extracting(CaisseOuverte::attendu,CaisseOuverte::nombre,CaisseOuverte::aMoi,CaisseOuverte::partie,CaisseOuverte::nom).containsExactly(4000L,2,true,false,"Afi Test");
        assertThat(open(kofi).aCloturer()).isFalse();
        assertThatThrownBy(()->caisse.cloturer(parish,new Comptage(kofi,2000L,2000L,null))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("Seule la personne");
        assertThatThrownBy(()->caisse.cloturer(parish,new Comptage(afi,2000L,2000L,null))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("a changé");
        assertThatThrownBy(()->caisse.cloturer(parish,new Comptage(afi,4000L,3500L," "))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("écart");
        var closed=caisse.cloturer(parish,new Comptage(afi,4000L,3500L,"Un billet manque"));reload();
        assertThat(closed.ecart()).isEqualTo(-500);assertThat(closed.statut()).isEqualTo(Statut.REMISE);
        assertThat(caisse.page(parish,0,20).ouvertes()).extracting(CaisseOuverte::secretaireId).containsExactly(kofi);
        assertThatThrownBy(()->caisse.recevoir(parish,closed.publicId())).isInstanceOf(AccessDeniedException.class);
        // Un nouvel encaissement ouvre une nouvelle caisse.
        collect(afi);as(afi);assertThat(open(afi).attendu()).isEqualTo(2000);
        as(accountant);var received=caisse.recevoir(parish,closed.publicId());
        assertThat(received.statut()).isEqualTo(Statut.RECUE);assertThat(received.traitePar()).isEqualTo("Yao Test");
        assertThatThrownBy(()->caisse.renvoyer(parish,closed.publicId(),new Motif("Trop tard"))).isInstanceOf(BusinessRuleException.class);
        assertThat(caisse.page(parish,0,20).historique()).extracting(Cloture::publicId).containsExactly(closed.publicId());
    }
    @Test void aReturnedDrawerIsCountedAgainAndCountedMoneyCannotChange(){
        UUID request=collect(afi);as(afi);var first=caisse.cloturer(parish,new Comptage(afi,2000L,2000L,null));reload();
        as(admin);assertThatThrownBy(()->caisse.annulerEncaissement(request,new Motif("Erreur"))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("déjà compté");
        as(accountant);caisse.renvoyer(parish,first.publicId(),new Motif("Il manque 500 F"));reload();
        as(admin);caisse.annulerEncaissement(request,new Motif("Encaissé deux fois"));reload();
        assertThat(paid(request)).isEqualTo("NON_PAYE");assertThat(caisse.page(parish,0,20).ouvertes()).isEmpty();
        // La demande peut être payée à nouveau, par une autre secrétaire.
        as(kofi);paiements.encaisserCaisse(request);reload();assertThat(open(kofi).attendu()).isEqualTo(2000);
        caisse.cloturer(parish,new Comptage(kofi,2000L,2000L,null));reload();
        assertThatThrownBy(()->jdbc.update("UPDATE details_paiement SET montant=1 WHERE caisse_cloture_id IS NOT NULL AND encaisseur_user_public_id=?",kofi)).hasMessageContaining("Counted cash");
    }
    @Test void onlyTheSecretaryCollectsAndOnlyTheAdministratorCancels(){
        UUID request=collect(afi);
        for(UUID other:List.of(afi,priest,accountant)){as(other);assertThatThrownBy(()->caisse.annulerEncaissement(request,new Motif("Non"))).isInstanceOf(AccessDeniedException.class);}
        for(UUID other:List.of(admin,priest,accountant)){as(other);assertThatThrownBy(()->caisse.cloturer(parish,new Comptage(afi,2000L,2000L,null))).isInstanceOf(AccessDeniedException.class);}
        as(priest);assertThatThrownBy(()->caisse.page(parish,0,20)).isInstanceOf(AccessDeniedException.class);
        UUID elsewhere=UUID.randomUUID();parish(elsewhere);
        as(accountant);assertThatThrownBy(()->caisse.page(elsewhere,0,20)).isInstanceOf(AccessDeniedException.class);
    }
    @Test void cashRecordedOfflineStaysWithThePersonWhoReceivedIt()throws Exception{
        UUID request=request();as(kofi);
        var payload=json.createObjectNode().put("demandePublicId",request.toString()).put("expectedMontant",2000);
        desktop.execute(new DesktopOperationService.Operation(UUID.randomUUID(),"CASH_PAYMENT",payload,afi));reload();
        assertThat(open(afi).nom()).isEqualTo("Afi Test");assertThat(caisse.page(parish,0,20).ouvertes()).hasSize(1);
        // Un compte étranger à la paroisse ne peut pas être désigné.
        UUID second=request();var other=json.createObjectNode().put("demandePublicId",second.toString()).put("expectedMontant",2000);
        desktop.execute(new DesktopOperationService.Operation(UUID.randomUUID(),"CASH_PAYMENT",other,UUID.randomUUID()));reload();
        assertThat(open(kofi).attendu()).isEqualTo(2000);
    }
    UserRequest intern(String username,UserRole role,LocalDate end,String password){
        return new UserRequest("Lawson","Esi",username,null,null,password,false,true,role,List.of(ParoisseAssignmentRequest.builder().paroisseId(parish).roleParoisse("SECRETAIRE").build()),end);
    }
    @Test void anInternWorksUntilTheLastDayThenAColleagueCountsTheRemainingCash(){
        String username="esi"+UUID.randomUUID().toString().substring(0,8);as(admin);
        assertThatThrownBy(()->users.createUser(intern(username,UserRole.SECRETAIRE,TODAY.minusDays(1),"motdepasse"),admin)).isInstanceOf(BusinessRuleException.class).hasMessageContaining("fin du stage");
        assertThat(users.createUser(intern("a"+username,UserRole.CURE,TODAY.plusDays(5),"motdepasse"),admin).stageFin()).isNull();
        UUID esi=users.createUser(intern(username,UserRole.SECRETAIRE,TODAY,"motdepasse"),admin).publicId();reload();
        assertThat(stamps.currentVersion(esi)).isNotNegative();
        assertThat(logins.loginMultiTenant(new LoginRequest(username,"motdepasse")).getUser().getStageFin()).isEqualTo(TODAY);
        collect(esi);as(afi);assertThat(open(esi).aCloturer()).isFalse();
        jdbc.update("UPDATE users SET stage_fin=? WHERE public_id=?",TODAY.minusDays(1),esi);reload();
        assertThatThrownBy(()->stamps.currentVersion(esi)).isInstanceOf(CredentialsExpiredException.class);
        assertThatThrownBy(()->logins.loginMultiTenant(new LoginRequest(username,"motdepasse"))).isInstanceOf(AccountDisabledException.class).hasMessageContaining("stage est terminée");
        as(afi);assertThat(open(esi).partie()).isTrue();
        var closed=caisse.cloturer(parish,new Comptage(esi,2000L,2000L,null));
        assertThat(closed.secretaire()).isEqualTo("Esi Lawson");assertThat(closed.cloturePar()).isEqualTo("Afi Test");
        // Prolonger, puis embaucher : la date disparaît et l'accès reste.
        as(admin);users.updateUser(esi,intern(username,UserRole.SECRETAIRE,TODAY.plusMonths(1),""),admin);reload();assertThat(stamps.currentVersion(esi)).isNotNegative();
        assertThat(users.updateUser(esi,intern(username,UserRole.SECRETAIRE,null,""),admin).stageFin()).isNull();
    }
    @Test void aClosedSessionStopsAloneAndForGood(){
        UUID closed=UUID.randomUUID(),other=UUID.randomUUID();var soon=java.time.Instant.now().plusSeconds(60);
        stamps.close(closed,soon);stamps.close(closed,soon);
        assertThatThrownBy(()->stamps.currentVersion(afi,closed)).isInstanceOf(CredentialsExpiredException.class);
        assertThat(stamps.currentVersion(afi,other)).isNotNegative();
        stamps.close(other,java.time.Instant.now().minusSeconds(5));stamps.close(UUID.randomUUID(),soon);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM session_fermee WHERE id=?",Integer.class,other)).isZero();
    }

    /** Sans le bon mot de passe, un compte désactivé répond comme un compte qui n'existe pas. */
    @Test void aDisabledAccountIsNotRevealedToAStranger(){
        String username=jdbc.queryForObject("SELECT username FROM users WHERE public_id=?",String.class,afi);
        jdbc.update("UPDATE users SET password=?,is_active=false WHERE public_id=?",encoder.encode("motdepasse"),afi);entities.clear();stamps.invalidate(username);
        assertThatThrownBy(()->logins.loginMultiTenant(new LoginRequest(username,"mauvais-mot"))).isInstanceOf(InvalidCredentialsException.class);
        assertThatThrownBy(()->logins.loginMultiTenant(new LoginRequest(username,"motdepasse"))).isInstanceOf(AccountDisabledException.class);
    }

}
