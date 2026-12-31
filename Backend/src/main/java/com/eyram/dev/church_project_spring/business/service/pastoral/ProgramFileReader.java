package com.eyram.dev.church_project_spring.business.service.pastoral;

import static com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.Frequency;
import static com.eyram.dev.church_project_spring.business.service.pastoral.ProgramModels.*;

import com.eyram.dev.church_project_spring.business.service.pastoral.ProgramModels.Year;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.Normalizer;
import java.time.*;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Lit le programme d'un groupe dans un fichier Word ou Excel. Rien n'est enregistré :
 * la personne relit chaque ligne, avec le texte d'origine à côté, avant de l'ajouter.
 */
final class ProgramFileReader {
    private static final int MAX_BYTES = 2_000_000;
    private static final int MAX_EXPANDED = 12_000_000;
    private static final int MAX_ROWS = 1_000;
    static final int MAX_LINES = 100;
    static final String NO_PLACE = "À préciser";

    private static final String DAY = "(lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche)";
    private static final String MONTH = "(janvier|fevrier|mars|avril|mai|juin|juillet|aout|septembre|octobre|novembre|decembre)";
    private static final List<String> DAYS = List.of("lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche");
    private static final List<String> MONTHS = List.of("janvier", "fevrier", "mars", "avril", "mai", "juin", "juillet", "aout", "septembre", "octobre", "novembre", "decembre");

    private static final Pattern MONTHLY = Pattern.compile("\\b(?:tous les |chaque |le |les )?(1er|premiere?s?|2e|2eme|deuxiemes?|seconds?|3e|3eme|troisiemes?|derniers?) " + DAY + "s?(?: (?:de chaque|du|par) mois)?\\b");
    private static final Pattern WEEKLY = Pattern.compile("\\b(?:tous les " + DAY + "s?|chaque " + DAY + "|(?:les )?" + DAY + "s)\\b");
    private static final Pattern RANGE = Pattern.compile("\\b(?:du )?(?:" + DAY + " )?(\\d{1,2})(?:er)?(?: " + MONTH + ")?(?: (\\d{4}))? ?(?:au|et|-|–) ?(?:" + DAY + " )?(\\d{1,2})(?:er)? " + MONTH + "(?: (\\d{4}))?\\b");
    private static final Pattern LONG_DATE = Pattern.compile("\\b(?:le )?(?:" + DAY + " )?(\\d{1,2})(?:er)? " + MONTH + "(?: (\\d{4}))?\\b");
    private static final Pattern SHORT_DATE = Pattern.compile("\\b(?:le )?(?:" + DAY + " )?(\\d{1,2}) ?[/.-] ?(\\d{1,2})(?: ?[/.-] ?(\\d{4}|\\d{2}))?\\b");
    private static final Pattern DAY_IN_MONTH = Pattern.compile("^(?:" + DAY + " )?(\\d{1,2})(?:er)?$");
    private static final Pattern MONTH_TITLE = Pattern.compile("^(?:mois (?:de |d ?['’] ?))?" + MONTH + "(?: (\\d{4}))?$");
    private static final Pattern TIME = Pattern.compile("\\b(?:a |de |vers )?(\\d{1,2}) ?(?:h|:|heures?)(?: ?([0-5]\\d))?(?: ?(?:a|-|–) ?(\\d{1,2}) ?(?:h|:|heures?)(?: ?([0-5]\\d))?)?(?![\\d/])");
    private static final Pattern PLACE = Pattern.compile("(?:\\b(?:a la|a l ?['’]|au|en|dans la|dans l ?['’]|lieu ?:) ?)?\\b((?:eglise|chapelle|salle|grotte|foyer|presbytere|centre|cour|sanctuaire|domicile)\\b[^,;:()]*)");

    private enum Column { DATE, TIME, TITLE, PLACE }

    /** Ce qui a été reconnu dans un texte, et ce qu'il en reste. */
    private record When(Frequency frequency, LocalDate from, LocalDate to, DayOfWeek weekday, String warning, String rest) {}

    private record Hour(LocalTime time, Integer minutes, String rest) {}

    private final Year year;
    private YearMonth month;

    private ProgramFileReader(Year year) {
        this.year = year;
    }

    static List<FileLine> read(String name, byte[] bytes, Year year) {
        var file = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (!file.endsWith(".docx") && !file.endsWith(".xlsx")) throw new BusinessRuleException("Choisissez un fichier Word (.docx) ou Excel (.xlsx). Pour un autre format, ajoutez les activités une par une.");
        if (bytes.length == 0 || bytes.length > MAX_BYTES) throw new BusinessRuleException("Choisissez un fichier de 2 Mo au plus.");
        List<FileLine> lines;
        try {
            lines = new ProgramFileReader(year).lines(file.endsWith(".docx") ? word(bytes) : excel(bytes));
        } catch (BusinessRuleException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessRuleException("Ce fichier ne s’ouvre pas. Enregistrez-le de nouveau depuis Word ou Excel, puis réessayez.");
        }
        if (lines.isEmpty()) throw new BusinessRuleException("Aucune activité n’a été reconnue dans ce fichier. Ajoutez-les une par une.");
        if (lines.size() > MAX_LINES) throw new BusinessRuleException("Ce fichier contient plus de " + MAX_LINES + " activités. Séparez-le en plusieurs fichiers.");
        return lines;
    }

    // Du fichier aux lignes de texte

    private static Map<String, byte[]> parts(byte[] bytes, Predicate<String> wanted) throws IOException {
        var result = new TreeMap<String, byte[]>();
        try (var zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            var buffer = new byte[8192];
            int entries = 0;
            long expanded = 0;
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (++entries > 500) throw new BusinessRuleException("Ce fichier est trop complexe.");
                var output = new ByteArrayOutputStream();
                for (int count = zip.read(buffer); count != -1; count = zip.read(buffer)) {
                    expanded += count;
                    if (expanded > MAX_EXPANDED) throw new BusinessRuleException("Ce fichier est trop volumineux.");
                    if (wanted.test(entry.getName())) output.write(buffer, 0, count);
                }
                if (wanted.test(entry.getName()) && result.put(entry.getName(), output.toByteArray()) != null) throw new BusinessRuleException("Ce fichier est abîmé.");
            }
        }
        return result;
    }

    private static XMLStreamReader xml(byte[] content) throws XMLStreamException {
        var factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);
        return factory.createXMLStreamReader(new ByteArrayInputStream(content));
    }

    private static void append(StringBuilder text, String value) {
        if (text.length() + value.length() > 2_000) throw new BusinessRuleException("Une case du fichier contient un texte trop long.");
        text.append(value);
    }

    private static void add(List<List<String>> rows, List<String> cells) {
        if (cells.stream().allMatch(String::isBlank)) return;
        if (cells.size() > 50 || rows.size() >= MAX_ROWS) throw new BusinessRuleException("Ce fichier contient trop de lignes ou de colonnes.");
        rows.add(cells.stream().map(cell -> cell.replaceAll("[\\s\\u00a0\\u202f]+", " ").strip()).toList());
    }

    /** Lignes de tableau, et paragraphes seuls : beaucoup de programmes sont de simples listes. */
    private static List<List<String>> word(byte[] bytes) throws Exception {
        var document = parts(bytes, "word/document.xml"::equals).get("word/document.xml");
        if (document == null) throw new BusinessRuleException("Ce fichier n’est pas un document Word.");
        var rows = new ArrayList<List<String>>();
        var cells = new ArrayList<String>();
        var text = new StringBuilder();
        int tables = 0;
        var reader = xml(document);
        while (reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.DTD || event == XMLStreamConstants.ENTITY_REFERENCE) throw new BusinessRuleException("Ce fichier Word n’est pas accepté.");
            if (event == XMLStreamConstants.START_ELEMENT) {
                switch (reader.getLocalName()) {
                    case "tbl" -> tables++;
                    case "tr" -> { if (tables == 1) cells.clear(); }
                    case "tc" -> { if (tables == 1) text.setLength(0); }
                    case "p" -> { if (tables == 0) text.setLength(0); }
                    case "br", "tab" -> append(text, " ");
                    case "t" -> append(text, reader.getElementText());
                    default -> { }
                }
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                switch (reader.getLocalName()) {
                    case "tbl" -> tables--;
                    case "tr" -> { if (tables == 1) add(rows, cells); }
                    case "tc" -> { if (tables == 1) cells.add(text.toString()); }
                    case "p" -> { if (tables == 0) add(rows, List.of(text.toString())); else append(text, " "); }
                    default -> { }
                }
            }
        }
        return rows;
    }

    private static List<List<String>> excel(byte[] bytes) throws Exception {
        var parts = parts(bytes, name -> name.equals("xl/sharedStrings.xml") || name.matches("xl/worksheets/sheet\\d+\\.xml"));
        var shared = new ArrayList<String>();
        if (parts.containsKey("xl/sharedStrings.xml")) {
            var reader = xml(parts.remove("xl/sharedStrings.xml"));
            var text = new StringBuilder();
            while (reader.hasNext()) {
                int event = reader.next();
                if (event == XMLStreamConstants.DTD) throw new BusinessRuleException("Ce fichier Excel n’est pas accepté.");
                if (event == XMLStreamConstants.START_ELEMENT && reader.getLocalName().equals("si")) text.setLength(0);
                else if (event == XMLStreamConstants.START_ELEMENT && reader.getLocalName().equals("t")) append(text, reader.getElementText());
                else if (event == XMLStreamConstants.END_ELEMENT && reader.getLocalName().equals("si")) shared.add(text.toString());
            }
        }
        if (parts.isEmpty()) throw new BusinessRuleException("Ce fichier n’est pas un classeur Excel.");
        var rows = new ArrayList<List<String>>();
        for (var sheet : parts.values()) {
            var reader = xml(sheet);
            var cells = new ArrayList<String>();
            String type = "";
            int column = 0;
            while (reader.hasNext()) {
                int event = reader.next();
                if (event == XMLStreamConstants.DTD) throw new BusinessRuleException("Ce fichier Excel n’est pas accepté.");
                if (event == XMLStreamConstants.START_ELEMENT) {
                    switch (reader.getLocalName()) {
                        case "row" -> { cells.clear(); column = 0; }
                        case "c" -> {
                            type = Objects.requireNonNullElse(reader.getAttributeValue(null, "t"), "");
                            var reference = reader.getAttributeValue(null, "r");
                            column = reference == null ? column + 1 : column(reference);
                            if (column > 50) type = "ignorée";
                            else while (cells.size() < column) cells.add("");
                        }
                        case "v", "t" -> {
                            var value = reader.getElementText();
                            if (type.equals("ignorée") || column == 0) break;
                            if (type.equals("s")) value = shared.get(Integer.parseInt(value.strip()));
                            cells.set(column - 1, cells.get(column - 1) + value);
                        }
                        default -> { }
                    }
                } else if (event == XMLStreamConstants.END_ELEMENT && reader.getLocalName().equals("row")) add(rows, cells);
            }
        }
        return rows;
    }

    private static int column(String reference) {
        int result = 0;
        for (int i = 0; i < reference.length() && Character.isLetter(reference.charAt(i)) && result < 1_000; i++) result = result * 26 + Character.toUpperCase(reference.charAt(i)) - 'A' + 1;
        return result;
    }

    // Du texte aux activités

    /** Sans accents ni majuscules, et de la même longueur : une position vaut dans les deux textes. */
    private static String plain(String text) {
        var result = new StringBuilder(text.length());
        for (char c : text.toCharArray()) result.append(Character.toLowerCase(Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).charAt(0)));
        return result.toString();
    }

    private List<FileLine> lines(List<List<String>> rows) {
        var result = new ArrayList<FileLine>();
        Map<Integer, Column> header = Map.of();
        for (var raw : rows) {
            var row = raw.stream().map(cell -> Normalizer.normalize(cell, Normalizer.Form.NFC)).toList();
            var filled = row.stream().filter(cell -> !cell.isBlank()).toList();
            if (filled.size() == 1 && monthTitle(filled.get(0))) continue;
            var found = header(row);
            if (found != null) {
                header = found;
                continue;
            }
            var line = row.size() == 1 ? sentence(row.get(0)) : table(row, header);
            if (line != null) result.add(line);
        }
        return result;
    }

    private boolean monthTitle(String text) {
        var match = MONTH_TITLE.matcher(plain(text).strip());
        if (!match.matches()) return false;
        int number = MONTHS.indexOf(match.group(1)) + 1;
        month = match.group(2) != null ? YearMonth.of(Integer.parseInt(match.group(2)), number) : YearMonth.from(near(1, number));
        return true;
    }

    private static Map<Integer, Column> header(List<String> row) {
        var result = new HashMap<Integer, Column>();
        for (int i = 0; i < row.size(); i++) {
            var cell = plain(row.get(i));
            if (cell.length() > 40) continue;
            var column = cell.matches(".*\\b(dates?|jours?|periodes?|quand)\\b.*") ? Column.DATE
                    : cell.matches(".*\\b(heures?|horaires?)\\b.*") ? Column.TIME
                    : cell.matches(".*\\b(lieux?|endroits?|salles?)\\b.*") ? Column.PLACE
                    : cell.matches(".*\\b(activites?|themes?|objets?|evenements?|intitules?|designations?|programmes?|actions?|libelles?|rencontres?)\\b.*") ? Column.TITLE : null;
            if (column != null && !result.containsValue(column)) result.put(i, column);
        }
        return result.size() >= 2 && result.containsValue(Column.TITLE) ? result : null;
    }

    private FileLine table(List<String> row, Map<Integer, Column> header) {
        When when = null;
        Hour hour = null;
        String title = "", place = "";
        for (int i = 0; i < row.size(); i++) {
            var cell = row.get(i);
            if (cell.isBlank()) continue;
            var column = header.get(i);
            if (column == Column.TITLE) title = cell;
            else if (column == Column.PLACE) place = cell;
            else if (column == Column.TIME) {
                hour = hour(cell);
                if (hour == null) hour = serialTime(cell);
            } else if (column == Column.DATE || header.isEmpty()) {
                // Sans en-tête, chaque case dit elle-même ce qu'elle est ; un titre n'est jamais pris pour une date.
                var date = when == null ? when(cell) : null;
                if (date != null && (column == Column.DATE || date.rest().length() < 15)) {
                    when = date;
                    if (hour == null) hour = hour(date.rest());
                } else if (header.isEmpty()) {
                    var time = hour == null ? hour(cell) : null;
                    if (time != null && time.rest().length() < 5) hour = time;
                    else if (place.isEmpty() && !title.isEmpty() && placeIn(cell) != null) place = cell;
                    else if (!cell.matches("\\d{1,3}\\.?") && cell.length() > title.length()) title = cell;
                }
            }
        }
        if (title.isBlank() || header.isEmpty() && when == null) return null;
        return line(title, when, hour, place, String.join(" · ", row.stream().filter(cell -> !cell.isBlank()).toList()));
    }

    private FileLine sentence(String text) {
        var when = when(text);
        if (when == null) return null;
        var hour = hour(when.rest());
        var rest = hour == null ? when.rest() : hour.rest();
        var place = placeIn(rest);
        var title = place == null ? rest : cut(rest, place.start(), place.end());
        if (title.isBlank()) return null;
        return line(title, when, hour, place == null ? "" : rest.substring(place.start(1), place.end(1)), text);
    }

    private static FileLine line(String title, When when, Hour hour, String place, String source) {
        var name = capital(limit(title, 150));
        var where = place.isBlank() ? NO_PLACE : capital(limit(place, 150));
        boolean dated = when != null && (when.from() != null || when.weekday() != null);
        return new FileLine(name, dated ? when.frequency() : Frequency.ONCE, dated ? when.from() : null, dated ? when.to() : null, dated ? when.weekday() : null,
                dated && hour != null ? hour.time() : null, hour == null ? null : hour.minutes(), where, limit(source, 300),
                when == null ? "La date n’a pas été trouvée." : when.warning());
    }

    private static String limit(String text, int length) {
        var value = text.strip();
        return value.length() <= length ? value : value.substring(0, length - 1).strip() + "…";
    }

    private static String capital(String text) {
        return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /** Retire un morceau reconnu et la ponctuation qui l'entourait. */
    private static String cut(String text, int start, int end) {
        return (text.substring(0, start) + " " + text.substring(end)).replaceAll("\\s+", " ").replaceAll(" ([,;:]) ?(?=[,;:]|$)", "").replaceAll("^[\\s,;:.•*–-]+|[\\s,;:•*–-]+$", "").strip();
    }

    private static Matcher placeIn(String text) {
        var match = PLACE.matcher(plain(text));
        return match.find() ? match : null;
    }

    private When when(String text) {
        var plain = plain(text);
        var m = MONTHLY.matcher(plain);
        if (m.find()) {
            var rank = m.group(1);
            var frequency = rank.startsWith("dernier") ? Frequency.LAST_WEEKDAY : rank.startsWith("1") || rank.startsWith("prem") ? Frequency.FIRST_WEEKDAY
                    : rank.startsWith("3") || rank.startsWith("trois") ? Frequency.THIRD_WEEKDAY : Frequency.SECOND_WEEKDAY;
            return new When(frequency, null, null, weekday(m.group(2)), null, cut(text, m.start(), m.end()));
        }
        m = WEEKLY.matcher(plain);
        if (m.find()) {
            var day = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3);
            return new When(Frequency.WEEKLY, null, null, weekday(day), null, cut(text, m.start(), m.end()));
        }
        m = RANGE.matcher(plain);
        if (m.find()) {
            int lastMonth = MONTHS.indexOf(m.group(7)) + 1;
            var last = date(m.group(6), lastMonth, m.group(8));
            var first = date(m.group(2), m.group(3) == null ? lastMonth : MONTHS.indexOf(m.group(3)) + 1, m.group(4) == null ? m.group(8) : m.group(4));
            if (first != null && last != null && !last.isBefore(first) && last.isBefore(first.plusDays(60))) return once(first, last, m.group(1), cut(text, m.start(), m.end()));
        }
        m = LONG_DATE.matcher(plain);
        if (m.find()) return once(date(m.group(2), MONTHS.indexOf(m.group(3)) + 1, m.group(4)), null, m.group(1), cut(text, m.start(), m.end()));
        m = SHORT_DATE.matcher(plain);
        if (m.find() && Integer.parseInt(m.group(3)) <= 12) return once(date(m.group(2), Integer.parseInt(m.group(3)), m.group(4)), null, m.group(1), cut(text, m.start(), m.end()));
        m = DAY_IN_MONTH.matcher(plain);
        if (month != null && m.find()) return once(date(m.group(2), month.getMonthValue(), String.valueOf(month.getYear())), null, m.group(1), "");
        // Excel garde une date sous la forme d'un nombre de jours.
        if (plain.matches("\\d{5}(\\.\\d+)?")) {
            var date = LocalDate.of(1899, 12, 30).plusDays((long) Double.parseDouble(plain));
            if (inYear(date)) return once(date, null, null, "");
        }
        return null;
    }

    private When once(LocalDate from, LocalDate to, String weekday, String rest) {
        if (from == null) return new When(Frequency.ONCE, null, null, null, "Cette date n’existe pas.", rest);
        if (!inYear(from) || to != null && !inYear(to)) return new When(Frequency.ONCE, null, null, null, "La date n’est pas dans l’année « " + year.name() + " ».", rest);
        var warning = weekday != null && from.getDayOfWeek() != weekday(weekday) ? "Cette date tombe un " + DAYS.get(from.getDayOfWeek().ordinal()) + ", pas un " + weekday + "." : null;
        return new When(Frequency.ONCE, from, to, null, warning, rest);
    }

    private boolean inYear(LocalDate date) {
        return !date.isBefore(year.startsOn()) && !date.isAfter(year.endsOn());
    }

    private static DayOfWeek weekday(String name) {
        return DayOfWeek.of(DAYS.indexOf(name) + 1);
    }

    private LocalDate date(String day, int month, String written) {
        try {
            int number = Integer.parseInt(day);
            if (written == null) return near(number, month);
            int value = Integer.parseInt(written);
            return LocalDate.of(value < 100 ? 2000 + value : value, month, number);
        } catch (DateTimeException ex) {
            return null;
        }
    }

    /** Sans année écrite, celle du programme. */
    private LocalDate near(int day, int month) {
        LocalDate first = null;
        for (int value = year.startsOn().getYear(); value <= year.endsOn().getYear(); value++) {
            if (day > YearMonth.of(value, month).lengthOfMonth()) continue;
            var date = LocalDate.of(value, month, day);
            if (inYear(date)) return date;
            if (first == null) first = date;
        }
        if (first == null) throw new DateTimeException("Jour absent de ce mois");
        return first;
    }

    private static Hour hour(String text) {
        var m = TIME.matcher(plain(text));
        if (!m.find() || Integer.parseInt(m.group(1)) > 23) return null;
        var start = LocalTime.of(Integer.parseInt(m.group(1)), m.group(2) == null ? 0 : Integer.parseInt(m.group(2)));
        Integer minutes = null;
        if (m.group(3) != null && Integer.parseInt(m.group(3)) <= 23) {
            int length = (int) Duration.between(start, LocalTime.of(Integer.parseInt(m.group(3)), m.group(4) == null ? 0 : Integer.parseInt(m.group(4)))).toMinutes();
            // Une veillée finit après minuit.
            if (length != 0) minutes = length > 0 ? length : length + 1440;
        }
        return new Hour(start, minutes, cut(text, m.start(), m.end()));
    }

    private static Hour serialTime(String text) {
        if (!text.matches("0?\\.\\d+(E-?\\d+)?")) return null;
        long minutes = Math.round(Double.parseDouble(text) * 1440);
        return minutes < 1440 ? new Hour(LocalTime.ofSecondOfDay(minutes * 60), null, "") : null;
    }
}
