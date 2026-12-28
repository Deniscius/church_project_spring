package com.eyram.dev.church_project_spring;

import com.eyram.dev.church_project_spring.business.DTO.request.ProfileUpdateRequest;
import com.eyram.dev.church_project_spring.business.security.UserDetailsImpl;
import com.eyram.dev.church_project_spring.business.service.EnhancedUserService;
import com.eyram.dev.church_project_spring.business.service.email.EmailConfirmationService;
import com.eyram.dev.church_project_spring.notifications.AppMailService;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Une adresse e-mail ne change qu'après le code reçu à cette adresse. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.admin-seed.enabled=false",
                "app.tenant-catalog.backfill-on-startup=false",
                "app.demande.unpaid-auto-cancel-enabled=false",
                "app.demande.unpaid-reminder-enabled=false",
                "app.demande.celebration-reminder-enabled=false",
                "app.demande.celebration-auto-complete-enabled=false",
                "saspay.poll-delay-ms=3600000",
                "spring.flyway.repair-on-migrate=false"
        })
@EnabledIfEnvironmentVariable(named = "CI_POSTGRES_SMOKE", matches = "true")
class EmailConfirmationIntegrationTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired EmailConfirmationService service;
    @Autowired EnhancedUserService users;
    @MockitoBean AppMailService mail;

    private final String tag = UUID.randomUUID().toString().substring(0, 8);
    private final String old = "ancienne-" + tag + "@missanye.com";
    private final String fresh = "afi-" + tag + "@example.test";
    private UUID user;
    private UUID parish;

    @BeforeEach
    void prepare() {
        user = account("afi-" + tag, old);
        parish = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO paroisse(public_id,nom,adresse,doyenne_id,statut_tenant,is_active)
                SELECT ?,?,'Fictif',id,'ACTIVE',true FROM doyenne ORDER BY id LIMIT 1
                """, parish, "Courrier " + tag);
        signIn(user, true);
    }

    @AfterEach
    void clean() {
        SecurityContextHolder.clearContext();
        jdbc.update("DELETE FROM password_reset_token WHERE user_id IN (SELECT id FROM users WHERE username LIKE ?)", "%" + tag);
        jdbc.update("DELETE FROM users WHERE username LIKE ?", "%" + tag);
        jdbc.update("UPDATE paroisse SET status_del=true WHERE public_id=?", parish);
        jdbc.update("DELETE FROM email_confirmation WHERE owner_public_id IN (?,?)", user, parish);
    }

    @Test
    void theNewAddressReplacesTheOldOneOnlyOnceTheCodeIsEntered() {
        service.sendToUser(user, " Afi-" + tag + "@Example.TEST ");
        assertThat(email()).isEqualTo(old);

        String code = codeSentTo(fresh);
        assertThatThrownBy(() -> service.confirmUser(user, wrong(code))).hasMessageContaining("Code incorrect");
        assertThat(email()).isEqualTo(old);

        var saved = service.confirmUser(user, code.substring(0, 3) + " " + code.substring(3));
        assertThat(saved.email()).isEqualTo(fresh);
        assertThat(saved.emailVerified()).isTrue();
        assertThat(email()).isEqualTo(fresh);
        assertThatThrownBy(() -> service.confirmUser(user, code)).hasMessageContaining("n'est plus valable");
        // L'ancienne adresse n'avait jamais été confirmée : on n'y écrit pas.
        verify(mail, never()).sendTextAsync(any(), any(), any());
    }

    @Test
    void aConfirmedAddressIsToldWhenItIsReplaced() {
        jdbc.update("UPDATE users SET email_verified_at=now() WHERE public_id=?", user);
        service.sendToUser(user, fresh);
        service.confirmUser(user, codeSentTo(fresh));
        verify(mail).sendTextAsync(eq(old), contains("a changé"), any());
    }

    @Test
    void fiveWrongCodesAreTooMany() {
        service.sendToUser(user, fresh);
        String code = codeSentTo(fresh);
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(() -> service.confirmUser(user, wrong(code))).isInstanceOf(BusinessRuleException.class);
        }
        assertThatThrownBy(() -> service.confirmUser(user, code)).hasMessageContaining("n'est plus valable");
        assertThat(email()).isEqualTo(old);
    }

    @Test
    void anExpiredCodeIsRefused() {
        service.sendToUser(user, fresh);
        jdbc.update("UPDATE email_confirmation SET expires_at=now()-interval '1 day' WHERE owner_public_id=?", user);
        String code = codeSentTo(fresh);
        assertThatThrownBy(() -> service.confirmUser(user, code)).hasMessageContaining("n'est plus valable");
    }

    @Test
    void codesAreNotSentAgainAndAgain() {
        service.sendToUser(user, fresh);
        assertThatThrownBy(() -> service.sendToUser(user, fresh)).hasMessageContaining("vient de partir");
        jdbc.update("UPDATE email_confirmation SET sends=5, sent_at=sent_at-interval '5 minutes' WHERE owner_public_id=?", user);
        assertThatThrownBy(() -> service.sendToUser(user, fresh)).hasMessageContaining("Trop de codes");
    }

    @Test
    void anAddressBelongsToOneAccountOnly() {
        account("kossi-" + tag, fresh);
        assertThatThrownBy(() -> service.sendToUser(user, fresh)).hasMessageContaining("déjà utilisée");
        verify(mail, never()).sendText(any(), any(), any());
    }

    @Test
    void nothingIsKeptWhenTheMessageCannotLeave() {
        doThrow(new MailSendException("refus")).when(mail).sendText(any(), any(), any());
        assertThatThrownBy(() -> service.sendToUser(user, fresh)).hasMessageContaining("n'a pas pu partir");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM email_confirmation WHERE owner_public_id=?", Long.class, user)).isZero();
    }

    @Test
    void theProfileFormCannotSkipTheCode() {
        assertThatThrownBy(() -> users.updateOwnProfile(user, new ProfileUpdateRequest("Fictif", "Afi", fresh, null)))
                .hasMessageContaining("code");
        assertThat(users.updateOwnProfile(user, new ProfileUpdateRequest("Fictif", "Afi", old, null)).email()).isEqualTo(old);
        assertThat(users.updateOwnProfile(user, new ProfileUpdateRequest("Fictif", "Afi", "", null)).email()).isEqualTo(old);
    }

    @Test
    void theParishConfirmsItsOwnAddress() {
        service.sendToParish(parish, fresh);
        var saved = service.confirmParish(parish, codeSentTo(fresh));
        assertThat(saved.email()).isEqualTo(fresh);
        assertThat(saved.emailVerified()).isTrue();

        signIn(user, false);
        assertThatThrownBy(() -> service.sendToParish(parish, fresh)).isInstanceOf(AccessDeniedException.class);
    }

    private UUID account(String username, String email) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO users(public_id,nom,prenom,username,email,password,role,is_global,is_active,token_version,status_del,created_at,updated_at)
                VALUES (?,'Fictif','Afi',?,?,'x','SUPER_ADMIN',true,true,0,false,now(),now())
                """, id, username, email);
        return id;
    }

    private void signIn(UUID id, boolean global) {
        jdbc.update("UPDATE users SET is_global=?, role=? WHERE public_id=?", global, global ? "SUPER_ADMIN" : "ADMIN", id);
        var principal = new UserDetailsImpl(id, "Afi", "afi-" + tag, null, global, 0, "unused", List.of(), true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    private String email() {
        return jdbc.queryForObject("SELECT email FROM users WHERE public_id=?", String.class, user);
    }

    private String codeSentTo(String address) {
        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        verify(mail, atLeastOnce()).sendText(eq(address), subject.capture(), any());
        return subject.getValue().substring(0, 6);
    }

    private static String wrong(String code) {
        return code.startsWith("9") ? "0" + code.substring(1) : "9" + code.substring(1);
    }
}
