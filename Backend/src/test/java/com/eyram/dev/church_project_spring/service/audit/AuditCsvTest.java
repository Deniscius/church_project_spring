package com.eyram.dev.church_project_spring.service.audit;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class AuditCsvTest {
    @Test void neutralizesFormulasAndQuotesMultilineValues() {
        assertThat(AuditCsv.cell(" =HYPERLINK(\"bad\")")).isEqualTo("\"' =HYPERLINK(\"\"bad\"\")\"");
        assertThat(AuditCsv.cell("a,\"b\"\nc")).isEqualTo("\"a,\"\"b\"\"\nc\"");
        assertThat(AuditCsv.cell(null)).isEqualTo("\"\"");
    }
}
