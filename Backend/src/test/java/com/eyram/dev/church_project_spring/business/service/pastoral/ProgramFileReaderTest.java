package com.eyram.dev.church_project_spring.business.service.pastoral;

import static com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.Frequency;
import static org.assertj.core.api.Assertions.*;

import com.eyram.dev.church_project_spring.business.service.pastoral.ProgramModels.FileLine;
import com.eyram.dev.church_project_spring.business.service.pastoral.ProgramModels.Year;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class ProgramFileReaderTest {
    private static final Year YEAR = new Year(UUID.randomUUID(), "2027", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31), null, 0);

    private static byte[] zip(Map<String, String> parts) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            for (var part : parts.entrySet()) {
                zip.putNextEntry(new ZipEntry(part.getKey()));
                zip.write(part.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        return out.toByteArray();
    }

    private static String p(String text) {
        return "<w:p><w:r><w:t>" + text + "</w:t></w:r></w:p>";
    }

    private static String table(String[]... rows) {
        var xml = new StringBuilder("<w:tbl>");
        for (var row : rows) {
            xml.append("<w:tr>");
            for (var cell : row) xml.append("<w:tc>").append(p(cell)).append("</w:tc>");
            xml.append("</w:tr>");
        }
        return xml.append("</w:tbl>").toString();
    }

    private static List<FileLine> word(String body) throws Exception {
        return ProgramFileReader.read("Programme.docx", zip(Map.of("word/document.xml", "<w:document xmlns:w=\"w\"><w:body>" + body + "</w:body></w:document>")), YEAR);
    }

    @Test
    void readsAWordTableWithItsHeader() throws Exception {
        var lines = word(p("Programme annuel") + table(
                new String[]{"N°", "Dates", "Activités", "Heure", "Lieu"},
                new String[]{"1", "Samedi 13 février 2027", "Récollection de carême", "8h30 - 12h", "Salle paroissiale"},
                new String[]{"2", "Tous les jeudis", "Prière du groupe", "18 h", "Chapelle"},
                new String[]{"3", "Du 12 au 14 mars", "Retraite", "", ""},
                new String[]{"4", "1er samedi du mois", "Réunion du bureau", "16:00", "Salle"},
                new String[]{"5", "", "Pèlerinage", "", "Togoville"},
                new String[]{"6", "Lundi 13 février 2027", "Erreur de jour", "", ""},
                new String[]{"7", "30/02/2027", "Jour absent", "", ""},
                new String[]{"8", "12/04/2029", "Trop loin", "", ""}));
        assertThat(lines).extracting(FileLine::title).containsExactly("Récollection de carême", "Prière du groupe", "Retraite", "Réunion du bureau", "Pèlerinage", "Erreur de jour", "Jour absent", "Trop loin");
        var first = lines.get(0);
        assertThat(first.startsOn()).isEqualTo("2027-02-13");
        assertThat(first.time()).isEqualTo(LocalTime.of(8, 30));
        assertThat(first.durationMinutes()).isEqualTo(210);
        assertThat(first.place()).isEqualTo("Salle paroissiale");
        assertThat(first.warning()).isNull();
        assertThat(lines.get(1).frequency()).isEqualTo(Frequency.WEEKLY);
        assertThat(lines.get(1).weekday()).isEqualTo(DayOfWeek.THURSDAY);
        assertThat(lines.get(2).startsOn()).isEqualTo("2027-03-12");
        assertThat(lines.get(2).endsOn()).isEqualTo("2027-03-14");
        assertThat(lines.get(3).frequency()).isEqualTo(Frequency.FIRST_WEEKDAY);
        assertThat(lines.get(3).time()).isEqualTo(LocalTime.of(16, 0));
        assertThat(lines.get(4).startsOn()).isNull();
        assertThat(lines.get(4).warning()).contains("pas été trouvée");
        assertThat(lines.get(5).warning()).contains("tombe un samedi");
        assertThat(lines.get(6).startsOn()).isNull();
        assertThat(lines.get(7).warning()).contains("2027");
    }

    @Test
    void readsAPlainListOfSentencesUnderMonthTitles() throws Exception {
        var lines = word(p("Mouvement fictif") + p("Mars 2027") + table(new String[]{"Samedi 6", "Balade des jeunes"}) + p("Tous les vendredis : chapelet à la grotte, 17h30") + p("- 15 août : pèlerinage marial") + p("Le bureau vous remercie."));
        assertThat(lines).extracting(FileLine::title).containsExactly("Balade des jeunes", "Chapelet", "Pèlerinage marial");
        assertThat(lines.get(0).startsOn()).isEqualTo("2027-03-06");
        assertThat(lines.get(1).place()).isEqualTo("Grotte");
        assertThat(lines.get(1).time()).isEqualTo(LocalTime.of(17, 30));
        assertThat(lines.get(2).startsOn()).isEqualTo("2027-08-15");
        assertThat(lines.get(2).place()).isEqualTo(ProgramFileReader.NO_PLACE);
    }

    @Test
    void readsAnExcelSheetWithRealDatesAndTimes() throws Exception {
        long day = LocalDate.of(2027, 5, 8).toEpochDay() - LocalDate.of(1899, 12, 30).toEpochDay();
        var lines = ProgramFileReader.read("programme.XLSX", zip(Map.of(
                "xl/sharedStrings.xml", "<sst><si><t>Date</t></si><si><t>Heure</t></si><si><t>Thème</t></si><si><r><t>Journée </t></r><r><t>des familles</t></r></si></sst>",
                "xl/worksheets/sheet1.xml", "<worksheet><sheetData><row><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c><c r=\"D1\" t=\"s\"><v>2</v></c></row>"
                        + "<row><c r=\"A2\"><v>" + day + "</v></c><c r=\"B2\"><v>0.375</v></c><c r=\"D2\" t=\"s\"><v>3</v></c></row></sheetData></worksheet>")), YEAR);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).title()).isEqualTo("Journée des familles");
        assertThat(lines.get(0).startsOn()).isEqualTo("2027-05-08");
        assertThat(lines.get(0).time()).isEqualTo(LocalTime.of(9, 0));
    }

    @Test
    void refusesOtherFilesDamagedFilesAndExternalEntities() {
        assertThatThrownBy(() -> ProgramFileReader.read("programme.pdf", new byte[]{1}, YEAR)).isInstanceOf(BusinessRuleException.class).hasMessageContaining("Word");
        assertThatThrownBy(() -> ProgramFileReader.read("programme.docx", new byte[]{1, 2}, YEAR)).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> ProgramFileReader.read("programme.xlsx", new byte[2_000_001], YEAR)).isInstanceOf(BusinessRuleException.class).hasMessageContaining("2 Mo");
        assertThatThrownBy(() -> word(p("Bonjour"))).isInstanceOf(BusinessRuleException.class).hasMessageContaining("Aucune activité");
        assertThatThrownBy(() -> ProgramFileReader.read("a.docx", zip(Map.of("word/document.xml", "<!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><a><p><t>&x;</t></p></a>")), YEAR)).isInstanceOf(BusinessRuleException.class);
    }
}
