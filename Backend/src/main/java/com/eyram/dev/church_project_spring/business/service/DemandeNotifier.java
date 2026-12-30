package com.eyram.dev.church_project_spring.business.service;

import com.eyram.dev.church_project_spring.notifications.MailRequestLimits;
import java.time.Duration;
import com.eyram.dev.church_project_spring.business.config.DemandePaymentProperties;
import com.eyram.dev.church_project_spring.business.entities.Demande;
import com.eyram.dev.church_project_spring.business.entities.DemandeDate;
import com.eyram.dev.church_project_spring.business.enums.ModePaiement;
import com.eyram.dev.church_project_spring.business.repositories.DemandeDateRepository;
import com.eyram.dev.church_project_spring.notifications.AppMailService;
import com.eyram.dev.church_project_spring.notifications.SmsService;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * Confirme au fidèle chaque étape de sa demande. L'e-mail est gratuit et suit toutes les étapes ;
 * le SMS, payant, est gardé pour le paiement en ligne. L'intention n'y figure jamais.
 */
@Service
@RequiredArgsConstructor
public class DemandeNotifier {
    private static final DateTimeFormatter LONG_DAY = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH);
    private static final DateTimeFormatter SHORT_DAY = DateTimeFormatter.ofPattern("dd/MM");
    private static final int PARISH_IN_SMS = 40;

    private final DemandeDateRepository dates;
    private final AppMailService mail;
    private final SmsService sms;
    private final DemandePaymentProperties properties;
    private final MailRequestLimits mailLimits;

    /** Au guichet, le fidèle repart avec son reçu : rien à confirmer. */
    public void created(Demande demande, boolean mustBeAccepted) {
        if (atCounter(demande) || !StringUtils.hasText(demande.getEmailFidele())) return;
        // L'adresse est écrite librement par le visiteur : au-delà, la demande est gardée sans autre e-mail.
        if (!mailLimits.allow("demande", demande.getEmailFidele(), Duration.ZERO, 10)) return;
        String next = mustBeAccepted
                ? "La paroisse doit d'abord accepter cette messe. Vous recevrez sa réponse par e-mail."
                : "Il reste à payer. Le total, frais compris, s'affiche avant le paiement :\n" + trackingUrl(demande);
        email(demande, "Votre demande de messe est enregistrée", "Votre demande de messe est bien enregistrée.", next);
    }

    public void paid(Demande demande, int amount) {
        List<DemandeDate> masses = dates.findByDemandeAndStatusDelFalseOrderByOrdreAsc(demande);
        email(demande, "Votre paiement est confirmé",
                "Votre paiement de " + amount + " F CFA est confirmé. Vous n'avez plus rien à faire.",
                "Votre reçu se trouve ici :\n" + trackingUrl(demande));
        sms.send("PAID:" + demande.getCodeSuivie(), demande.getTelFidele(), paidText(demande, masses, amount));
    }

    /** À appeler avant d'archiver les dates de la demande. */
    public void cancelled(Demande demande, boolean unpaid) {
        if (atCounter(demande)) return;
        email(demande, "Votre demande de messe est annulée",
                unpaid ? "Votre demande de messe a été annulée, car elle n'a pas été payée à temps."
                        : "Votre demande de messe a été annulée.",
                unpaid ? "Vous pouvez en refaire une à tout moment sur le site."
                        : "Pour en savoir plus, adressez-vous au secrétariat de la paroisse.");
    }

    /** Un seul SMS : on retire d'abord le nom de la personne qui a déposé, puis celui du fidèle. */
    static String paidText(Demande demande, List<DemandeDate> masses, int amount) {
        String forWhom = fidele(demande) == null ? "" : " au nom " + of(fidele(demande));
        String by = StringUtils.hasText(demande.getNomCoursier()) ? " faite par " + demande.getNomCoursier().trim() : "";
        String parish = demande.getParoisse().getNom().trim().replaceFirst("(?i)^paroisse\\s+", "");
        if (parish.length() > PARISH_IN_SMS) parish = parish.substring(0, PARISH_IN_SMS).trim();
        String end = ": " + parish + (masses.isEmpty() ? "" : ", " + when(masses, demande, false))
                + ". Code " + demande.getCodeSuivie();
        String start = "Missanye: " + amount + " F bien payés. Demande de messe";
        return Stream.of(by + forWhom, forWhom, "")
                .map(names -> SmsService.plain(start + names + end))
                .filter(text -> text.length() <= SmsService.ONE_SMS)
                .findFirst()
                .orElseGet(() -> SmsService.plain("Missanye: " + amount + " F bien payés. Code " + demande.getCodeSuivie()));
    }

    private void email(Demande demande, String subject, String what, String next) {
        if (!StringUtils.hasText(demande.getEmailFidele())) return;
        List<DemandeDate> masses = dates.findByDemandeAndStatusDelFalseOrderByOrdreAsc(demande);
        String facts = Stream.of(
                        line("Au nom de", fidele(demande)),
                        line("Faite par", demande.getNomCoursier()),
                        line("Paroisse", demande.getParoisse().getNom()),
                        line("Messe", masses.isEmpty() ? null : when(masses, demande, true)),
                        line("Code de suivi", demande.getCodeSuivie()))
                .filter(StringUtils::hasText)
                .collect(Collectors.joining("\n"));
        mail.sendTextAsync(demande.getEmailFidele().trim(), subject + " (" + demande.getCodeSuivie() + ")",
                "Bonjour" + (fidele(demande) == null ? "" : " " + fidele(demande)) + ",\n\n"
                        + what + "\n\n" + facts + "\n\n" + next + "\n\nMissanye\n");
    }

    private static String line(String label, String value) {
        return StringUtils.hasText(value) ? label + " : " + value.trim() : null;
    }

    private static String when(List<DemandeDate> masses, Demande demande, boolean full) {
        DemandeDate first = masses.get(0);
        String day = first.getDateCelebration().format(full ? LONG_DAY : SHORT_DAY);
        LocalTime time = Stream.of(first.getHeurePersonnalisee(),
                        first.getHoraire() == null ? null : first.getHoraire().getHeureCelebration(),
                        demande.getHeurePersonnalisee(),
                        demande.getHoraire() == null ? null : demande.getHoraire().getHeureCelebration())
                .filter(java.util.Objects::nonNull).findFirst().orElse(null);
        String hour = time == null ? "" : " à " + time.getHour() + "h" + (time.getMinute() == 0 ? "" : "%02d".formatted(time.getMinute()));
        String text = (full ? "" : "le ") + day + hour;
        if (masses.size() == 1) return text;
        return full ? masses.size() + " messes, à partir du " + text : masses.size() + " messes dès " + text;
    }

    private static String fidele(Demande demande) {
        String name = Stream.of(demande.getPrenomFidele(), demande.getNomFidele())
                .filter(StringUtils::hasText).map(String::trim).collect(Collectors.joining(" "));
        return name.isEmpty() || name.equals(com.eyram.dev.church_project_spring.business.utils.FideleNameUtils.DEFAULT) ? null : name;
    }

    private static String of(String name) {
        return (SmsService.plain(name).matches("(?i)[aeiouéèy].*") ? "d'" : "de ") + name;
    }

    private static boolean atCounter(Demande demande) {
        return demande.getTypePaiement() == null || demande.getTypePaiement().getMode() == ModePaiement.ESPECES;
    }

    private String trackingUrl(Demande demande) {
        String base = StringUtils.hasText(properties.getPublicBaseUrl())
                ? properties.getPublicBaseUrl().replaceAll("/+$", "") : "http://localhost:5173";
        return base + "/suivi/resultat?code=" + demande.getCodeSuivie();
    }
}
