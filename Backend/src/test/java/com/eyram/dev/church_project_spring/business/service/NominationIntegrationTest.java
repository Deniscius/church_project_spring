package com.eyram.dev.church_project_spring.business.service;

import static org.assertj.core.api.Assertions.*;

import com.eyram.dev.church_project_spring.business.DTO.request.*;
import com.eyram.dev.church_project_spring.business.DTO.response.AffectationResponse;
import com.eyram.dev.church_project_spring.business.enums.*;
import com.eyram.dev.church_project_spring.business.security.AuthenticationStampService;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import jakarta.persistence.EntityManager;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties={"app.admin-seed.enabled=false","app.tenant-catalog.backfill-on-startup=false","app.demande.unpaid-auto-cancel-enabled=false","app.demande.unpaid-reminder-enabled=false","app.demande.celebration-reminder-enabled=false","app.demande.celebration-auto-complete-enabled=false","saspay.poll-delay-ms=3600000"})
@EnabledIfEnvironmentVariable(named="CI_POSTGRES_SMOKE",matches="true")
@Transactional
class NominationIntegrationTest {
    @Autowired EnhancedUserService users;
    @Autowired AuthenticationStampService stamps;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entities;
    UUID platform,from,to,admin,priest;

    @BeforeEach void setup(){
        platform=user("SUPER_ADMIN",true);from=parish();to=parish();
        admin=member("ADMIN","ADMIN",from);priest=member("CURE","GESTIONNAIRE",from);
    }
    UUID parish(){UUID id=UUID.randomUUID();jdbc.update("INSERT INTO paroisse(public_id,nom,adresse,doyenne_id,statut_tenant,is_active) SELECT ?,?,'Fictif',id,'ACTIVE',true FROM doyenne ORDER BY id LIMIT 1",id,"Paroisse "+id);return id;}
    UUID user(String role,boolean global){UUID id=UUID.randomUUID();jdbc.update("INSERT INTO users(public_id,nom,prenom,username,password,role,is_global,is_active,status_del,token_version) VALUES (?,'Test','Jean',?,'x',?,?,true,false,0)",id,"t"+id.toString().substring(0,12),role,global);return id;}
    UUID member(String role,String title,UUID parish){UUID id=user(role,false);jdbc.update("INSERT INTO paroisse_access(public_id,user_id,paroisse_id,role_paroisse,active,status_del,created_at,updated_at) SELECT gen_random_uuid(),u.id,p.id,?,true,false,now(),now() FROM users u,paroisse p WHERE u.public_id=? AND p.public_id=?",title,id,parish);return id;}
    void reload(){entities.flush();entities.clear();}

    @Test void aNominationMovesTheSameAccountAndClosesTheOldParishAtOnce(){
        long before=stamps.currentVersion(priest);
        var moved=users.nominate(priest,new NominationRequest(to,UserRole.ADMIN),platform);reload();
        assertThat(moved.role()).isEqualTo("ADMIN");assertThat(stamps.currentVersion(priest)).isGreaterThan(before);
        assertThat(users.getUsersByParoisse(from,platform)).extracting("publicId").containsExactly(admin);
        assertThat(users.getUsersByParoisse(to,platform)).extracting("publicId").containsExactly(priest);
        assertThatThrownBy(()->users.getUserByPublicId(priest,admin)).isInstanceOf(AccessDeniedException.class);
        assertThat(users.getAffectations(priest,platform)).extracting(AffectationResponse::paroissePublicId).containsExactly(to,from);
        assertThat(users.getAffectations(priest,platform)).extracting(a->a.au()==null).containsExactly(true,false);
        assertThat(users.getFormerMembers(from,admin)).singleElement().extracting(AffectationResponse::roleParoisse).isEqualTo(RoleParoisse.GESTIONNAIRE);
        // Le retour dans l'ancienne paroisse reste possible.
        member("ADMIN","ADMIN",to);users.nominate(priest,new NominationRequest(from,UserRole.CURE),platform);reload();
        assertThat(users.getFormerMembers(from,admin)).isEmpty();
    }
    @Test void aVicarKeepsHisOwnTitleAndCanBecomeParishPriest(){
        users.nominate(priest,new NominationRequest(to,UserRole.VICAIRE),platform);reload();
        assertThat(users.getAffectations(priest,platform)).first().extracting(AffectationResponse::roleParoisse).isEqualTo(RoleParoisse.VICAIRE);
        var promoted=new UserRequest("Test","Jean",users.getUserByPublicId(priest,platform).username(),null,null,"",false,true,UserRole.CURE,null,null);
        users.updateUser(priest,promoted,platform);reload();
        assertThat(users.getUserByPublicId(priest,platform).role()).isEqualTo("CURE");
        assertThat(users.getAffectations(priest,platform)).first().extracting(AffectationResponse::roleParoisse).isEqualTo(RoleParoisse.GESTIONNAIRE);
    }
    @Test void leavingKeepsTheAccountButEndsEverySessionUntilTheNextNomination(){
        users.revokeParoisseAccess(priest,from,admin);reload();
        assertThatThrownBy(()->stamps.currentVersion(priest)).isInstanceOf(CredentialsExpiredException.class);
        assertThat(users.getUserByPublicId(priest,platform).isActive()).isFalse();
        var update=new UserRequest("Test","Jean",users.getUserByPublicId(priest,platform).username(),null,null,"",false,true,UserRole.CURE,null,null);
        assertThatThrownBy(()->users.updateUser(priest,update,platform)).isInstanceOf(BusinessRuleException.class).hasMessageContaining("plus de paroisse");
        users.nominate(priest,new NominationRequest(to,UserRole.CURE),platform);reload();
        assertThat(stamps.currentVersion(priest)).isPositive();
    }
    @Test void aParishCannotNominateNorLoseItsLastAdministrator(){
        assertThatThrownBy(()->users.nominate(priest,new NominationRequest(to,UserRole.CURE),admin)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(()->users.revokeParoisseAccess(admin,from,admin)).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(()->users.getFormerMembers(to,admin)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(()->users.nominate(priest,new NominationRequest(from,UserRole.CURE),platform)).isInstanceOf(BusinessRuleException.class).hasMessageContaining("déjà");
        assertThatThrownBy(()->users.nominate(priest,new NominationRequest(to,UserRole.SUPER_ADMIN),platform)).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(()->users.nominate(admin,new NominationRequest(to,UserRole.ADMIN),platform)).isInstanceOf(BusinessRuleException.class).hasMessageContaining("dernier administrateur");
    }
}
