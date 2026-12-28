package com.eyram.dev.church_project_spring.monitoring.internal;

import java.util.regex.Pattern;

/** Retire des messages techniques ce qui pourrait identifier une personne, une demande ou un secret. */
final class Redactor {
    private static final Pattern POSTGRES_DETAIL = Pattern.compile("(?is)\\b(detail|détail)\\s*:.*?(?=\\]|$)");
    private static final Pattern EMAIL = Pattern.compile("[\\p{L}0-9._%+-]+@[\\p{L}0-9.-]+");
    private static final Pattern QUERY = Pattern.compile("\\?[^\\s\"')]+=[^\\s\"')]*");
    private static final Pattern UUID = Pattern.compile(
            "(?i)\\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\b");
    private static final Pattern TRACKING = Pattern.compile("\\b(MS|FAC)-[A-Z0-9-]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern TOKEN = Pattern.compile("(?<![\\w.])(?=[\\w+/=-]*\\d)(?=[\\w+/=-]*[A-Za-z])[\\w+/=-]{24,}");
    private static final Pattern NUMBER = Pattern.compile("\\+?\\d(?:[ .-]?\\d){6,}");
    private static final Pattern VALUE = Pattern.compile("=\\([^)]*\\)");
    /** Garde les noms techniques entre guillemets (contrainte, table), masque les valeurs saisies. */
    private static final Pattern QUOTED = Pattern.compile("([\"'«])(?![\\w.]+[\"'»])[^\"'»]{1,400}[\"'»]");

    private Redactor() {}

    static String clean(String text, int max) {
        if (text == null || text.isBlank()) return null;
        String value = text.length() > 4000 ? text.substring(0, 4000) : text;
        value = POSTGRES_DETAIL.matcher(value).replaceAll("");
        value = EMAIL.matcher(value).replaceAll("[e-mail]");
        value = QUERY.matcher(value).replaceAll("");
        value = UUID.matcher(value).replaceAll("[id]");
        value = TRACKING.matcher(value).replaceAll("[code]");
        value = TOKEN.matcher(value).replaceAll("[jeton]");
        value = NUMBER.matcher(value).replaceAll("[numéro]");
        value = VALUE.matcher(value).replaceAll("=(…)");
        value = QUOTED.matcher(value).replaceAll("« … »");
        value = value.replace('\u0000', ' ').replaceAll("\\s+", " ").strip();
        if (value.isEmpty()) return null;
        return value.length() > max ? value.substring(0, max - 1) + "…" : value;
    }

    /** Chemin d'écran sans identifiant : « /admin/demandes/12ab… » devient « /admin/demandes/:id ». */
    static String path(String path) {
        if (path == null || !path.startsWith("/")) return "/";
        String value = path.split("[?#]", 2)[0];
        StringBuilder result = new StringBuilder();
        for (String part : value.split("/")) {
            if (part.isEmpty()) continue;
            result.append('/').append(part.matches("[a-zA-Zéèà_-]{1,40}") ? part : ":id");
        }
        String cleaned = result.isEmpty() ? "/" : result.toString();
        return cleaned.length() > 180 ? cleaned.substring(0, 180) : cleaned;
    }
}
