package com.eyram.dev.church_project_spring.audit;

/** Quote every cell and neutralize spreadsheet formulas, including leading whitespace. */
public final class AuditCsv {
    private static final tools.jackson.databind.ObjectMapper JSON = new tools.jackson.databind.ObjectMapper();
    private AuditCsv() {}
    public static String cell(Object value) {
        String text;
        try { text = value instanceof java.util.Map ? JSON.writeValueAsString(value) : value == null ? "" : value.toString(); }
        catch(tools.jackson.core.JacksonException invalid) { throw new IllegalArgumentException("Invalid export structure"); }
        String stripped = text.stripLeading();
        if (!stripped.isEmpty() && "=+-@".indexOf(stripped.charAt(0)) >= 0) text = "'" + text;
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
