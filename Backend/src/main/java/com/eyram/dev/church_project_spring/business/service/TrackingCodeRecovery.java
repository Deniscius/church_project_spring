package com.eyram.dev.church_project_spring.business.service;

import com.eyram.dev.church_project_spring.business.config.DemandePaymentProperties;
import com.eyram.dev.church_project_spring.business.entities.Demande;
import com.eyram.dev.church_project_spring.business.repositories.DemandeRepository;
import com.eyram.dev.church_project_spring.notifications.AppMailService;
import com.eyram.dev.church_project_spring.shared.PlatformDatabaseScope;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Code de suivi perdu. Un numéro de téléphone n'est pas un secret et une intention est intime : les codes
 * partent à l'adresse e-mail donnée avec chaque demande, et rien n'est dit à l'écran.
 */
@Service
@RequiredArgsConstructor
public class TrackingCodeRecovery {
    private static final int MAX_REQUESTS = 10;
    private final Cache<String, Boolean> recent =
            Caffeine.newBuilder().expireAfterWrite(Duration.ofMinutes(5)).maximumSize(10_000).build();

    private final DemandeRepository demandes;
    private final AppMailService mail;
    private final DemandePaymentProperties properties;

    @Transactional
    @PlatformDatabaseScope
    public void sendByPhone(String telephone) {
        Set<String> phones = variants(telephone);
        if (phones.isEmpty()) return;
        // La même personne ne reçoit pas un message à chaque clic.
        if (recent.asMap().putIfAbsent(phones.iterator().next().replaceFirst("^(\\+|00)", ""), true) != null) return;

        Map<String, List<Demande>> byAddress = demandes
                .findRecentWithEmailByTelFideleIn(phones, PageRequest.of(0, MAX_REQUESTS)).stream()
                .collect(Collectors.groupingBy(d -> d.getEmailFidele().trim().toLowerCase(Locale.ROOT),
                        LinkedHashMap::new, Collectors.toList()));
        byAddress.forEach(this::send);
    }

    private void send(String email, List<Demande> found) {
        String lines = found.stream()
                .map(d -> d.getCodeSuivie() + ", " + d.getParoisse().getNom().trim())
                .collect(Collectors.joining("\n"));
        String base = StringUtils.hasText(properties.getPublicBaseUrl())
                ? properties.getPublicBaseUrl().replaceAll("/+$", "") : "http://localhost:5173";
        mail.sendTextAsync(email, found.size() == 1 ? "Votre code de suivi" : "Vos codes de suivi", """
                Bonjour,

                Vous avez demandé à retrouver %s :

                %s

                Pour suivre une demande, recopiez son code sur cette page :
                %s/suivi

                Si vous n'avez rien demandé, ignorez ce message.

                Missanye
                """.formatted(found.size() == 1 ? "votre demande de messe" : "vos demandes de messe", lines, base));
    }

    private static Set<String> variants(String raw) {
        String compact = raw == null ? "" : raw.trim().replaceAll("[\\s.\\-()]", "");
        if (compact.length() < 8) return Set.of();
        String digits = compact.replaceFirst("^(\\+|00)", "");
        Set<String> out = new LinkedHashSet<>();
        out.add("+" + digits);
        out.add(digits);
        out.add(compact);
        return out;
    }
}
