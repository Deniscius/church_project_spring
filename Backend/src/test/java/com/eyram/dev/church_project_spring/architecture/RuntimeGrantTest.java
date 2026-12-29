package com.eyram.dev.church_project_spring.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import org.junit.jupiter.api.Test;

/**
 * En production, l'application n'utilise pas le compte propriétaire des tables : une table créée sans
 * droits explicites y est inaccessible, alors que tous les autres tests passent.
 */
class RuntimeGrantTest {
    /** Le script configure_runtime_role.sql a donné les droits sur les tables plus anciennes. */
    private static final int FIRST_CHECKED = 45;
    private static final Pattern CREATED = Pattern.compile("(?i)CREATE\\s+TABLE\\s+(?:IF\\s+NOT\\s+EXISTS\\s+)?(\\w+)");
    private static final Pattern GRANTED = Pattern.compile("(?is)GRANT\\s+[^;]*?\\sON\\s+([^;]*?)\\s+TO\\s+missanye_runtime");

    @Test
    void everyNewTableIsReadableByTheProductionAccount() throws IOException {
        Set<String> created = new TreeSet<>();
        Set<String> granted = new HashSet<>();
        try (var files = Files.list(Path.of("src/main/resources/db/migration"))) {
            for (Path file : files.toList()) {
                Matcher version = Pattern.compile("V(\\d+)__.*\\.sql").matcher(file.getFileName().toString());
                if (!version.matches() || Integer.parseInt(version.group(1)) < FIRST_CHECKED) continue;
                String sql = Files.readString(file).replaceAll("(?m)--.*$", "");
                CREATED.matcher(sql).results().forEach(m -> created.add(m.group(1).toLowerCase(Locale.ROOT)));
                GRANTED.matcher(sql).results().forEach(m -> granted.addAll(
                        List.of(m.group(1).toLowerCase(Locale.ROOT).replace("table ", "").trim().split("\\s*,\\s*"))));
            }
        }
        assertThat(created).contains("email_confirmation", "stored_file");
        assertThat(granted).as("tables sans droits pour missanye_runtime").containsAll(created);
    }
}
