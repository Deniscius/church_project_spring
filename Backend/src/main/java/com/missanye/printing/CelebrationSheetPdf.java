package com.missanye.printing;

import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Feuille lue pendant la messe : une heure, puis une intention par ligne, en grands caractères.
 * Même mise en page pour le site et l'application de bureau (aucune dépendance Spring ou JPA).
 */
public final class CelebrationSheetPdf {
    public record Branding(String name, String email, String phone, byte[] logo) {}
    public record Intention(String text, String faithful, String progression, boolean celebrated) {}
    public record Mass(LocalTime time, String label, List<Intention> intentions) {}

    private static final Color INK = new Color(31, 42, 55);
    private static final Color BLUE = new Color(51, 82, 125);
    private static final Color MUTED = new Color(92, 102, 120);
    private static final Color LINE = new Color(208, 213, 221);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH);

    private final BaseFont regular = font("DejaVuSans.ttf");
    private final BaseFont bold = font("DejaVuSans-Bold.ttf");

    private CelebrationSheetPdf() throws Exception {}

    public static byte[] render(Branding branding, LocalDate date, boolean includeUnpaid, List<LocalTime> hours, List<Mass> masses) {
        try {
            return new CelebrationSheetPdf().create(branding, date, includeUnpaid, hours, masses);
        } catch (Exception e) {
            throw new IllegalStateException("Impossible de générer la feuille d'intentions PDF", e);
        }
    }

    private byte[] create(Branding branding, LocalDate date, boolean includeUnpaid, List<LocalTime> hours, List<Mass> masses) throws Exception {
        var bytes = new ByteArrayOutputStream();
        var document = new Document(PageSize.A4, 48, 48, 44, 54);
        var writer = PdfWriter.getInstance(document, bytes);
        String day = day(date);
        String parish = blank(branding.name()) ? "Paroisse" : branding.name();
        writer.setPageEvent(new Footer(parish + ", " + day));
        document.addTitle("Intentions du " + day);
        document.addAuthor(parish);
        document.open();
        try {
            document.add(header(branding, parish, day, scope(includeUnpaid, hours)));
            if (masses.isEmpty()) {
                document.add(new Paragraph("Aucune intention à lire ce jour-là.", f(13, false, INK)));
            }
            for (var mass : masses) {
                document.add(table(mass));
            }
        } finally {
            document.close();
        }
        return bytes.toByteArray();
    }

    /** Ce que la feuille ne montre pas par défaut : une sélection d'heures ou des demandes impayées. */
    private static String scope(boolean includeUnpaid, List<LocalTime> hours) {
        String selected = hours.isEmpty() ? "" : "Messe de " + hours.stream().sorted().map(CelebrationSheetPdf::time).collect(Collectors.joining(", "));
        String unpaid = includeUnpaid ? "Avec les demandes pas encore payées" : "";
        return selected.isEmpty() || unpaid.isEmpty() ? selected + unpaid : selected + ". " + unpaid;
    }

    private PdfPTable header(Branding branding, String parish, String day, String scope) throws Exception {
        Image logo = null;
        try {
            if (branding.logo() != null && branding.logo().length > 0) {
                logo = Image.getInstance(branding.logo());
                logo.scaleToFit(54, 54);
            }
        } catch (Exception unreadable) {
            logo = null;
        }
        var table = logo == null ? new PdfPTable(1) : new PdfPTable(new float[] {1f, 7f});
        table.setWidthPercentage(100);
        table.setSpacingAfter(10);
        if (logo != null) {
            var image = new PdfPCell(logo, false);
            image.setBorder(Rectangle.NO_BORDER);
            image.setVerticalAlignment(Element.ALIGN_MIDDLE);
            table.addCell(image);
        }
        var text = new PdfPCell();
        text.setBorder(Rectangle.NO_BORDER);
        text.setPadding(0);
        text.addElement(new Paragraph(parish, f(11, false, MUTED)));
        var title = new Paragraph("Intentions du " + day, f(19, true, INK));
        title.setSpacingBefore(4);
        text.addElement(title);
        if (!scope.isEmpty()) {
            var note = new Paragraph(scope, f(10, false, MUTED));
            note.setSpacingBefore(4);
            text.addElement(note);
        }
        table.addCell(text);
        return table;
    }

    private PdfPTable table(Mass mass) throws Exception {
        var table = new PdfPTable(new float[] {0.7f, 11f});
        table.setWidthPercentage(100);
        table.setSpacingBefore(14);
        // Une messe qui continue page suivante y rappelle son heure ; une intention n'est jamais coupée.
        table.setHeaderRows(1);
        table.setSplitLate(true);
        var heading = new Phrase();
        heading.add(new Chunk(mass.time() == null ? "Heure à fixer" : time(mass.time()), f(16, true, BLUE)));
        String name = name(mass);
        if (!name.isEmpty()) {
            heading.add(new Chunk("   " + name, f(11, false, MUTED)));
        }
        var head = new PdfPCell(heading);
        head.setColspan(2);
        head.setBorder(Rectangle.BOTTOM);
        head.setBorderWidth(1.4f);
        head.setBorderColor(BLUE);
        head.setPadding(0);
        head.setPaddingBottom(8);
        table.addCell(head);
        int rank = 1;
        for (var intention : mass.intentions()) {
            table.addCell(line(new Paragraph(rank++ + ".", f(11, false, MUTED)), 12));
            var text = line(new Paragraph(intention.text(), f(13, false, INK)), 9);
            String about = about(intention);
            if (!about.isEmpty()) {
                var small = new Paragraph(about, f(9, false, MUTED));
                small.setSpacingBefore(3);
                text.addElement(small);
            }
            table.addCell(text);
        }
        return table;
    }

    private static PdfPCell line(Paragraph content, float top) {
        content.setLeading(0, 1.25f);
        var cell = new PdfPCell();
        cell.setBorder(Rectangle.BOTTOM);
        cell.setBorderColor(LINE);
        cell.setPadding(0);
        cell.setPaddingTop(top - 6);
        cell.setPaddingBottom(9);
        cell.addElement(content);
        return cell;
    }

    private static String about(Intention intention) {
        String faithful = blank(intention.faithful()) ? "Un(e) chrétien(ne)" : intention.faithful();
        String progression = blank(intention.progression()) ? (intention.celebrated() ? "Célébrée" : "") : intention.progression();
        return progression.isEmpty() ? faithful : faithful + ". " + progression;
    }

    /** Le nom de la messe sans son heure, déjà écrite devant. */
    private static String name(Mass mass) {
        if (mass.time() == null || blank(mass.label())) return "";
        String name = mass.label().replaceFirst("\\s*\\(\\d{1,2} h \\d{2}\\)$", "").replaceFirst("^Messe de \\d{1,2} h \\d{2}$", "").trim();
        return "Messe".equals(name) ? "" : name;
    }

    private static String day(LocalDate date) {
        return date.format(DAY).replace(" 1 ", " 1er ");
    }

    private static String time(LocalTime time) {
        return time.getHour() + " h" + (time.getMinute() == 0 ? "" : String.format(" %02d", time.getMinute()));
    }

    private Font f(int size, boolean strong, Color color) {
        return new Font(strong ? bold : regular, size, Font.NORMAL, color);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static BaseFont font(String name) throws Exception {
        try (var in = CelebrationSheetPdf.class.getResourceAsStream("/com/missanye/printing/fonts/" + name)) {
            if (in == null) throw new IOException("Police du document absente");
            return BaseFont.createFont(name, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        }
    }

    private final class Footer extends PdfPageEventHelper {
        private final String text;

        private Footer(String text) {
            this.text = text;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            var canvas = writer.getDirectContent();
            ColumnText.showTextAligned(canvas, Element.ALIGN_LEFT, new Phrase(text, f(8, false, MUTED)), document.left(), 30, 0);
            ColumnText.showTextAligned(canvas, Element.ALIGN_RIGHT, new Phrase("Page " + writer.getPageNumber(), f(8, false, MUTED)), document.right(), 30, 0);
        }
    }
}
