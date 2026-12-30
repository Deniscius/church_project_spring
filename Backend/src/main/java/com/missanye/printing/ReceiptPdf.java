package com.missanye.printing;

import static com.missanye.printing.PaperStyle.*;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.PageSize;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;

/**
 * Papier remis au fidèle : une feuille A4, l'original en haut et le duplicata en bas.
 * C'est un reçu quand l'argent est encaissé, une facture tant qu'il ne l'est pas.
 */
public final class ReceiptPdf {
    public record Parish(String name, String address, String phone, String email, byte[] logo) {}

    /**
     * recordedBy : compte du secrétariat qui a enregistré la demande ; collectedBy : compte qui a reçu les espèces.
     * fees : frais ajoutés à la demande lors d'un paiement en ligne, 0 sinon.
     */
    public record Receipt(
            Parish parish, String code, String number, boolean paid, String status, long amount, long fees, String mode, boolean cash,
            String intention, String type, List<LocalDate> dates, LocalTime time, String faithful, String phone, LocalDateTime recordedAt,
            String recordedBy, String collectedBy) {}

    private static final float SIDE = 42;
    private static final float WIDTH = PageSize.A4.getWidth() - 2 * SIDE;
    private static final float HALF = PageSize.A4.getHeight() / 2;
    private static final float FOOT = 62;
    private static final Color GREEN = new Color(28, 101, 66);
    private static final Color GREEN_SOFT = new Color(228, 242, 234);
    private static final Color AMBER = new Color(133, 72, 10);
    private static final Color AMBER_SOFT = new Color(252, 240, 222);

    private final PaperStyle style = new PaperStyle();

    private ReceiptPdf() throws Exception {}

    public static byte[] render(Receipt receipt) {
        try {
            return new ReceiptPdf().create(receipt);
        } catch (Exception e) {
            throw new IllegalStateException("Impossible de générer le reçu PDF", e);
        }
    }

    private byte[] create(Receipt receipt) throws Exception {
        var bytes = new ByteArrayOutputStream();
        var document = new Document(PageSize.A4, SIDE, SIDE, 0, 0);
        var writer = PdfWriter.getInstance(document, bytes);
        document.addTitle((receipt.paid() ? "Reçu " : "Facture ") + receipt.code());
        document.addAuthor(name(receipt.parish()));
        document.open();
        var canvas = writer.getDirectContent();
        copy(canvas, receipt, PageSize.A4.getHeight(), "ORIGINAL", "pour le fidèle");
        copy(canvas, receipt, HALF, "DUPLICATA", "pour la paroisse");
        canvas.saveState();
        canvas.setColorStroke(MUTED);
        canvas.setLineWidth(0.6f);
        canvas.setLineDash(4, 4, 0);
        canvas.moveTo(0, HALF);
        canvas.lineTo(PageSize.A4.getWidth(), HALF);
        canvas.stroke();
        canvas.restoreState();
        document.close();
        return bytes.toByteArray();
    }

    private void copy(PdfContentByte canvas, Receipt receipt, float top, String copy, String holder) throws Exception {
        var header = header(receipt);
        float y = header.writeSelectedRows(0, -1, SIDE, top - 26, canvas) - 10;
        canvas.saveState();
        canvas.setColorFill(BLUE);
        canvas.rectangle(SIDE, y, WIDTH, 1.6f);
        canvas.fill();
        canvas.setColorFill(GOLD);
        canvas.rectangle(SIDE, y, 46, 1.6f);
        canvas.fill();
        canvas.restoreState();
        y -= 16;
        // Une intention très longue est réduite puis abrégée : la feuille ne déborde jamais.
        float room = y - (top - HALF + FOOT + 8);
        PdfPTable body = body(receipt, 13.5f, 200);
        for (int length = 520; body.getTotalHeight() > room || length == 520 && text(receipt.intention()).length() > 200; length -= 60) {
            body = body(receipt, 10.5f, length);
            if (length <= 100) break;
        }
        body.writeSelectedRows(0, -1, SIDE, y, canvas);
        foot(canvas, receipt, top - HALF + FOOT, copy, holder);
    }

    private PdfPTable header(Receipt receipt) throws Exception {
        var logo = logo(receipt.parish().logo(), 44);
        var table = table(logo == null ? new float[] {6, 3.4f} : new float[] {1f, 5f, 3.4f}, WIDTH);
        if (logo != null) table.addCell(logoCell(logo));
        var parish = table(new float[] {1}, 100);
        parish.addCell(style.cell(shorten(name(receipt.parish()), 80), 13, true, INK));
        String contact = join("  ·  ", receipt.parish().address(), receipt.parish().phone(), receipt.parish().email());
        if (!contact.isEmpty()) parish.addCell(padded(style.cell(shorten(contact, 130), 8.5f, false, MUTED), 4, 0));
        var identity = plain(new PdfPCell(parish));
        identity.setVerticalAlignment(Element.ALIGN_MIDDLE);
        table.addCell(identity);
        var title = table(new float[] {1}, 100);
        title.addCell(right(style.cell(receipt.paid() ? "Reçu" : "Facture", 21, true, BLUE)));
        if (!blank(receipt.number())) title.addCell(padded(right(style.cell(receipt.number(), 8.5f, false, MUTED)), 4, 0));
        var kind = plain(new PdfPCell(title));
        kind.setVerticalAlignment(Element.ALIGN_MIDDLE);
        table.addCell(kind);
        return table;
    }

    private PdfPTable body(Receipt receipt, float size, int length) throws Exception {
        var table = table(new float[] {3.05f, 0.25f, 2f}, WIDTH);
        var left = table(new float[] {1}, 100);
        left.addCell(style.cell("Intention", 9, false, MUTED));
        left.addCell(padded(style.cell(shorten(text(receipt.intention()), length), size, true, INK), 4, 12));
        var facts = table(new float[] {1, 3.4f}, 100);
        fact(facts, receipt.dates().size() > 1 ? "Messes" : "Messe", when(receipt));
        fact(facts, "Demande", receipt.type());
        fact(facts, "Fidèle", join("  ·  ", receipt.faithful(), blank(receipt.phone()) ? null : receipt.phone().replace(' ', '\u00a0')));
        if (!staff(receipt).isEmpty()) fact(facts, "Secrétariat", staff(receipt));
        left.addCell(plain(new PdfPCell(facts)));
        table.addCell(plain(new PdfPCell(left)));
        table.addCell(style.cell("", 9, false, INK));

        var money = table(new float[] {1.25f, 1}, 100);
        money.addCell(style.cell("Montant", 10, false, MUTED));
        money.addCell(right(style.cell(money(receipt.amount()), 10, false, INK)));
        if (receipt.fees() > 0) {
            money.addCell(padded(style.cell("Frais de paiement", 10, false, MUTED), 6, 0));
            money.addCell(padded(right(style.cell(money(receipt.fees()), 10, false, INK)), 6, 0));
        }
        var total = padded(style.cell(receipt.paid() ? "Total payé" : "Total à payer", 9, false, MUTED), 9, 0);
        total.setColspan(2);
        var amount = padded(style.cell(money(receipt.amount() + receipt.fees()), 20, true, INK), 3, 10);
        amount.setColspan(2);
        money.addCell(total);
        money.addCell(amount);
        var state = new PdfPCell(style.text(receipt.status(), 10, true, receipt.paid() ? GREEN : AMBER));
        state.setBorder(Rectangle.NO_BORDER);
        state.setBackgroundColor(receipt.paid() ? GREEN_SOFT : AMBER_SOFT);
        state.setHorizontalAlignment(Element.ALIGN_CENTER);
        state.setUseAscender(true);
        state.setUseDescender(true);
        state.setPadding(6);
        state.setColspan(2);
        money.addCell(state);
        if (!blank(receipt.mode())) {
            var mode = padded(style.cell((receipt.paid() ? "Payé par : " : "Moyen choisi : ") + receipt.mode() + (receipt.paid() || receipt.cash() ? "" : ". Les frais du paiement en ligne s’ajoutent."), 9, false, MUTED), 9, 0);
            mode.setColspan(2);
            money.addCell(mode);
        }
        var panel = plain(new PdfPCell(money));
        panel.setBackgroundColor(SOFT);
        panel.setPadding(13);
        var column = table(new float[] {1}, 100);
        column.addCell(panel);
        if (receipt.cash()) column.addCell(padded(style.cell("Cachet ou signature de la paroisse", 8.5f, false, MUTED), 10, 0));
        table.addCell(plain(new PdfPCell(column)));
        return table;
    }

    private void foot(PdfContentByte canvas, Receipt receipt, float y, String copy, String holder) {
        canvas.saveState();
        canvas.setColorStroke(LINE);
        canvas.setLineWidth(0.8f);
        canvas.moveTo(SIDE, y);
        canvas.lineTo(SIDE + WIDTH, y);
        canvas.stroke();
        canvas.restoreState();
        write(canvas, "Code de suivi, à garder", 8.5f, false, MUTED, SIDE, y - 15, Element.ALIGN_LEFT);
        write(canvas, receipt.code(), 13, true, INK, SIDE, y - 31, Element.ALIGN_LEFT);
        write(canvas, copy + ", " + holder, 8.5f, true, MUTED, SIDE + WIDTH, y - 15, Element.ALIGN_RIGHT);
        if (receipt.recordedAt() != null) {
            write(canvas, "Enregistré le " + PaperStyle.date(receipt.recordedAt().toLocalDate()) + " à " + time(receipt.recordedAt().toLocalTime()), 8.5f, false, MUTED, SIDE + WIDTH, y - 29, Element.ALIGN_RIGHT);
        }
    }

    private void write(PdfContentByte canvas, String value, float size, boolean strong, Color color, float x, float y, int align) {
        Phrase phrase = style.text(value, size, strong, color);
        ColumnText.showTextAligned(canvas, align, phrase, x, y, 0);
    }

    private void fact(PdfPTable table, String label, String value) {
        table.addCell(padded(style.cell(label, 9.5f, false, MUTED), 0, 7));
        table.addCell(padded(style.cell(shorten(text(value), 130), 10.5f, false, INK), 0, 7));
    }

    /** Qui a servi le fidèle au guichet ; vide pour une demande faite et payée en ligne. */
    private static String staff(Receipt receipt) {
        String recorded = blank(receipt.recordedBy()) ? null : shorten(receipt.recordedBy().trim(), 55);
        String collected = !receipt.paid() || blank(receipt.collectedBy()) ? null : shorten(receipt.collectedBy().trim(), 55);
        if (recorded != null && recorded.equals(collected)) return "Enregistré et encaissé par " + recorded;
        return join("  ·  ", recorded == null ? null : "Enregistré par " + recorded, collected == null ? null : "Encaissé par " + collected);
    }

    /** Une date, trois au plus en toutes lettres, sinon le nombre de messes et la période. */
    private static String when(Receipt receipt) {
        var dates = receipt.dates().stream().sorted().toList();
        String hour = receipt.time() == null ? "" : " à " + time(receipt.time());
        if (dates.isEmpty()) return "Date à fixer";
        if (dates.size() == 1) return upper(day(dates.get(0))) + hour;
        if (dates.size() <= 3) return upper(String.join(", ", dates.stream().map(PaperStyle::day).toList())) + hour;
        return dates.size() + " messes, du " + PaperStyle.date(dates.get(0)) + " au " + PaperStyle.date(dates.get(dates.size() - 1)) + hour;
    }

    private static PdfPTable table(float[] columns, float width) {
        var table = new PdfPTable(columns);
        table.setTotalWidth(width);
        table.setWidthPercentage(100);
        return table;
    }

    private static PdfPCell right(PdfPCell cell) {
        cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        return cell;
    }

    private static PdfPCell padded(PdfPCell cell, float above, float below) {
        cell.setPaddingTop(above);
        cell.setPaddingBottom(below);
        return cell;
    }

    private static String money(long amount) {
        return NumberFormat.getIntegerInstance(Locale.FRENCH).format(amount).replace('\u202f', '\u00a0') + "\u00a0F\u00a0CFA";
    }

    private static String name(Parish parish) {
        return blank(parish.name()) ? "Paroisse" : parish.name();
    }

    private static String text(String value) {
        return blank(value) ? "—" : value.trim().replaceAll("\\s+", " ");
    }

    private static String shorten(String value, int length) {
        return value.length() <= length ? value : value.substring(0, length - 1).trim() + "…";
    }

    private static String upper(String value) {
        return value.substring(0, 1).toUpperCase(Locale.FRENCH) + value.substring(1);
    }

    private static String join(String between, String... values) {
        return String.join(between, java.util.Arrays.stream(values).filter(value -> !blank(value)).map(String::trim).toList());
    }
}
