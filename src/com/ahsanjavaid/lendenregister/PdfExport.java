package com.ahsanjavaid.lendenregister;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Nicely formatted PDF of the register (whole register or one person),
 * drawn with Android's built-in PdfDocument — no libraries, no permissions.
 * Emerald-and-gold style matching the app. A4 pages, multi-page with
 * repeated table headings and page numbers.
 */
public final class PdfExport {

    private static final int PAGE_W = 595;   // A4 at 72dpi
    private static final int PAGE_H = 842;
    private static final int MARGIN = 36;
    private static final int CONTENT_W = PAGE_W - 2 * MARGIN; // 523
    private static final int BOTTOM = PAGE_H - 48;

    private static final int EMERALD = Color.parseColor("#0B3D2E");
    private static final int EMERALD_LIGHT = Color.parseColor("#0E5A43");
    private static final int GOLD = Color.parseColor("#C9A227");
    private static final int GOLD_DARK = Color.parseColor("#8A6D00");
    private static final int CREAM = Color.parseColor("#FAF6EC");
    private static final int INK = Color.parseColor("#1C2420");
    private static final int MUTED = Color.parseColor("#6B756E");
    private static final int LINE = Color.parseColor("#E7DFC8");

    // Date | Occasion | Money | Roti | Tram | Other gift | Reason
    private static final String[] HEADS =
            {"Date", "Occasion", "Money", "Roti", "Tram", "Other gift", "Reason"};
    private static final int[] COL_W = {62, 76, 68, 48, 48, 76, 145}; // sums to 523

    private PdfExport() { }

    /** Data for one person only, taken from the whole-register data. */
    public static Backup.Data forPerson(Backup.Data all, long personId) {
        Backup.Data out = new Backup.Data();
        out.exportedAt = all.exportedAt;
        for (Backup.PersonData p : all.people) {
            if (p.id == personId) out.people.add(p);
        }
        for (Backup.EntryData e : all.entries) {
            if (e.personId == personId) out.entries.add(e);
        }
        return out;
    }

    /** Safe file-name part from a person's name, e.g. "Abdul Rashid" -> "abdul-rashid". */
    public static String fileNamePart(String name) {
        String cleaned = name == null ? "" : name.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        return cleaned.isEmpty() ? "person" : cleaned;
    }

    /**
     * Builds the PDF. subtitle is shown under the title, e.g.
     * "Whole register" or a person's name.
     */
    public static byte[] generate(Backup.Data data, String subtitle) throws IOException {
        PdfDocument doc = new PdfDocument();
        try {
            Renderer r = new Renderer(doc);
            r.titleBlock(subtitle, data.exportedAt);
            if (data.people.isEmpty()) {
                r.paragraph("No people in this register yet.", MUTED, 12);
            }
            for (Backup.PersonData person : data.people) {
                List<Backup.EntryData> entries = new ArrayList<>();
                long received = 0, given = 0;
                for (Backup.EntryData e : data.entries) {
                    if (e.personId != person.id) continue;
                    entries.add(e);
                    if ("received".equals(e.direction)) received += e.amountPaise;
                    else given += e.amountPaise;
                }
                r.personSection(person, entries, received, given);
            }
            r.finishPage();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.writeTo(out);
            return out.toByteArray();
        } finally {
            doc.close();
        }
    }

    static String rupees(long paise) {
        return MainActivity.rupees(paise);
    }

    static String prettyDate(String iso) {
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            SimpleDateFormat out = new SimpleDateFormat("d MMM yyyy", Locale.ENGLISH);
            return out.format(in.parse(iso));
        } catch (Exception e) {
            return iso == null ? "" : iso;
        }
    }

    private static String orDash(String s) {
        return s == null || s.trim().isEmpty() ? "—" : s.trim();
    }

    /** Stateful page renderer: starts pages on demand, tracks the y cursor. */
    private static final class Renderer {
        private final PdfDocument doc;
        private PdfDocument.Page page;
        private Canvas canvas;
        private int pageNumber = 0;
        private float y;

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Renderer(PdfDocument doc) {
            this.doc = doc;
            startPage();
        }

        private void startPage() {
            pageNumber++;
            PdfDocument.PageInfo info =
                    new PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create();
            page = doc.startPage(info);
            canvas = page.getCanvas();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(CREAM);
            canvas.drawRect(0, 0, PAGE_W, PAGE_H, paint);
            y = MARGIN;
        }

        void finishPage() {
            if (page == null) return;
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            paint.setTextSize(9);
            paint.setColor(MUTED);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("Len-Den Register · Founder: Ahsan Javaid · Page " + pageNumber,
                    PAGE_W / 2f, PAGE_H - 24, paint);
            paint.setTextAlign(Paint.Align.LEFT);
            doc.finishPage(page);
            page = null;
        }

        private void newPage() {
            finishPage();
            startPage();
        }

        /** Ensures at least height points remain; otherwise starts a new page. */
        private void ensure(float height) {
            if (y + height > BOTTOM) newPage();
        }

        void titleBlock(String subtitle, String exportedAt) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(EMERALD);
            canvas.drawRoundRect(new RectF(MARGIN, y, MARGIN + CONTENT_W, y + 78),
                    14, 14, paint);
            paint.setColor(GOLD);
            canvas.drawRect(MARGIN, y + 74, MARGIN + CONTENT_W, y + 78, paint);

            paint.setColor(Color.WHITE);
            paint.setTypeface(Typeface.create("serif", Typeface.BOLD));
            paint.setTextSize(24);
            canvas.drawText("Len-Den Register", MARGIN + 18, y + 34, paint);

            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            paint.setTextSize(12);
            paint.setColor(Color.parseColor("#D9E8DF"));
            String sub = (subtitle == null ? "" : subtitle)
                    + (exportedAt == null || exportedAt.isEmpty() ? ""
                       : "  ·  " + prettyDate(exportedAt));
            canvas.drawText(sub, MARGIN + 18, y + 56, paint);
            y += 78 + 18;
        }

        void paragraph(String text, int color, float size) {
            ensure(size + 10);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            paint.setTextSize(size);
            paint.setColor(color);
            canvas.drawText(text, MARGIN, y + size, paint);
            y += size + 10;
        }

        void personSection(Backup.PersonData person, List<Backup.EntryData> entries,
                           long received, long given) {
            // Keep the person heading with at least the table header + one row.
            ensure(96);
            paint.setTypeface(Typeface.create("serif", Typeface.BOLD));
            paint.setTextSize(17);
            paint.setColor(EMERALD);
            canvas.drawText(person.name, MARGIN, y + 17, paint);
            y += 24;

            if (person.note != null && !person.note.trim().isEmpty()) {
                paragraph(person.note.trim(), MUTED, 11);
            }

            long balance = received - given;
            String totals = "They gave " + rupees(received)
                    + "   ·   You gave " + rupees(given)
                    + "   ·   " + (balance > 0 ? "Still to return " + rupees(balance)
                                   : balance < 0 ? "Given extra " + rupees(-balance)
                                                 : "Barabar");
            paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            paint.setTextSize(11);
            paint.setColor(GOLD_DARK);
            ensure(20);
            canvas.drawText(totals, MARGIN, y + 11, paint);
            y += 20;

            tableHeader();
            if (entries.isEmpty()) {
                ensure(22);
                paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                paint.setTextSize(10);
                paint.setColor(MUTED);
                canvas.drawText("No entries yet.", MARGIN + 6, y + 14, paint);
                y += 22;
            }
            boolean shade = false;
            for (Backup.EntryData e : entries) {
                entryRow(e, shade);
                shade = !shade;
            }
            y += 16; // gap before next person
        }

        private void tableHeader() {
            ensure(24);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(EMERALD);
            canvas.drawRect(MARGIN, y, MARGIN + CONTENT_W, y + 22, paint);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            paint.setTextSize(9.5f);
            paint.setColor(Color.WHITE);
            float x = MARGIN;
            for (int i = 0; i < HEADS.length; i++) {
                canvas.drawText(HEADS[i], x + 5, y + 15, paint);
                x += COL_W[i];
            }
            y += 22;
        }

        private void entryRow(Backup.EntryData e, boolean shade) {
            boolean received = "received".equals(e.direction);
            String money = e.amountPaise == 0 ? "—"
                    : (received ? "+" : "−") + rupees(e.amountPaise);
            String[] cells = {
                    prettyDate(e.date),
                    orDash(e.occasion),
                    money,
                    orDash(e.roti),
                    orDash(e.tram),
                    orDash(e.otherGift),
                    orDash(e.reason),
            };

            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            paint.setTextSize(9.5f);
            List<List<String>> wrapped = new ArrayList<>();
            int maxLines = 1;
            for (int i = 0; i < cells.length; i++) {
                List<String> lines = wrap(cells[i], COL_W[i] - 10);
                wrapped.add(lines);
                maxLines = Math.max(maxLines, lines.size());
            }
            float rowH = Math.max(20, maxLines * 12 + 8);

            if (y + rowH > BOTTOM) {
                newPage();
                tableHeader();
            }

            if (shade) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                canvas.drawRect(MARGIN, y, MARGIN + CONTENT_W, y + rowH, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(0.6f);
            paint.setColor(LINE);
            canvas.drawLine(MARGIN, y + rowH, MARGIN + CONTENT_W, y + rowH, paint);
            paint.setStyle(Paint.Style.FILL);

            float x = MARGIN;
            for (int i = 0; i < cells.length; i++) {
                boolean moneyCol = i == 2;
                paint.setTypeface(Typeface.create("sans-serif",
                        moneyCol ? Typeface.BOLD : Typeface.NORMAL));
                paint.setTextSize(9.5f);
                paint.setColor(moneyCol
                        ? (received ? EMERALD_LIGHT : GOLD_DARK) : INK);
                List<String> lines = wrapped.get(i);
                for (int line = 0; line < lines.size(); line++) {
                    canvas.drawText(lines.get(line), x + 5, y + 15 + line * 12, paint);
                }
                x += COL_W[i];
            }
            y += rowH;
        }

        /** Word-wraps text to maxWidth using the current paint; hard-breaks long words. */
        private List<String> wrap(String text, float maxWidth) {
            List<String> lines = new ArrayList<>();
            String remaining = text == null ? "" : text.trim();
            if (remaining.isEmpty()) {
                lines.add("—");
                return lines;
            }
            while (!remaining.isEmpty()) {
                int count = paint.breakText(remaining, true, maxWidth, null);
                if (count <= 0) count = 1;
                if (count >= remaining.length()) {
                    lines.add(remaining);
                    break;
                }
                int split = remaining.lastIndexOf(' ', count);
                if (split <= 0) split = count; // single long word: hard break
                lines.add(remaining.substring(0, split).trim());
                remaining = remaining.substring(split).trim();
                if (lines.size() >= 6 && !remaining.isEmpty()) {
                    // Sensible truncation for very long text.
                    String last = lines.get(lines.size() - 1);
                    lines.set(lines.size() - 1, last + "…");
                    break;
                }
            }
            return lines;
        }
    }
}
