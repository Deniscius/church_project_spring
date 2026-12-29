package com.eyram.dev.church_project_spring.business.service.accounting;

import com.eyram.dev.church_project_spring.business.entities.DemandeReversement;
import com.eyram.dev.church_project_spring.business.entities.Paroisse;
import com.eyram.dev.church_project_spring.business.entities.User;
import com.eyram.dev.church_project_spring.business.enums.StatutReversement;
import com.eyram.dev.church_project_spring.business.enums.UserRole;
import com.eyram.dev.church_project_spring.business.repositories.ParoisseAccessRepository;
import com.eyram.dev.church_project_spring.business.repositories.UserRepository;
import com.eyram.dev.church_project_spring.notifications.AppMailService;
import com.eyram.dev.church_project_spring.business.service.email.EmailAddressService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.text.NumberFormat;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Notifications e-mail liées aux demandes de reversement.
 * Les échecs d'envoi sont journalisés sans bloquer le métier.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReversementMailNotifier {

    private static final NumberFormat FCFA = NumberFormat.getIntegerInstance(Locale.FRANCE);

    private final AppMailService appMailService;
    private final UserRepository userRepository;
    private final EmailAddressService emailAddressService;
    private final ParoisseAccessRepository paroisseAccessRepository;

    public void notifyComptablesNouvelleDemande(DemandeReversement demande) {
        String subject = "[Missanye] Nouvelle demande de reversement — " + safeParish(demande);
        String body = """
                Bonjour,

                Une paroisse a demandé un reversement.

                Paroisse : %s
                Montant : %s FCFA
                Demandé par : %s
                Banque : %s
                Titulaire : %s
                RIB / compte : %s
                Motif : %s
                Référence demande : %s

                Connectez-vous à l'espace Comptable Missanye pour traiter le virement
                (menu Reversements).

                — Missanye
                """.formatted(
                safeParish(demande),
                formatMontant(demande.getMontant()),
                blank(demande.getDemandeParNom()),
                blank(demande.getNomBanque()),
                blank(demande.getTitulaireCompte()),
                blank(demande.getIbanOrRib()),
                blank(demande.getMotif()),
                demande.getPublicId()
        );

        var comptables = userRepository
                .findByStatusDelFalseAndIsActiveTrueAndIsGlobalTrueAndRole(UserRole.COMPTABLE);
        if (comptables.isEmpty()) {
            log.warn("Demande de reversement {} sans COMPTABLE actif à notifier", demande.getPublicId());
            return;
        }
        for (User user : comptables) {
            sendQuietly(user.getEmail(), subject, body);
        }
    }

    /** Les responsables voient passer chaque demande : une erreur ou un abus se repère tout de suite. */
    public void notifyParoisseNouvelleDemande(DemandeReversement demande) {
        String body = """
                Bonjour,

                Un virement de l'argent reçu en ligne vient d'être demandé.

                Paroisse : %s
                Montant : %s FCFA
                Demandé par : %s
                Compte à créditer : %s, %s

                Vous recevrez un autre message quand le virement sera fait.
                Si cette demande vous surprend, parlez-en au comptable de la paroisse
                ou écrivez à l'équipe Missanye.

                Missanye
                """.formatted(
                safeParish(demande),
                formatMontant(demande.getMontant()),
                blank(demande.getDemandeParNom()),
                blank(demande.getNomBanque()),
                masked(demande.getIbanOrRib())
        );
        for (String to : recipients(demande.getParoisse(), EnumSet.of(UserRole.CURE, UserRole.ADMIN))) {
            sendQuietly(to, "[Missanye] Virement demandé pour " + safeParish(demande), body);
        }
    }

    /** Le compte à créditer est le point sensible : curé et comptable sont prévenus de tout changement. */
    public void notifyCompteBancaireModifie(Paroisse paroisse) {
        String body = """
                Bonjour,

                Le compte bancaire qui reçoit les virements de la paroisse vient de changer.

                Paroisse : %s
                Titulaire : %s
                Banque : %s
                Numéro : %s

                Si ce changement n'est pas normal, prévenez tout de suite l'administrateur
                de la paroisse et l'équipe Missanye.

                Missanye
                """.formatted(
                blank(paroisse.getNom()),
                blank(paroisse.getTitulaireCompte()),
                blank(paroisse.getNomBanque()),
                masked(paroisse.getIbanOrRib())
        );
        for (String to : recipients(paroisse, EnumSet.of(UserRole.CURE, UserRole.COMPTABLE_LOCAL))) {
            sendQuietly(to, "[Missanye] Compte bancaire modifié pour " + blank(paroisse.getNom()), body);
        }
    }

    public void notifyParoisseDecision(DemandeReversement demande) {
        Set<String> to = recipients(demande.getParoisse(), EnumSet.noneOf(UserRole.class));
        if (demande.getDemandeParPublicId() != null) {
            userRepository.findByPublicIdAndStatusDelFalse(demande.getDemandeParPublicId())
                    .filter(user -> Boolean.TRUE.equals(user.getIsActive()) && StringUtils.hasText(user.getEmail()))
                    .ifPresent(user -> to.add(user.getEmail().trim()));
        }
        if (to.isEmpty()) {
            log.info("Pas d'e-mail paroisse pour notifier la décision {}", demande.getPublicId());
            return;
        }

        boolean paye = demande.getStatut() == StatutReversement.PAYE;
        String subject = paye
                ? "[Missanye] Reversement effectué — " + safeParish(demande)
                : "[Missanye] Reversement rejeté — " + safeParish(demande);

        String body = paye
                ? """
                Bonjour,

                Le reversement demandé a été marqué comme payé.

                Paroisse : %s
                Montant : %s FCFA
                Référence virement : %s

                Vérifiez la réception sur le compte bancaire déclaré.

                — Missanye
                """.formatted(
                safeParish(demande),
                formatMontant(demande.getMontant()),
                blank(demande.getReferenceVirement())
                )
                : """
                Bonjour,

                La demande de reversement a été rejetée.

                Paroisse : %s
                Montant : %s FCFA
                Motif : %s

                Le montant a été remis à disposition sur le solde de la paroisse.
                Vous pouvez corriger les informations puis renouveler la demande.

                — Missanye
                """.formatted(
                safeParish(demande),
                formatMontant(demande.getMontant()),
                blank(demande.getMotif())
                );

        to.forEach(address -> sendQuietly(address, subject, body));
    }

    /** L'adresse de la paroisse et les membres actifs ayant ces rôles, une seule fois chacun. */
    private Set<String> recipients(Paroisse paroisse, Set<UserRole> roles) {
        Set<String> addresses = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        String contact = emailAddressService.contactOf(paroisse);
        if (StringUtils.hasText(contact)) {
            addresses.add(contact.trim());
        }
        if (!roles.isEmpty()) {
            paroisseAccessRepository.findByParoisseAndStatusDelFalse(paroisse).stream()
                    .filter(access -> Boolean.TRUE.equals(access.getActive()))
                    .map(access -> access.getUser())
                    .filter(user -> user != null && roles.contains(user.getRole())
                            && Boolean.TRUE.equals(user.getIsActive()) && StringUtils.hasText(user.getEmail()))
                    .forEach(user -> addresses.add(user.getEmail().trim()));
        }
        return addresses;
    }

    private static String masked(String account) {
        if (!StringUtils.hasText(account)) {
            return "numéro non renseigné";
        }
        String value = account.trim();
        return "numéro finissant par " + value.substring(Math.max(0, value.length() - 4));
    }

    private void sendQuietly(String to, String subject, String body) {
        if (!StringUtils.hasText(to)) {
            return;
        }
        try {
            appMailService.sendTextAsync(to.trim(), subject, body);
        } catch (Exception ex) {
            log.warn("Notification reversement non envoyée à {}: {}", to, ex.getMessage());
        }
    }

    private static String safeParish(DemandeReversement demande) {
        if (demande.getParoisse() == null || !StringUtils.hasText(demande.getParoisse().getNom())) {
            return "Paroisse";
        }
        return demande.getParoisse().getNom();
    }

    private static String blank(String value) {
        return StringUtils.hasText(value) ? value.trim() : "—";
    }

    private static String formatMontant(Integer montant) {
        if (montant == null) {
            return "0";
        }
        return FCFA.format(montant);
    }
}
