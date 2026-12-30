package com.eyram.dev.church_project_spring.business.service.billing;

import java.time.Duration;
import com.eyram.dev.church_project_spring.notifications.MailRequestLimits;
import com.eyram.dev.church_project_spring.business.DTO.response.InscriptionOtpVerifyResponse;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseInscriptionRepository;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.business.service.SlugService;
import com.eyram.dev.church_project_spring.business.service.email.EmailAddressService;
import com.eyram.dev.church_project_spring.notifications.AppMailService;
import com.eyram.dev.church_project_spring.business.utils.BusinessCodeGenerator;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.MailException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * OTP e-mail personnel pour l'inscription admin paroisse.
 * Après validation : preuve opaque ({@code otpProof}) + identifiant en JSON ;
 * le mot de passe n'est jamais renvoyé au client (e-mail uniquement).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InscriptionOtpService {

    private static final int OTP_TTL_SECONDS = 600;
    private static final int PROOF_TTL_SECONDS = 1800;
    private static final int MAX_ATTEMPTS = 5;
    /** L'envoi gratuit est limité chaque jour : le reste doit aller aux mots de passe et aux demandes. */
    private static final int MAX_CODES_PER_DAY = 80;

    private final AppMailService mailService;
    private final SlugService slugService;
    private final EmailAddressService emailAddressService;
    private final UserRepository userRepository;
    private final ParoisseInscriptionRepository inscriptionRepository;
    private final MailRequestLimits mailLimits;
    private final SecureRandom random = new SecureRandom();

    private final ConcurrentHashMap<String, OtpEntry> otps = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ProofEntry> proofs = new ConcurrentHashMap<>();

    public Map<String, Object> sendOtp(String emailRaw) {
        String email = emailAddressService.requireReachable(normalizeEmail(emailRaw));
        if (!mailLimits.allow("inscription-code", email, Duration.ofSeconds(45), 5)) {
            throw new BusinessRuleException(
                    "Un code vient déjà de partir à cette adresse. Regardez aussi les indésirables, puis réessayez plus tard.");
        }
        if (!mailLimits.allowToday("inscription-codes", MAX_CODES_PER_DAY)) {
            throw new BusinessRuleException("Trop d'inscriptions aujourd'hui. Réessayez demain.");
        }
        String code = String.format("%06d", random.nextInt(1_000_000));
        otps.put(email, new OtpEntry(code, Instant.now().plusSeconds(OTP_TTL_SECONDS), 0));

        try {
            mailService.sendText(
                email,
                "Code de vérification — Missanye",
                """
                        Bonjour,

                        Votre code de vérification pour l'inscription paroisse Missanye est : %s

                        Il expire dans 10 minutes. Si vous n'êtes pas à l'origine de cette demande, ignorez ce message.

                        — Missanye · www.missanye.com
                        """.formatted(code)
            );
        } catch (MailException ex) {
            otps.remove(email);
            throw new BusinessRuleException("Le code n'a pas pu partir. Vérifiez l'adresse, puis réessayez.");
        }

        return Map.of(
                "email", email,
                "expiresInSeconds", OTP_TTL_SECONDS,
                "message", "Un code à 6 chiffres a été envoyé à votre adresse e-mail."
        );
    }

    public InscriptionOtpVerifyResponse verifyOtp(
            String emailRaw,
            String codeRaw,
            String prenom,
            String nom,
            String nomParoisse
    ) {
        String email = normalizeEmail(emailRaw);
        String code = codeRaw == null ? "" : codeRaw.strip();
        // L'essai est compté avant d'être comparé : des envois simultanés ne donnent pas d'essais en plus.
        OtpEntry entry = otps.computeIfPresent(email,
                (key, known) -> new OtpEntry(known.code(), known.expiresAt(), known.attempts() + 1));
        if (entry == null || entry.expiresAt().isBefore(Instant.now())) {
            otps.remove(email);
            throw new BusinessRuleException("Code expiré ou inexistant. Demandez un nouveau code.");
        }
        if (entry.attempts() > MAX_ATTEMPTS) {
            otps.remove(email);
            throw new BusinessRuleException("Trop de tentatives. Demandez un nouveau code.");
        }
        if (!entry.code().equals(code)) {
            throw new BusinessRuleException("Code incorrect.");
        }
        if (otps.remove(email) == null) {
            throw new BusinessRuleException("Ce code a déjà servi. Demandez un nouveau code.");
        }
        // Dit seulement à qui a prouvé que l'adresse est la sienne.
        if (emailAddressService.isTaken(email, null)) {
            throw new BusinessRuleException(
                    "Cette adresse a déjà un compte Missanye. Connectez-vous, ou utilisez une autre adresse.");
        }

        String username = uniqueUsername(prenom, nom, nomParoisse);
        String password = generatePassword();
        String proof = UUID.randomUUID().toString();
        // Mot de passe uniquement en mémoire serveur + e-mail — jamais dans la réponse HTTP.
        proofs.put(proof, new ProofEntry(
                email,
                username,
                password,
                normalizeBinding(prenom),
                normalizeBinding(nom),
                normalizeBinding(nomParoisse),
                Instant.now().plusSeconds(PROOF_TTL_SECONDS)
        ));

        mailService.sendText(
                email,
                "Vos identifiants — Missanye",
                """
                        Bonjour %s %s,

                        Votre adresse e-mail a été vérifiée. Voici les identifiants de votre futur compte administrateur de paroisse :

                        Identifiant : %s
                        Mot de passe temporaire : %s

                        Ce mot de passe n'apparaît que dans cet e-mail (jamais dans l'application web).
                        Conservez-le précieusement. Après validation de votre dossier et activation de l'abonnement, vous vous connecterez avec cet identifiant ou avec cette adresse e-mail.

                        — Missanye · www.missanye.com
                        """.formatted(
                        prenom == null ? "" : prenom.trim(),
                        nom == null ? "" : nom.trim(),
                        username,
                        password
                )
        );

        return new InscriptionOtpVerifyResponse(
                email,
                proof,
                username,
                PROOF_TTL_SECONDS,
                "E-mail vérifié. Le mot de passe temporaire a été envoyé uniquement à votre adresse personnelle."
        );
    }

    public ProofEntry requireValidProof(
            String emailRaw,
            String proof,
            String expectedUsername,
            String expectedPrenom,
            String expectedNom,
            String expectedNomParoisse
    ) {
        String email = normalizeEmail(emailRaw);
        if (!StringUtils.hasText(proof)) {
            throw new BusinessRuleException("Vérification e-mail requise (OTP).");
        }
        String proofKey = proof.strip();
        ProofEntry entry = proofs.get(proofKey);
        if (entry == null || entry.expiresAt().isBefore(Instant.now())) {
            proofs.remove(proofKey);
            throw new BusinessRuleException("Session de vérification expirée. Recommencez la validation OTP.");
        }
        if (!entry.email().equals(email)) {
            throw new BusinessRuleException("L'e-mail ne correspond pas à la vérification OTP.");
        }
        if (StringUtils.hasText(expectedUsername)
                && !entry.username().equalsIgnoreCase(expectedUsername.strip())) {
            throw new BusinessRuleException("Identifiant incohérent avec la vérification OTP.");
        }
        if (!entry.prenom().equals(normalizeBinding(expectedPrenom))
                || !entry.nom().equals(normalizeBinding(expectedNom))
                || !entry.nomParoisse().equals(normalizeBinding(expectedNomParoisse))) {
            throw new BusinessRuleException(
                    "L'identité ou la paroisse a changé depuis la vérification OTP. Vérifiez de nouveau l'e-mail."
            );
        }
        if (!proofs.remove(proofKey, entry)) {
            throw new BusinessRuleException(
                    "Cette preuve de vérification a déjà été utilisée. Demandez un nouveau code."
            );
        }
        return entry;
    }

    public void consumeProof(String proof) {
        if (StringUtils.hasText(proof)) {
            proofs.remove(proof.strip());
        }
    }

    /** Purge des OTP / preuves expirés (évite la croissance mémoire indéfinie). */
    @Scheduled(fixedDelayString = "${app.inscription.otp-purge-ms:300000}")
    public void purgeExpired() {
        Instant now = Instant.now();
        int otpRemoved = 0;
        int proofRemoved = 0;
        for (var entry : otps.entrySet()) {
            if (entry.getValue().expiresAt().isBefore(now)) {
                otps.remove(entry.getKey(), entry.getValue());
                otpRemoved++;
            }
        }
        for (var entry : proofs.entrySet()) {
            if (entry.getValue().expiresAt().isBefore(now)) {
                proofs.remove(entry.getKey(), entry.getValue());
                proofRemoved++;
            }
        }
        if (otpRemoved > 0 || proofRemoved > 0) {
            log.debug("Purge OTP: {} codes, {} preuves expirés", otpRemoved, proofRemoved);
        }
    }

    /**
     * Identifiant lisible, centré paroisse :
     * {@code admin.saint-joseph}, sinon {@code admin.sj}, avec prénom si collision.
     */
    private String uniqueUsername(String prenom, String nom, String nomParoisse) {
        String parishSlug = StringUtils.hasText(nomParoisse)
                ? slugService.slugify(nomParoisse)
                : "";
        String initials = StringUtils.hasText(nomParoisse)
                ? BusinessCodeGenerator.parishInitials(nomParoisse).toLowerCase(Locale.ROOT)
                : "";
        String prenomSlug = slugService.slugify(prenom);
        String nomSlug = slugService.slugify(nom);

        String base;
        if (StringUtils.hasText(parishSlug) && !"paroisse".equals(parishSlug)) {
            base = "admin." + parishSlug;
        } else if (StringUtils.hasText(initials)) {
            base = "admin." + initials;
        } else if (StringUtils.hasText(prenomSlug) && StringUtils.hasText(nomSlug)
                && !"paroisse".equals(prenomSlug) && !"paroisse".equals(nomSlug)) {
            base = prenomSlug + "." + nomSlug;
        } else {
            base = "admin.paroisse";
        }

        if (base.length() > 70) {
            base = StringUtils.hasText(initials) ? "admin." + initials : base.substring(0, 70);
        }

        String candidate = base;
        int i = 2;
        while (userRepository.existsByUsernameIgnoreCaseAndStatusDelFalse(candidate)
                || inscriptionRepository.existsByAdminUsernameIgnoreCaseAndStatusDelFalse(candidate)) {
            // Collision : greffer le prénom puis un compteur
            if (i == 2 && StringUtils.hasText(prenomSlug) && !"paroisse".equals(prenomSlug)
                    && !base.contains("." + prenomSlug)) {
                candidate = base + "." + prenomSlug;
            } else {
                candidate = base + i;
            }
            i++;
            if (i > 99) {
                candidate = base + "-" + UUID.randomUUID().toString().substring(0, 4);
                break;
            }
        }
        return candidate.toLowerCase(Locale.ROOT);
    }

    private String generatePassword() {
        final String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        StringBuilder sb = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
        }
        return sb.toString();
    }

    private static String normalizeBinding(String value) {
        return value == null
                ? ""
                : value.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String normalizeEmail(String email) {
        if (!StringUtils.hasText(email)) {
            throw new BusinessRuleException("E-mail personnel requis.");
        }
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        if (!normalized.contains("@") || normalized.length() < 5) {
            throw new BusinessRuleException("E-mail personnel invalide.");
        }
        return normalized;
    }

    public record OtpEntry(String code, Instant expiresAt, int attempts) {
    }

    public record ProofEntry(
            String email,
            String username,
            String password,
            String prenom,
            String nom,
            String nomParoisse,
            Instant expiresAt
    ) {
    }
}
