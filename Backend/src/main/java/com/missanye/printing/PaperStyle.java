package com.missanye.printing;

import com.lowagie.text.Chunk;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.Image;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import java.awt.Color;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Police, couleurs et écritures communes aux papiers de Missanye.
 * Partagé avec l'application de bureau : aucune dépendance Spring ou JPA.
 */
final class PaperStyle {
    static final Color INK = new Color(31, 42, 55);
    static final Color BLUE = new Color(51, 82, 125);
    static final Color MUTED = new Color(84, 94, 112);
    static final Color LINE = new Color(214, 219, 227);
    static final Color SOFT = new Color(239, 243, 249);
    static final Color GOLD = new Color(201, 162, 77);

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);

    private final BaseFont regular = font("Figtree-Regular.ttf");
    private final BaseFont bold = font("Figtree-Bold.ttf");
    // Prend le relais pour les lettres éwé et kabyè (ɖ, ŋ, ɔ…) absentes de la police principale.
    private final BaseFont widerRegular = font("DejaVuSans.ttf");
    private final BaseFont widerBold = font("DejaVuSans-Bold.ttf");

    PaperStyle() throws Exception {}

    Phrase text(String value, float size, boolean strong, Color color) {
        var phrase = new Phrase();
        var main = strong ? bold : regular;
        var wider = strong ? widerBold : widerRegular;
        var run = new StringBuilder();
        boolean usual = true;
        for (int code : (value == null ? "" : value).codePoints().toArray()) {
            boolean known = main.charExists(code) || !wider.charExists(code);
            if (known != usual && !run.isEmpty()) {
                phrase.add(new Chunk(run.toString(), new Font(usual ? main : wider, usual ? size : size * 0.9f, Font.NORMAL, color)));
                run.setLength(0);
            }
            usual = known;
            run.appendCodePoint(code);
        }
        phrase.add(new Chunk(run.toString(), new Font(usual ? main : wider, usual ? size : size * 0.9f, Font.NORMAL, color)));
        phrase.setLeading(size * 1.32f);
        return phrase;
    }

    PdfPCell cell(String value, float size, boolean strong, Color color) {
        return plain(new PdfPCell(text(value, size, strong, color)));
    }

    static PdfPCell plain(PdfPCell cell) {
        cell.setBorder(Rectangle.NO_BORDER);
        cell.setPadding(0);
        cell.setLeading(0, 1.28f);
        cell.setUseAscender(true);
        cell.setUseDescender(true);
        return cell;
    }

    /** Le logo, ou null s'il est absent ou illisible : le papier reste imprimable sans lui. */
    static Image logo(byte[] bytes, float side) {
        if (bytes == null || bytes.length == 0) return null;
        try {
            var image = Image.getInstance(bytes);
            image.scaleToFit(side, side);
            return image;
        } catch (Exception unreadable) {
            return null;
        }
    }

    static PdfPCell logoCell(Image logo) {
        var cell = plain(new PdfPCell(logo, false));
        cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
        return cell;
    }

    static String day(LocalDate date) {
        return first(date.format(DAY));
    }

    static String date(LocalDate date) {
        return first(date.format(DATE));
    }

    private static String first(String text) {
        return text.replaceFirst("(^| )1 ", "$11er ");
    }

    static String time(LocalTime time) {
        return time.getHour() + " h" + (time.getMinute() == 0 ? "" : String.format(" %02d", time.getMinute()));
    }

    static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static BaseFont font(String name) throws Exception {
        try (var in = PaperStyle.class.getResourceAsStream("/com/missanye/printing/fonts/" + name)) {
            if (in == null) throw new IOException("Police du document absente");
            return BaseFont.createFont(name, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        }
    }
}
