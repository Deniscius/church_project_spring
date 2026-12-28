package com.eyram.dev.church_project_spring.business.service.email;

import com.eyram.dev.church_project_spring.audit.AdministrativeAuditService;
import com.eyram.dev.church_project_spring.business.DTO.response.ParoisseResponse;
import com.eyram.dev.church_project_spring.business.DTO.response.UserResponse;
import com.eyram.dev.church_project_spring.business.config.CacheConfig;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.entities.User;
import com.eyram.dev.church_project_spring.business.mappers.ParoisseMapper;
import com.eyram.dev.church_project_spring.business.mappers.UserMapper;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseRepository;
import com.eyram.dev.church_project_spring.business.repositories.PasswordResetTokenRepository;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.business.security.TenantAccessService;
import com.eyram.dev.church_project_spring.notifications.AppMailService;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.eyram.dev.church_project_spring.business.utils.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Changement d'adresse e-mail d'un compte ou d'une paroisse : un code part à la nouvelle adresse,
 * et l'ancienne n'est remplacée qu'une fois ce code recopié.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailConfirmationService {

    private static final int CODE_MINUTES = 10;
    private static final int MAX_ATTEMPTS = 5;
    private static final int MAX_SENDS_PER_HOUR = 5;
    private static final int RESEND_SECONDS = 45;

    public record Sent(String email, int expiresInMinutes) {
    }

    private record Pending(String email, String codeHash, LocalDateTime expiresAt, int attempts,
                           LocalDateTime sentAt, LocalDateTime windowStart, int sends) {
    }

    private final EmailAddressService addresses;
    private final UserRepository userRepository;
    private final ParoisseRepository paroisseRepository;
    private final PasswordResetTokenRepository resetTokens;
    private final TenantAccessService tenantAccess;
    private final UserMapper userMapper;
    private final ParoisseMapper paroisseMapper;
    private final PasswordEncoder passwordEncoder;
    private final AppMailService mail;
    private final AdministrativeAuditService audit;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    @Transactional
    public Sent sendToUser(UUID userId, String rawEmail) {
        User user = findUser(userId);
        String email = require(rawEmail);
        if (email.equalsIgnoreCase(user.getEmail()) && user.getEmailVerifiedAt() != null) {
            throw new BusinessRuleException("Cette adresse est déjà la vôtre, et elle est confirmée.");
        }
        addresses.requireFree(email, userId);
        return send("USER", userId, email, "votre compte Missanye");
    }

    @Transactional(noRollbackFor = BusinessRuleException.class)
    @CacheEvict(cacheNames = CacheConfig.AUTH_USER_DETAILS, allEntries = true)
    public UserResponse confirmUser(UUID userId, String code) {
        User user = findUser(userId);
        String email = check("USER", userId, code);
        addresses.requireFree(email, userId);
        String previous = user.getEmail();
        boolean previousConfirmed = user.getEmailVerifiedAt() != null;
        LocalDateTime now = LocalDateTime.now(clock);
        user.setEmail(email);
        user.setEmailVerifiedAt(now);
        user = userRepository.saveAndFlush(user);
        UserResponse response = userMapper.toResponse(user);
        // Un lien envoyé à l'ancienne adresse ne doit plus ouvrir le compte.
        resetTokens.invalidateUnusedForUser(user, now);
        audit.record("USER_EMAIL_CONFIRMED", "USER", userId, null, "Adresse e-mail confirmée par son titulaire");
        if (previousConfirmed && !email.equalsIgnoreCase(previous)) {
            mail.sendTextAsync(previous, "Votre adresse e-mail a changé — Missanye", """
                    Bonjour,

                    L'adresse e-mail de votre compte Missanye (%s) vient d'être remplacée. Vous ne recevrez plus de messages ici.

                    Si vous n'êtes pas à l'origine de ce changement, prévenez tout de suite l'administrateur de votre paroisse.

                    — Missanye
                    """.formatted(response.username()));
        }
        return response;
    }

    @Transactional
    public Sent sendToParish(UUID parishId, String rawEmail) {
        Paroisse parish = findParish(parishId);
        String email = require(rawEmail);
        if (email.equalsIgnoreCase(parish.getEmail()) && parish.getEmailVerifiedAt() != null) {
            throw new BusinessRuleException("Cette adresse est déjà celle de la paroisse, et elle est confirmée.");
        }
        return send("PARISH", parishId, email, "la paroisse " + parish.getNom());
    }

    @Transactional(noRollbackFor = BusinessRuleException.class)
    public ParoisseResponse confirmParish(UUID parishId, String code) {
        Paroisse parish = findParish(parishId);
        parish.setEmail(check("PARISH", parishId, code));
        parish.setEmailVerifiedAt(LocalDateTime.now(clock));
        audit.record("PARISH_EMAIL_CONFIRMED", "PARISH", parishId, parishId, "Adresse e-mail de la paroisse confirmée");
        return paroisseMapper.modelToDto(paroisseRepository.save(parish));
    }

    private Sent send(String type, UUID owner, String email, String subjectOf) {
        LocalDateTime now = LocalDateTime.now(clock);
        // Deux clics rapprochés attendent leur tour et ne partent pas deux fois.
        jdbc.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?, 52))", type + owner);
        Pending last = pending(type, owner);
        if (last != null && last.email().equals(email) && last.sentAt().isAfter(now.minusSeconds(RESEND_SECONDS))) {
            throw new BusinessRuleException("Un code vient de partir. Attendez une minute avant d'en demander un autre.");
        }
        boolean sameHour = last != null && last.windowStart().isAfter(now.minusHours(1));
        if (sameHour && last.sends() >= MAX_SENDS_PER_HOUR) {
            throw new BusinessRuleException("Trop de codes demandés. Réessayez dans une heure.");
        }
        String code = "%06d".formatted(random.nextInt(1_000_000));
        jdbc.update("""
                INSERT INTO email_confirmation(owner_type, owner_public_id, email, code_hash, expires_at, sent_at, window_start, sends)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (owner_type, owner_public_id) DO UPDATE SET email = excluded.email, code_hash = excluded.code_hash,
                    expires_at = excluded.expires_at, attempts = 0, sent_at = excluded.sent_at,
                    window_start = excluded.window_start, sends = excluded.sends
                """, type, owner, email, passwordEncoder.encode(code), now.plusMinutes(CODE_MINUTES), now,
                sameHour ? last.windowStart() : now, sameHour ? last.sends() + 1 : 1);
        try {
            mail.sendText(email, code + " : votre code Missanye", """
                    Bonjour,

                    Cette adresse vient d'être indiquée pour %s.

                    Votre code : %s

                    Recopiez-le dans Missanye pour confirmer l'adresse. Il est valable %d minutes.
                    Si vous n'avez rien demandé, ignorez ce message : rien ne changera.

                    — Missanye
                    """.formatted(subjectOf, code, CODE_MINUTES));
        } catch (MailException ex) {
            log.warn("Code de confirmation non envoyé : {}", ex.getClass().getSimpleName());
            throw new BusinessRuleException("Le code n'a pas pu partir. Vérifiez l'adresse, puis réessayez.");
        }
        return new Sent(email, CODE_MINUTES);
    }

    /** Rend l'adresse confirmée. Chaque essai raté compte, même si la demande est refusée. */
    private String check(String type, UUID owner, String rawCode) {
        LocalDateTime now = LocalDateTime.now(clock);
        // L'essai est compté avant la comparaison : des essais simultanés ne dépassent pas la limite.
        int counted = jdbc.update("""
                UPDATE email_confirmation SET attempts = attempts + 1
                WHERE owner_type = ? AND owner_public_id = ? AND attempts < ? AND expires_at > ?
                """, type, owner, MAX_ATTEMPTS, now);
        if (counted == 0) {
            throw new BusinessRuleException("Ce code n'est plus valable. Demandez-en un nouveau.");
        }
        Pending waiting = pending(type, owner);
        String code = rawCode == null ? "" : rawCode.replaceAll("\\s", "");
        if (!passwordEncoder.matches(code, waiting.codeHash())) {
            throw new BusinessRuleException(waiting.attempts() >= MAX_ATTEMPTS
                    ? "Code incorrect. Demandez un nouveau code."
                    : "Code incorrect. Recopiez les 6 chiffres reçus par e-mail.");
        }
        jdbc.update("DELETE FROM email_confirmation WHERE owner_type = ? AND owner_public_id = ?", type, owner);
        return waiting.email();
    }

    private Pending pending(String type, UUID owner) {
        return jdbc.query("SELECT * FROM email_confirmation WHERE owner_type = ? AND owner_public_id = ?",
                (row, index) -> new Pending(row.getString("email"), row.getString("code_hash"),
                        row.getTimestamp("expires_at").toLocalDateTime(), row.getInt("attempts"),
                        row.getTimestamp("sent_at").toLocalDateTime(), row.getTimestamp("window_start").toLocalDateTime(),
                        row.getInt("sends")), type, owner).stream().findFirst().orElse(null);
    }

    private String require(String rawEmail) {
        if (!StringUtils.hasText(rawEmail)) {
            throw new BusinessRuleException("Écrivez l'adresse e-mail.");
        }
        return addresses.requireReachable(rawEmail);
    }

    private User findUser(UUID id) {
        return userRepository.findByPublicIdAndStatusDelFalse(id)
                .orElseThrow(() -> new ResourceNotFoundException("Compte introuvable"));
    }

    private Paroisse findParish(UUID id) {
        Paroisse parish = paroisseRepository.findByPublicIdAndStatusDelFalse(id)
                .orElseThrow(() -> new ResourceNotFoundException("Paroisse introuvable"));
        tenantAccess.checkParoisseAccess(parish);
        return parish;
    }
}
