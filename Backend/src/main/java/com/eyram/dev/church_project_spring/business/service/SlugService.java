package com.eyram.dev.church_project_spring.business.service;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Transforme un nom en identifiant court, sans accent ni espace. */
@Service
public class SlugService {

    private static final int DEFAULT_MAX = 12;
    private static final Set<String> NOISE_WORDS = Set.of(
            "paroisse", "quasi", "quasi-paroisse", "eglise", "église",
            "saint", "sainte", "st", "ste", "apotre", "apôtre", "bienheureux", "bienheureuse"
    );

    public String slugify(String raw) {
        return slugify(raw, DEFAULT_MAX);
    }

    public String slugify(String raw, int maxLen) {
        if (!StringUtils.hasText(raw)) {
            return "paroisse";
        }
        String normalized = Normalizer.normalize(raw, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (normalized.startsWith("paroisse-")) {
            normalized = normalized.substring("paroisse-".length());
        }
        if (normalized.startsWith("quasi-paroisse-")) {
            normalized = normalized.substring("quasi-paroisse-".length());
        }
        if (!StringUtils.hasText(normalized)) {
            return "paroisse";
        }

        // Garde les mots significatifs (ex. "Maria Auxiliadora / Gbényédzi" → maria-gbenyedzi)
        String compact = Arrays.stream(normalized.split("-"))
                .filter(StringUtils::hasText)
                .filter(part -> !NOISE_WORDS.contains(part))
                .filter(part -> part.length() > 1)
                .collect(Collectors.joining("-"));
        if (!StringUtils.hasText(compact)) {
            compact = normalized;
        }

        if (compact.length() > maxLen) {
            compact = compact.substring(0, maxLen).replaceAll("-+$", "");
        }
        return StringUtils.hasText(compact) ? compact : "paroisse";
    }
}
