package com.eyram.dev.church_project_spring.notifications;

import com.eyram.dev.church_project_spring.notifications.internal.SmsOutbox;
import java.text.Normalizer;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** SMS transactionnels : un message, une référence, un seul envoi payé. */
@Service
@RequiredArgsConstructor
public class SmsService {
    /** Au-delà, l'opérateur facture deux SMS. */
    public static final int ONE_SMS = 160;
    private static final String GSM =
            "@£$¥èéùìòÇØøÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà";

    public record Usage(long nombre, long coutEstime) {}

    private final SmsOutbox outbox;
    private final SmsProperties properties;

    /** Rejoint la transaction en cours. La même référence n'est jamais envoyée deux fois. */
    public void send(String reference, String phone, String text) {
        String to = togolese(phone);
        if (!properties.ready() || to == null) return;
        String plain = plain(text);
        outbox.enqueue(reference, to, plain.length() > ONE_SMS ? plain.substring(0, ONE_SMS) : plain);
    }

    public Usage usage(LocalDateTime from, LocalDateTime until) {
        long sent = outbox.sentBetween(from, until);
        return new Usage(sent, sent * properties.getUnitCostXof());
    }

    /** Numéro togolais au format international, ou rien : l'étranger coûte plus cher et garde l'e-mail. */
    static String togolese(String phone) {
        if (phone == null) return null;
        String digits = phone.replaceAll("\\D", "").replaceFirst("^00", "");
        if (digits.length() == 8) digits = "228" + digits;
        return digits.matches("228[79]\\d{7}") ? "+" + digits : null;
    }

    /** Un seul caractère hors alphabet GSM ramène un SMS à 70 caractères : on garde la lettre, sans son accent. */
    public static String plain(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (char c : text.replace('’', '\'').replace("œ", "oe").replace("Œ", "Oe").replaceAll("[\\s\\u00A0\\u202F]+", " ").trim().toCharArray()) {
            if (GSM.indexOf(c) >= 0) out.append(c);
            else
                for (char base : Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).toCharArray())
                    if (GSM.indexOf(base) >= 0) out.append(base);
        }
        return out.toString();
    }
}
