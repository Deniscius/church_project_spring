package com.eyram.dev.church_project_spring.business.service.email;

import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.entities.User;
import com.eyram.dev.church_project_spring.business.enums.UserRole;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseAccessRepository;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.IDN;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;

/**
 * Règles communes à toutes les adresses e-mail saisies : forme, domaine qui reçoit du courrier, adresse libre.
 * Seul un code reçu à l'adresse ({@link EmailConfirmationService}) prouve que la boîte existe.
 */
@Service
public class EmailAddressService {

    private static final int MAX_LENGTH = 150;

    private final UserRepository userRepository;
    private final ParoisseAccessRepository accessRepository;
    private final MailDomainLookup lookup;
    private final boolean checkDomain;
    private final Cache<String, MailDomainLookup.Answer> answers = Caffeine.newBuilder()
            .maximumSize(5_000).expireAfterWrite(Duration.ofHours(1)).build();

    public EmailAddressService(
            UserRepository userRepository,
            ParoisseAccessRepository accessRepository,
            MailDomainLookup lookup,
            @Value("${app.mail.check-domain:true}") boolean checkDomain
    ) {
        this.userRepository = userRepository;
        this.accessRepository = accessRepository;
        this.lookup = lookup;
        this.checkDomain = checkDomain;
    }

    /** Adresse nettoyée, ou {@code null} si rien n'est écrit. */
    public String normalize(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String email = raw.strip().toLowerCase(Locale.ROOT);
        if (email.length() > MAX_LENGTH || !email.matches("[^@\\s]+@[^@\\s.]+(\\.[^@\\s.]+)*\\.[^@\\s.]{2,}")) {
            throw new BusinessRuleException("Cette adresse e-mail est mal écrite. Exemple : prenom.nom@gmail.com");
        }
        return email;
    }

    /** Nettoie l'adresse et refuse un domaine qui n'existe pas ou qui ne reçoit pas de courrier. */
    public String requireReachable(String raw) {
        String email = normalize(raw);
        if (email == null || !checkDomain) {
            return email;
        }
        String domain = email.substring(email.indexOf('@') + 1);
        MailDomainLookup.Answer answer = answers.getIfPresent(domain);
        if (answer == null) {
            answer = look(domain);
            // Une panne passagère n'est pas retenue : la prochaine saisie sera vérifiée.
            if (answer != MailDomainLookup.Answer.UNKNOWN) {
                answers.put(domain, answer);
            }
        }
        if (answer == MailDomainLookup.Answer.NO_MAIL) {
            throw new BusinessRuleException("« " + domain + " » ne reçoit pas d'e-mails. Vérifiez la fin de l'adresse.");
        }
        return email;
    }

    private MailDomainLookup.Answer look(String domain) {
        try {
            return lookup.ask(IDN.toASCII(domain));
        } catch (IllegalArgumentException ex) {
            return MailDomainLookup.Answer.NO_MAIL;
        }
    }

    public boolean isTaken(String email, UUID exceptUser) {
        if (email == null) {
            return false;
        }
        return exceptUser == null
                ? userRepository.existsByEmailIgnoreCaseAndStatusDelFalse(email)
                : userRepository.existsByEmailIgnoreCaseAndStatusDelFalseAndPublicIdNot(email, exceptUser);
    }

    /** L'adresse sert aussi à se connecter : deux comptes ne peuvent pas la partager. */
    public void requireFree(String email, UUID exceptUser) {
        if (isTaken(email, exceptUser)) {
            throw new BusinessRuleException("Cette adresse e-mail est déjà utilisée par un autre compte.");
        }
    }

    /** Où écrire à une paroisse : son adresse, sinon celle de son responsable. {@code null} si aucune n'est connue. */
    public String contactOf(Paroisse paroisse) {
        if (paroisse == null) {
            return null;
        }
        if (StringUtils.hasText(paroisse.getEmail())) {
            return paroisse.getEmail().trim();
        }
        return accessRepository.findByParoisseAndStatusDelFalse(paroisse).stream()
                .filter(access -> Boolean.TRUE.equals(access.getActive()))
                .map(access -> access.getUser())
                .filter(user -> user != null && user.getRole() == UserRole.ADMIN
                        && Boolean.TRUE.equals(user.getIsActive()) && StringUtils.hasText(user.getEmail()))
                .map(User::getEmail)
                .findFirst().orElse(null);
    }
}
