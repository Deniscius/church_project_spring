package com.missanye.printing;

import static com.missanye.printing.PaperStyle.*;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfTemplate;
import com.lowagie.text.pdf.PdfWriter;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Feuille lue pendant la messe : une heure, puis une intention par ligne, en grands caractères.
 * Même mise en page pour le site et l'application de bureau (aucune dépendance Spring ou JPA).
 */
public final class CelebrationSheetPdf {
    public record Branding(String name, String email, String phone, byte[] logo) {}
    public record Intention(String text, String faithful, String progression, boolean celebrated) {}
    public record Mass(LocalTime time, String label, List<Intention> intentions) {}

    private static final float SIDE = 46;
    private static final float WIDTH = PageSize.A4.getWidth() - 2 * SIDE;
    private static final float TOP = 40;
    private static final float BOTTOM = 56;

    private final PaperStyle style = new PaperStyle();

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
        var document = new Document(PageSize.A4, SIDE, SIDE, TOP, BOTTOM);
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
                document.add(new Paragraph(style.text("Aucune intention à lire ce jour-là.", 14, false, INK)));
            }
            for (var mass : masses) {
                var table = table(mass);
                // Une messe qui tient sur une page n'est pas coupée en deux.
                table.setKeepTogether(table.getTotalHeight() + 20 < PageSize.A4.getHeight() - TOP - BOTTOM);
                document.add(table);
            }
        } finally {
            document.close();
        }
        return bytes.toByteArray();
    }

    /** Ce que la feuille ne montre pas par défaut : une sélection d'heures ou des demandes impayées. */
    private static String scope(boolean includeUnpaid, List<LocalTime> hours) {
        String selected = hours.isEmpty() ? "" : "Messe de " + hours.stream().sorted().map(PaperStyle::time).collect(Collectors.joining(", "));
        String unpaid = includeUnpaid ? "Avec les demandes pas encore payées" : "";
        return selected.isEmpty() || unpaid.isEmpty() ? selected + unpaid : selected + ". " + unpaid;
    }

    private PdfPTable header(Branding branding, String parish, String day, String scope) throws Exception {
        var logo = logo(branding.logo(), 58);
        var table = new PdfPTable(logo == null ? new float[] {1} : new float[] {1f, 6.6f});
        table.setWidthPercentage(100);
        table.setSpacingAfter(8);
        if (logo != null) table.addCell(logoCell(logo));
        var text = new PdfPTable(1);
        text.addCell(style.cell(parish, 11.5f, false, MUTED));
        var title = style.cell("Intentions de messe", 24, true, INK);
        title.setPaddingTop(5);
        text.addCell(title);
        var when = style.cell(day.substring(0, 1).toUpperCase() + day.substring(1), 14, true, BLUE);
        when.setPaddingTop(5);
        text.addCell(when);
        if (!scope.isEmpty()) {
            var note = style.cell(scope, 10.5f, false, MUTED);
            note.setPaddingTop(5);
            text.addCell(note);
        }
        var cell = plain(new PdfPCell(text));
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        table.addCell(cell);
        return table;
    }

    private PdfPTable table(Mass mass) {
        var table = new PdfPTable(new float[] {0.8f, 11f});
        table.setTotalWidth(WIDTH);
        table.setLockedWidth(true);
        table.setSpacingBefore(14);
        // Une messe qui continue page suivante y rappelle son heure ; une intention n'est jamais coupée.
        table.setHeaderRows(1);
        table.setSplitLate(true);
        var band = new PdfPTable(new float[] {1.7f, 6f, 2.3f});
        band.addCell(middle(style.cell(mass.time() == null ? "Heure à fixer" : time(mass.time()), mass.time() == null ? 12 : 19, true, BLUE)));
        band.addCell(middle(style.cell(name(mass), 12, false, INK)));
        int count = mass.intentions().size();
        var total = middle(style.cell(count + (count > 1 ? " intentions" : " intention"), 10.5f, false, MUTED));
        total.setHorizontalAlignment(Element.ALIGN_RIGHT);
        band.addCell(total);
        var head = plain(new PdfPCell(band));
        head.setColspan(2);
        head.setBackgroundColor(SOFT);
        head.setPadding(10);
        head.setPaddingLeft(12);
        head.setPaddingRight(12);
        head.setBorder(Rectangle.LEFT);
        head.setBorderWidthLeft(3);
        head.setBorderColorLeft(GOLD);
        table.addCell(head);
        int rank = 1;
        for (var intention : mass.intentions()) {
            boolean last = rank == count;
            table.addCell(line(style.cell(String.valueOf(rank++), 14, true, BLUE), last));
            var text = new PdfPTable(1);
            text.addCell(style.cell(intention.text(), 14, false, INK));
            var small = style.cell(about(intention), 10, false, MUTED);
            small.setPaddingTop(4);
            text.addCell(small);
            table.addCell(line(plain(new PdfPCell(text)), last));
        }
        return table;
    }

    private static PdfPCell line(PdfPCell cell, boolean last) {
        cell.setPaddingTop(11);
        cell.setPaddingBottom(11);
        if (!last) {
            cell.setBorder(Rectangle.BOTTOM);
            cell.setBorderWidth(0.7f);
            cell.setBorderColor(LINE);
        }
        return cell;
    }

    private static PdfPCell middle(PdfPCell cell) {
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return cell;
    }

    /** « Neuvaine — 3e célébration sur 9 (2 déjà célébrées) » se lit « Neuvaine, 3e messe sur 9 ». */
    private static String about(Intention intention) {
        String faithful = blank(intention.faithful()) ? "Un(e) chrétien(ne)" : intention.faithful();
        String progression = blank(intention.progression()) ? "" : intention.progression()
                .replaceFirst(" \\(\\d+ déjà célébrées?\\)", "").replaceFirst(" — terminée$", "")
                .replaceFirst(" — (\\d+)(?:ère|e) célébration sur ", ", $1e messe sur ").replace(", 1e messe", ", 1re messe");
        if (intention.celebrated() && !progression.equals("Célébrée")) progression = progression.isEmpty() ? "Célébrée" : progression + ", célébrée";
        return progression.isEmpty() ? faithful : faithful + "  ·  " + progression;
    }

    /** Le nom de la messe sans son heure, déjà écrite devant. */
    private static String name(Mass mass) {
        if (mass.time() == null || blank(mass.label())) return "";
        String name = mass.label().replaceFirst("\\s*\\(\\d{1,2} h \\d{2}\\)$", "").replaceFirst("^Messe de \\d{1,2} h \\d{2}$", "").trim();
        return "Messe".equals(name) ? "" : name;
    }

    private final class Footer extends PdfPageEventHelper {
        private final String text;
        private PdfTemplate pages;

        private Footer(String text) {
            this.text = text;
        }

        @Override
        public void onOpenDocument(PdfWriter writer, Document document) {
            pages = writer.getDirectContent().createTemplate(40, 14);
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            var canvas = writer.getDirectContent();
            ColumnText.showTextAligned(canvas, Element.ALIGN_LEFT, style.text(text, 8.5f, false, MUTED), document.left(), 30, 0);
            ColumnText.showTextAligned(canvas, Element.ALIGN_RIGHT, style.text("Page " + writer.getPageNumber() + " sur", 8.5f, false, MUTED), document.right() - 13, 30, 0);
            canvas.addTemplate(pages, document.right() - 11, 26);
        }

        /** Le nombre de pages n'est connu qu'à la fin. */
        @Override
        public void onCloseDocument(PdfWriter writer, Document document) {
            ColumnText.showTextAligned(pages, Element.ALIGN_LEFT, style.text(String.valueOf(writer.getPageNumber() - 1), 8.5f, false, MUTED), 0, 4, 0);
        }
    }
}
