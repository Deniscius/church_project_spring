package com.eyram.dev.church_project_spring.business.service.impl;

import com.eyram.dev.church_project_spring.business.entities.*;
import com.eyram.dev.church_project_spring.business.enums.StatutPaiementEnum;
import com.eyram.dev.church_project_spring.business.enums.StatutValidationEnum;
import com.eyram.dev.church_project_spring.business.config.DemandePaymentProperties;
import com.eyram.dev.church_project_spring.business.repositories.*;
import com.eyram.dev.church_project_spring.notifications.AppMailService;
import com.eyram.dev.church_project_spring.business.utils.FideleNameUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** E-mails de réponse de la paroisse et de rappel de paiement. */
@Slf4j
@Component
@RequiredArgsConstructor
class DemandeEmails {
    private final DemandePaymentProperties demandePaymentProperties;
    private final AppMailService appMailService;

    private static final DateTimeFormatter REMINDER_TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH' h 'mm");

    private static final DateTimeFormatter REMINDER_DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Réponse de la paroisse à une messe spéciale, avec la suite à donner. */
    void sendAnswer(Demande demande) {
        if (!StringUtils.hasText(demande.getEmailFidele())) {
            return;
        }
        boolean accepted = demande.getStatutValidation() == StatutValidationEnum.VALIDEE;
        String next;
        if (!accepted) {
            next = "Pour en parler ou choisir un autre jour, adressez-vous au secrétariat de la paroisse.";
        } else if (demande.getStatutPaiement() == StatutPaiementEnum.PAYE) {
            next = "Elle est déjà payée : vous n'avez plus rien à faire.";
        } else {
            next = "Il reste à payer " + demande.getMontant().toPlainString()
                    + " F CFA, sur le site ou au secrétariat :\n" + trackingUrl(demande);
        }
        String body = """
                Bonjour %s,

                %s %s votre demande de messe.

                Intention : %s
                Code de suivi : %s

                %s

                Missanye
                """.formatted(
                FideleNameUtils.format(demande.getPrenomFidele(), demande.getNomFidele()),
                demande.getParoisse().getNom(),
                accepted ? "a accepté" : "n'a pas pu accepter",
                demande.getIntention(),
                demande.getCodeSuivie(),
                next
        );
        appMailService.sendTextAsync(
                demande.getEmailFidele().trim(),
                (accepted ? "Votre demande de messe est acceptée" : "Réponse à votre demande de messe")
                        + " (" + demande.getCodeSuivie() + ")",
                body);
    }

    void sendUnpaidReminder(Demande demande, LocalDateTime celebrationAt) {
        String suiviUrl = trackingUrl(demande);
        String paroisseNom = demande.getParoisse() != null ? demande.getParoisse().getNom() : "votre paroisse";
        String fidel = FideleNameUtils.format(demande.getPrenomFidele(), demande.getNomFidele());

        String subject = "Rappel : paiement en attente — " + demande.getCodeSuivie();
        String body = """
                Bonjour %s,

                Votre demande d'intention à %s n'est pas encore réglée.
                Code de suivi : %s
                Première célébration : %s à %s
                Montant : %s FCFA

                Sans paiement, la demande pourra être annulée automatiquement
                à l'approche de la célébration.

                Suivre / payer : %s

                Missanye
                """.formatted(
                fidel,
                paroisseNom,
                demande.getCodeSuivie(),
                celebrationAt.toLocalDate().format(REMINDER_DATE_FORMAT),
                celebrationAt.toLocalTime().format(REMINDER_TIME_FORMAT),
                demande.getMontant() != null ? demande.getMontant().toPlainString() : "—",
                suiviUrl
        );

        appMailService.sendTextAsync(demande.getEmailFidele().trim(), subject, body);
        log.info("Rappel impayé mis en attente d’envoi pour la demande {}", demande.getCodeSuivie());
    }

    private String trackingUrl(Demande demande) {
        String base = StringUtils.hasText(demandePaymentProperties.getPublicBaseUrl())
                ? demandePaymentProperties.getPublicBaseUrl().replaceAll("/+$", "")
                : "http://localhost:5173";
        return base + "/suivi/resultat?code=" + demande.getCodeSuivie();
    }
}
