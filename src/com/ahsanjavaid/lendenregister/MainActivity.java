package com.ahsanjavaid.lendenregister;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;

/**
 * Kashmiri Len-Den Register.
 * People-only structure: open a person, record Mubarak money, roti, tram and
 * other gifts given/received, with occasion, reason and date.
 * Local SQLite works fully offline and starts completely empty.
 * Optional Google login (v2.0) saves the register online so deleting
 * and reinstalling the app, then logging in, brings the data back.
 */
public class MainActivity extends Activity {

    private static final int EMERALD = Color.parseColor("#0B3D2E");
    private static final int EMERALD_LIGHT = Color.parseColor("#0E5A43");
    private static final int GOLD = Color.parseColor("#C9A227");
    private static final int CREAM = Color.parseColor("#FAF6EC");
    private static final int INK = Color.parseColor("#1C2420");
    private static final int MUTED = Color.parseColor("#6B756E");
    private static final int CARD = Color.WHITE;
    private static final int LINE = Color.parseColor("#E7DFC8");

    private static final int REQ_BACKUP = 41;
    private static final int REQ_RESTORE = 42;
    private static final int REQ_PDF_ALL = 43;
    private static final int REQ_PDF_PERSON = 44;
    private static final int REQ_SIGN_IN = 9001;

    private long pdfPersonId = -1;

    private Db db;
    private CloudSync cloudSync;
    private TextView cloudStatusView;
    private long openPersonId = -1;
    private boolean onToolsPage = false;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        db = new Db(this);
        cloudSync = new CloudSync(this, new CloudSync.LocalStore() {
            public Backup.Data currentData() { return currentBackupData(); }
            public void applyData(Backup.Data data) { applyDataToDb(data); }
        }, new CloudSync.Listener() {
            public void onStatus(CloudSync.Status status, String detail) {
                if (cloudStatusView != null) {
                    cloudStatusView.setText(cloudStatusText());
                }
            }
            public void onDownloaded(int people, int entries) {
                Toast.makeText(MainActivity.this,
                        "Saved register downloaded: " + people + " people, "
                                + entries + " entries", Toast.LENGTH_LONG).show();
                if (onToolsPage) showTools();
                else if (openPersonId != -1) showProfile(openPersonId);
                else showHome("");
            }
            public void onConflict(Backup.Data cloudData, long cloudUpdatedAt) {
                showConflictDialog(cloudData, cloudUpdatedAt);
            }
        });
        showHome("");
        // If already signed in, check the cloud register on start.
        cloudSync.syncNow();
    }

    @Override
    public void onBackPressed() {
        if (openPersonId != -1 || onToolsPage) showHome("");
        else super.onBackPressed();
    }

    // ---------- formatting helpers ----------

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** ₹ with Indian digit grouping, e.g. ₹1,00,000. Paise shown only if non-zero. */
    static String rupees(long paise) {
        long rupees = paise / 100;
        long rem = Math.abs(paise % 100);
        String s = String.valueOf(Math.abs(rupees));
        StringBuilder out = new StringBuilder();
        int n = s.length();
        for (int i = 0; i < n; i++) {
            if (i > 0 && (n - i) % 2 == 1 && n - i >= 3) out.append(',');
            out.append(s.charAt(i));
        }
        String base = "₹" + out;
        if (rem != 0) base += "." + (rem < 10 ? "0" : "") + rem;
        return paise < 0 ? "-" + base : base;
    }

    private String prettyDate(String iso) {
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            SimpleDateFormat out = new SimpleDateFormat("d MMM yyyy", Locale.ENGLISH);
            return out.format(in.parse(iso));
        } catch (Exception e) {
            return iso;
        }
    }

    private String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US)
                .format(Calendar.getInstance().getTime());
    }

    private String orDash(String s) {
        return s == null || s.trim().isEmpty() ? "—" : s.trim();
    }

    // ---------- view helpers ----------

    private TextView tv(String text, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        return t;
    }

    private TextView serif(String text, float size, int color) {
        TextView t = tv(text, size, color, true);
        t.setTypeface(Typeface.create("serif", Typeface.BOLD));
        return t;
    }

    private LinearLayout column(int pad) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(pad), dp(pad), dp(pad), dp(pad));
        return l;
    }

    private GradientDrawable rounded(int fill, int radius, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radius));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    private LinearLayout card() {
        LinearLayout l = column(16);
        l.setBackground(rounded(CARD, 16, LINE));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        l.setLayoutParams(lp);
        l.setElevation(dp(2));
        return l;
    }

    private Button primaryButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(16);
        b.setAllCaps(false);
        b.setBackground(rounded(EMERALD_LIGHT, 14, 0));
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        return b;
    }

    private Button goldButton(String text) {
        Button b = primaryButton(text);
        b.setTextColor(EMERALD);
        b.setBackground(rounded(GOLD, 14, 0));
        return b;
    }

    private Button plainButton(String text) {
        Button b = primaryButton(text);
        b.setTextColor(EMERALD);
        b.setBackground(rounded(CREAM, 14, GOLD));
        return b;
    }

    private EditText input(String hint, int inputType) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(inputType);
        e.setTextSize(16);
        e.setTextColor(INK);
        e.setBackground(rounded(Color.WHITE, 10, LINE));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        e.setLayoutParams(lp);
        return e;
    }

    private TextView label(String text) {
        TextView t = tv(text, 13, MUTED, true);
        t.setPadding(0, dp(6), 0, dp(4));
        return t;
    }

    private ScrollView scroll(View content) {
        ScrollView s = new ScrollView(this);
        s.setBackgroundColor(CREAM);
        s.addView(content);
        return s;
    }

    /** About card — the one proper founder mention inside the app. */
    private LinearLayout aboutCard() {
        LinearLayout card = card();
        card.addView(serif("About", 18, EMERALD));
        TextView body = tv("Len-Den Register · Version 2.0\n"
                + "Founded by Ahsan Javaid", 14, MUTED, false);
        body.setPadding(0, dp(4), 0, 0);
        card.addView(body);
        return card;
    }

    private LinearLayout header(String title, String subtitle) {
        LinearLayout h = column(20);
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{EMERALD, EMERALD_LIGHT});
        g.setCornerRadius(dp(20));
        h.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(14);
        h.setLayoutParams(lp);
        h.addView(serif(title, 26, Color.WHITE));
        if (subtitle != null) {
            TextView sub = tv(subtitle, 14, Color.parseColor("#D9E8DF"), false);
            sub.setPadding(0, dp(4), 0, 0);
            h.addView(sub);
        }
        return h;
    }

    // ---------- home: people list + overall hisaab ----------

    private void showHome(String query) {
        openPersonId = -1;
        onToolsPage = false;
        LinearLayout root = column(16);
        root.addView(header("Len-Den Register",
                "Mubarak money, roti, tram — who gave, who to return to"));

        List<Db.Person> people = db.listPeople();
        long received = 0, given = 0;
        for (Db.Person p : people) { received += p.receivedPaise; given += p.givenPaise; }
        long toReturn = received - given;

        LinearLayout hisaab = card();
        hisaab.addView(serif("Your hisaab", 18, EMERALD));
        hisaab.addView(statRow("Mubarak received", rupees(received), EMERALD_LIGHT));
        hisaab.addView(statRow("You gave", rupees(given), INK));
        hisaab.addView(statRow(toReturn >= 0 ? "Still to return" : "Given extra",
                rupees(Math.abs(toReturn)), GOLD == 0 ? INK : Color.parseColor("#8A6D00")));
        root.addView(hisaab);

        Button tools = plainButton("Backup, restore & PDF  ›");
        LinearLayout.LayoutParams toolsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        toolsLp.bottomMargin = dp(12);
        tools.setLayoutParams(toolsLp);
        tools.setOnClickListener(v -> showTools());
        root.addView(tools);

        EditText search = input("Search people…", InputType.TYPE_CLASS_TEXT);
        search.setText(query);
        search.setSelection(query.length());
        root.addView(search);

        Button add = goldButton("+  Add person");
        add.setOnClickListener(v -> personDialog(null));
        root.addView(add);
        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(1, dp(14)));
        root.addView(spacer);

        LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(listBox);
        fillPeople(listBox, people, query);
        TextView cloudLine = tv(cloudStatusText(), 13, MUTED, false);
        cloudLine.setGravity(Gravity.CENTER);
        cloudLine.setPadding(0, dp(14), 0, 0);
        cloudLine.setOnClickListener(v -> showTools());
        cloudStatusView = cloudLine;
        root.addView(cloudLine);

        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                fillPeople(listBox, db.listPeople(), s.toString());
            }
            public void afterTextChanged(Editable s) { }
        });

        setContentView(scroll(root));
    }

    // ---------- second page: backup, restore & PDF ----------

    private void showTools() {
        openPersonId = -1;
        onToolsPage = true;
        LinearLayout root = column(16);

        Button back = plainButton("‹  Back");
        back.setOnClickListener(v -> showHome(""));
        root.addView(back);
        View sp = new View(this);
        sp.setLayoutParams(new LinearLayout.LayoutParams(1, dp(12)));
        root.addView(sp);

        root.addView(header("Backup, restore & PDF",
                "Save your register, bring it back, or download it as PDF"));
        root.addView(accountCard());
        root.addView(backupCard());
        root.addView(pdfCard());
        root.addView(aboutCard());

        setContentView(scroll(root));
    }

    /** PDF choice: whole register, or tap one person for their PDF only. */
    private LinearLayout pdfCard() {
        LinearLayout card = card();
        card.addView(serif("Download PDF", 18, EMERALD));
        TextView hint = tv("PDF is for viewing, printing and sharing. To move your "
                + "register to a new phone, use Backup + Restore above.",
                14, MUTED, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        card.addView(hint);

        Button whole = primaryButton("Download whole register PDF");
        whole.setOnClickListener(v -> startPdfExport(-1, null));
        card.addView(whole);

        TextView or = tv("— or one person only —", 14, MUTED, true);
        or.setGravity(Gravity.CENTER);
        or.setPadding(0, dp(14), 0, dp(8));
        card.addView(or);

        List<Db.Person> people = db.listPeople();
        if (people.isEmpty()) {
            TextView none = tv("No people yet — add a person on the front page first, "
                    + "then their name will appear here.", 14, MUTED, false);
            card.addView(none);
        }
        for (Db.Person person : people) {
            Button one = plainButton("⬇  " + person.name + " PDF");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            one.setLayoutParams(lp);
            one.setOnClickListener(v -> startPdfExport(person.id, person.name));
            card.addView(one);
        }
        return card;
    }

    // ---------- backup & restore (one JSON file, no login) ----------

    private LinearLayout backupCard() {
        LinearLayout card = card();
        card.addView(serif("Backup & restore", 18, EMERALD));
        TextView hint = tv("Save your whole register as one file — keep it in Files, "
                + "Google Drive, or send it to yourself on WhatsApp. On a new phone, "
                + "install the app and tap Restore. No account needed.",
                14, MUTED, false);
        hint.setPadding(0, dp(4), 0, dp(10));
        card.addView(hint);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button backup = primaryButton("⬇  Backup");
        backup.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        backup.setOnClickListener(v -> startBackup());
        row.addView(backup);
        View gap = new View(this);
        gap.setLayoutParams(new LinearLayout.LayoutParams(dp(10), 1));
        row.addView(gap);
        Button restore = plainButton("⬆  Restore");
        restore.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        restore.setOnClickListener(v -> startRestore());
        row.addView(restore);
        card.addView(row);

        return card;
    }

    /** personId -1 exports the whole register; otherwise just that person. */
    private void startPdfExport(long personId, String personName) {
        if (db.listPeople().isEmpty()) {
            Toast.makeText(this, "Nothing to download yet — add a person first",
                    Toast.LENGTH_LONG).show();
            return;
        }
        pdfPersonId = personId;
        String fileName = personId == -1
                ? "len-den-register-" + today() + ".pdf"
                : "len-den-" + PdfExport.fileNamePart(personName) + "-" + today() + ".pdf";
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/pdf");
        intent.putExtra(Intent.EXTRA_TITLE, fileName);
        try {
            startActivityForResult(intent, personId == -1 ? REQ_PDF_ALL : REQ_PDF_PERSON);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app found to save the PDF file",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void writePdf(Uri uri, long personId) {
        Backup.Data all = currentBackupData();
        Backup.Data data = personId == -1 ? all : PdfExport.forPerson(all, personId);
        String subtitle = personId == -1 ? "Whole register"
                : data.people.isEmpty() ? "Len-den profile" : data.people.get(0).name;
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IllegalStateException("no output stream");
            out.write(PdfExport.generate(data, subtitle));
            out.flush();
            Toast.makeText(this, "PDF saved: " + data.entries.size()
                    + " entries — share or print it anywhere", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            new AlertDialog.Builder(this)
                    .setTitle("PDF could not be saved")
                    .setMessage("Please try again and choose a place like Downloads "
                            + "or Google Drive.")
                    .setPositiveButton("OK", null)
                    .show();
        }
    }

    private void startBackup() {
        if (db.listPeople().isEmpty()) {
            Toast.makeText(this, "Nothing to back up yet — add a person first",
                    Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "len-den-backup-" + today() + ".json");
        try {
            startActivityForResult(intent, REQ_BACKUP);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app found to save the backup file",
                    Toast.LENGTH_LONG).show();
        }
    }

    private void startRestore() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        // Backups arriving via WhatsApp/Drive can carry odd MIME types;
        // the file contents are validated after picking, so allow any file.
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQ_RESTORE);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app found to pick the backup file",
                    Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_SIGN_IN) {
            handleSignInResult(data);
            return;
        }
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_BACKUP) writeBackup(uri);
        else if (requestCode == REQ_RESTORE) readBackup(uri);
        else if (requestCode == REQ_PDF_ALL) writePdf(uri, -1);
        else if (requestCode == REQ_PDF_PERSON) writePdf(uri, pdfPersonId);
    }

    private Backup.Data currentBackupData() {
        Backup.Data data = new Backup.Data();
        data.exportedAt = today();
        for (Db.Person p : db.listPeople()) {
            Backup.PersonData pd = new Backup.PersonData();
            pd.id = p.id;
            pd.name = p.name;
            pd.note = p.note;
            data.people.add(pd);
        }
        for (Db.Entry e : db.allEntries()) {
            Backup.EntryData ed = new Backup.EntryData();
            ed.personId = e.personId;
            ed.direction = e.direction;
            ed.amountPaise = e.amountPaise;
            ed.roti = e.roti;
            ed.tram = e.tram;
            ed.otherGift = e.otherGift;
            ed.occasion = e.occasion;
            ed.reason = e.reason;
            ed.date = e.date;
            data.entries.add(ed);
        }
        return data;
    }

    private void writeBackup(Uri uri) {
        Backup.Data data = currentBackupData();
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new IllegalStateException("no output stream");
            out.write(Backup.toJson(data).getBytes(StandardCharsets.UTF_8));
            out.flush();
            Toast.makeText(this, "Backup saved: " + data.people.size() + " people, "
                    + data.entries.size() + " entries", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            new AlertDialog.Builder(this)
                    .setTitle("Backup could not be saved")
                    .setMessage("Please try again and choose a place like Downloads "
                            + "or Google Drive.")
                    .setPositiveButton("OK", null)
                    .show();
        }
    }

    private void readBackup(Uri uri) {
        String text;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("no input stream");
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int read;
            while ((read = in.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
                if (buffer.size() > 10 * 1024 * 1024) {
                    throw new IllegalStateException("file too large");
                }
            }
            text = new String(buffer.toByteArray(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            backupError("That file could not be opened. Please choose the .json file "
                    + "saved by the Backup button.");
            return;
        }

        final Backup.Data data;
        try {
            data = Backup.parse(text);
        } catch (Backup.BackupException e) {
            backupError(e.getMessage());
            return;
        }

        int currentPeople = db.listPeople().size();
        int currentEntries = db.allEntries().size();
        String when = data.exportedAt.isEmpty() ? ""
                : " (saved on " + prettyDate(data.exportedAt) + ")";
        String message;
        if (currentPeople == 0) {
            message = "Restore this backup" + when + "?\n\nIt has "
                    + data.people.size() + " people and " + data.entries.size()
                    + " entries. Your register is empty, so nothing will be lost.";
        } else {
            message = "Restore this backup" + when + "?\n\nIt has "
                    + data.people.size() + " people and " + data.entries.size()
                    + " entries.\n\nYour current register (" + currentPeople
                    + " people, " + currentEntries + " entries) will be replaced. "
                    + "This cannot be undone — tap Backup first if you want to keep it.";
        }
        new AlertDialog.Builder(this)
                .setTitle("Restore backup?")
                .setMessage(message)
                .setPositiveButton("Restore", (d, w) -> applyRestore(data))
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Applies a register (from backup file or cloud) to local SQLite. */
    private void applyDataToDb(Backup.Data data) {
        Map<Long, Integer> indexByBackupId = new HashMap<>();
        List<Db.Person> people = new ArrayList<>();
        List<List<Db.Entry>> entriesPerPerson = new ArrayList<>();
        for (Backup.PersonData pd : data.people) {
            indexByBackupId.put(pd.id, people.size());
            Db.Person p = new Db.Person();
            p.name = pd.name;
            p.note = pd.note;
            people.add(p);
            entriesPerPerson.add(new ArrayList<>());
        }
        for (Backup.EntryData ed : data.entries) {
            Db.Entry e = new Db.Entry();
            e.direction = ed.direction;
            e.amountPaise = ed.amountPaise;
            e.roti = ed.roti;
            e.tram = ed.tram;
            e.otherGift = ed.otherGift;
            e.occasion = ed.occasion;
            e.reason = ed.reason;
            e.date = ed.date;
            entriesPerPerson.get(indexByBackupId.get(ed.personId)).add(e);
        }
        db.replaceAll(people, entriesPerPerson);
    }

    private void applyRestore(Backup.Data data) {
        try {
            applyDataToDb(data);
            if (onToolsPage) showTools();
            else showHome("");
            Toast.makeText(this, "Restored: " + data.people.size() + " people, "
                    + data.entries.size() + " entries", Toast.LENGTH_LONG).show();
            if (cloudSync != null) cloudSync.onLocalChanged();
        } catch (Exception e) {
            backupError("Restore failed, so your register was left unchanged. "
                    + "Please try again.");
        }
    }

    private void backupError(String message) {
        new AlertDialog.Builder(this)
                .setTitle("Could not restore")
                .setMessage(message + "\n\nNothing in your register was changed.")
                .setPositiveButton("OK", null)
                .show();
    }

    private LinearLayout statRow(String name, String value, int valueColor) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(6), 0, dp(6));
        TextView n = tv(name, 15, MUTED, false);
        n.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(n);
        row.addView(tv(value, 17, valueColor, true));
        return row;
    }

    private void fillPeople(LinearLayout box, List<Db.Person> people, String query) {
        box.removeAllViews();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        int shown = 0;
        for (Db.Person p : people) {
            if (!q.isEmpty() && !p.name.toLowerCase(Locale.ROOT).contains(q)
                    && !p.note.toLowerCase(Locale.ROOT).contains(q)) continue;
            shown++;
            LinearLayout c = card();
            LinearLayout top = new LinearLayout(this);
            top.setOrientation(LinearLayout.HORIZONTAL);
            TextView name = serif(p.name, 19, EMERALD);
            name.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            top.addView(name);
            long bal = p.toReturnPaise();
            TextView badge = tv(bal > 0 ? "Return " + rupees(bal)
                            : bal < 0 ? "Given extra " + rupees(-bal) : "Barabar",
                    13, bal == 0 ? EMERALD_LIGHT : Color.parseColor("#8A6D00"), true);
            badge.setBackground(rounded(CREAM, 10, GOLD));
            badge.setPadding(dp(10), dp(4), dp(10), dp(4));
            top.addView(badge);
            c.addView(top);
            if (!p.note.trim().isEmpty()) {
                TextView note = tv(p.note.trim(), 14, MUTED, false);
                note.setPadding(0, dp(2), 0, 0);
                c.addView(note);
            }
            TextView totals = tv("They gave " + rupees(p.receivedPaise)
                    + "  ·  You gave " + rupees(p.givenPaise), 14, INK, false);
            totals.setPadding(0, dp(8), 0, 0);
            c.addView(totals);
            c.setOnClickListener(v -> showProfile(p.id));
            box.addView(c);
        }
        if (shown == 0) {
            LinearLayout empty = card();
            empty.addView(serif(people.isEmpty() ? "No one here yet" : "No match", 18, EMERALD));
            TextView hint = tv(people.isEmpty()
                    ? "Tap “Add person”, then open their profile whenever they come. "
                    + "Each entry records the columns of your register:\n\n"
                    + "Date | Occasion | Money | Roti | Tram | Other gift | Reason"
                    : "Try a different search.", 15, MUTED, false);
            hint.setPadding(0, dp(6), 0, 0);
            empty.addView(hint);
            box.addView(empty);
        }
    }

    private void personDialog(Db.Person existing) {
        LinearLayout form = column(20);
        EditText name = input("Name", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        EditText note = input("Note — relation / village (optional)",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        if (existing != null) {
            name.setText(existing.name);
            note.setText(existing.note);
        }
        form.addView(label("Name"));
        form.addView(name);
        form.addView(label("Note (optional)"));
        form.addView(note);

        new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Add person" : "Edit person")
                .setView(form)
                .setPositiveButton("Save", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) {
                        Toast.makeText(this, "Please write a name", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (existing == null) {
                        long id = db.addPerson(n, note.getText().toString().trim());
                        cloudSync.onLocalChanged();
                        showProfile(id);
                    } else {
                        db.updatePerson(existing.id, n, note.getText().toString().trim());
                        cloudSync.onLocalChanged();
                        showProfile(existing.id);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---------- person profile with register table ----------

    private void showProfile(long personId) {
        Db.Person p = db.getPerson(personId);
        if (p == null) { showHome(""); return; }
        openPersonId = personId;
        onToolsPage = false;

        LinearLayout root = column(16);
        Button back = plainButton("‹  People");
        back.setOnClickListener(v -> showHome(""));
        root.addView(back);
        View sp = new View(this);
        sp.setLayoutParams(new LinearLayout.LayoutParams(1, dp(12)));
        root.addView(sp);

        String sub = p.note.trim().isEmpty() ? "Len-den profile" : p.note.trim();
        root.addView(header(p.name, sub));

        LinearLayout totals = card();
        totals.addView(statRow("They gave you", rupees(p.receivedPaise), EMERALD_LIGHT));
        totals.addView(statRow("You gave them", rupees(p.givenPaise), INK));
        long bal = p.toReturnPaise();
        totals.addView(statRow(bal > 0 ? "Still to return" : bal < 0 ? "Given extra" : "Balance",
                bal == 0 ? "Barabar" : rupees(Math.abs(bal)),
                Color.parseColor("#8A6D00")));
        root.addView(totals);

        Button add = goldButton("+  Add money / roti / tram");
        add.setOnClickListener(v -> entryDialog(p, null));
        root.addView(add);
        View spPdf = new View(this);
        spPdf.setLayoutParams(new LinearLayout.LayoutParams(1, dp(10)));
        root.addView(spPdf);
        Button pdf = plainButton("Download PDF — " + p.name + " only");
        pdf.setOnClickListener(v -> startPdfExport(p.id, p.name));
        root.addView(pdf);
        View sp2 = new View(this);
        sp2.setLayoutParams(new LinearLayout.LayoutParams(1, dp(14)));
        root.addView(sp2);

        root.addView(serif("Register", 18, EMERALD));
        TextView tapHint = tv("Tap a row to edit or delete it. Scroll sideways for all columns.",
                13, MUTED, false);
        tapHint.setPadding(0, dp(2), 0, dp(8));
        root.addView(tapHint);
        root.addView(registerTable(p));

        View sp3 = new View(this);
        sp3.setLayoutParams(new LinearLayout.LayoutParams(1, dp(16)));
        root.addView(sp3);

        Button editPerson = plainButton("Edit person");
        editPerson.setOnClickListener(v -> personDialog(p));
        root.addView(editPerson);
        View sp4 = new View(this);
        sp4.setLayoutParams(new LinearLayout.LayoutParams(1, dp(10)));
        root.addView(sp4);
        Button deletePerson = plainButton("Delete person");
        deletePerson.setTextColor(Color.parseColor("#B3261E"));
        deletePerson.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Delete " + p.name + "?")
                .setMessage("This deletes the person and every len-den entry recorded "
                        + "with them. This cannot be undone.")
                .setPositiveButton("Delete", (d, w) -> {
                    db.deletePerson(p.id);
                    cloudSync.onLocalChanged();
                    showHome("");
                })
                .setNegativeButton("Cancel", null)
                .show());
        root.addView(deletePerson);

        setContentView(scroll(root));
    }

    /** Headed register table: Date | Occasion | Money | Roti | Tram | Other gift | Reason */
    private View registerTable(Db.Person p) {
        List<Db.Entry> entries = db.entriesFor(p.id);
        TableLayout table = new TableLayout(this);
        table.setBackground(rounded(CARD, 14, LINE));
        table.setPadding(dp(4), dp(4), dp(4), dp(4));

        String[] heads = {"Date", "Occasion", "Money", "Roti", "Tram", "Other gift", "Reason"};
        TableRow head = new TableRow(this);
        head.setBackgroundColor(EMERALD);
        for (String h : heads) head.addView(cell(h, Color.WHITE, true, 92));
        table.addView(head);

        if (entries.isEmpty()) {
            TableRow row = new TableRow(this);
            TextView c = cell("No entries yet — tap “Add money / roti / tram” above.",
                    MUTED, false, 320);
            row.addView(c);
            table.addView(row);
        }

        int i = 0;
        for (Db.Entry e : entries) {
            TableRow row = new TableRow(this);
            if (i % 2 == 1) row.setBackgroundColor(CREAM);
            boolean received = "received".equals(e.direction);
            String money = e.amountPaise == 0 ? "—"
                    : (received ? "+" : "−") + rupees(e.amountPaise);
            row.addView(cell(prettyDate(e.date), INK, false, 92));
            row.addView(cell(orDash(e.occasion), INK, false, 104));
            row.addView(cell(money, received ? EMERALD_LIGHT
                    : Color.parseColor("#8A6D00"), true, 92));
            row.addView(cell(orDash(e.roti), INK, false, 72));
            row.addView(cell(orDash(e.tram), INK, false, 72));
            row.addView(cell(orDash(e.otherGift), INK, false, 104));
            row.addView(cell(orDash(e.reason), INK, false, 140));
            row.setOnClickListener(v -> entryActions(p, e));
            table.addView(row);
            i++;
        }

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(true);
        hs.addView(table);
        return hs;
    }

    private TextView cell(String text, int color, boolean bold, int minWidthDp) {
        TextView t = tv(text, 14, color, bold);
        t.setMinWidth(dp(minWidthDp));
        t.setPadding(dp(10), dp(9), dp(10), dp(9));
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    private void entryActions(Db.Person p, Db.Entry e) {
        boolean received = "received".equals(e.direction);
        String summary = prettyDate(e.date) + " · "
                + (received ? "They gave you " : "You gave them ")
                + (e.amountPaise == 0 ? "" : rupees(e.amountPaise))
                + (e.occasion.trim().isEmpty() ? "" : " · " + e.occasion.trim());
        new AlertDialog.Builder(this)
                .setTitle(summary)
                .setItems(new CharSequence[]{"Edit entry", "Delete entry"}, (d, which) -> {
                    if (which == 0) {
                        entryDialog(p, e);
                    } else {
                        new AlertDialog.Builder(this)
                                .setTitle("Delete this entry?")
                                .setMessage(summary)
                                .setPositiveButton("Delete", (d2, w2) -> {
                                    db.deleteEntry(e.id);
                                    cloudSync.onLocalChanged();
                                    showProfile(p.id);
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    }
                })
                .show();
    }

    // ---------- add / edit entry ----------

    private void entryDialog(Db.Person p, Db.Entry existing) {
        LinearLayout form = column(20);

        RadioGroup direction = new RadioGroup(this);
        direction.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton theyGave = new RadioButton(this);
        theyGave.setText("They gave me");
        theyGave.setTextSize(15);
        RadioButton iGave = new RadioButton(this);
        iGave.setText("I gave them");
        iGave.setTextSize(15);
        direction.addView(theyGave);
        direction.addView(iGave);
        boolean received = existing == null || "received".equals(existing.direction);
        theyGave.setChecked(received);
        iGave.setChecked(!received);
        form.addView(label("Direction"));
        form.addView(direction);

        EditText money = input("Money ₹ (can be 0 for roti/tram only)",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText roti = input("Roti — e.g. 4 roti", InputType.TYPE_CLASS_TEXT);
        EditText tram = input("Tram — e.g. 1 tram", InputType.TYPE_CLASS_TEXT);
        EditText other = input("Other gift — e.g. bakery box, suit",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText occasion = input("Occasion — e.g. Passed 12th, Eid, wedding",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText reason = input("Reason — e.g. Mubarak",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);

        final String[] dateIso = {existing != null ? existing.date : today()};
        Button dateBtn = plainButton("Date: " + prettyDate(dateIso[0]));
        dateBtn.setOnClickListener(v -> {
            String[] parts = dateIso[0].split("-");
            int y = Integer.parseInt(parts[0]);
            int m = Integer.parseInt(parts[1]) - 1;
            int d = Integer.parseInt(parts[2]);
            new DatePickerDialog(this, (view, yy, mm, dd) -> {
                dateIso[0] = String.format(Locale.US, "%04d-%02d-%02d", yy, mm + 1, dd);
                dateBtn.setText("Date: " + prettyDate(dateIso[0]));
            }, y, m, d).show();
        });

        if (existing != null) {
            if (existing.amountPaise > 0) {
                long r = existing.amountPaise / 100;
                long rem = existing.amountPaise % 100;
                money.setText(rem == 0 ? String.valueOf(r)
                        : r + "." + (rem < 10 ? "0" : "") + rem);
            }
            roti.setText(existing.roti);
            tram.setText(existing.tram);
            other.setText(existing.otherGift);
            occasion.setText(existing.occasion);
            reason.setText(existing.reason);
        }

        form.addView(label("Money ₹"));
        form.addView(money);
        form.addView(label("Roti"));
        form.addView(roti);
        form.addView(label("Tram"));
        form.addView(tram);
        form.addView(label("Other gift"));
        form.addView(other);
        form.addView(label("Occasion"));
        form.addView(occasion);
        form.addView(label("Reason"));
        form.addView(reason);
        form.addView(label("Date"));
        form.addView(dateBtn);

        ScrollView sv = new ScrollView(this);
        sv.addView(form);

        new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Add entry — " + p.name : "Edit entry")
                .setView(sv)
                .setPositiveButton("Save", (d, w) -> {
                    long paise = parsePaise(money.getText().toString());
                    String rotiT = roti.getText().toString().trim();
                    String tramT = tram.getText().toString().trim();
                    String otherT = other.getText().toString().trim();
                    if (paise <= 0 && rotiT.isEmpty() && tramT.isEmpty() && otherT.isEmpty()) {
                        Toast.makeText(this,
                                "Add money, roti, tram or a gift first",
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    Db.Entry e = existing != null ? existing : new Db.Entry();
                    e.personId = p.id;
                    e.direction = theyGave.isChecked() ? "received" : "given";
                    e.amountPaise = Math.max(paise, 0);
                    e.roti = rotiT;
                    e.tram = tramT;
                    e.otherGift = otherT;
                    e.occasion = occasion.getText().toString().trim();
                    e.reason = reason.getText().toString().trim();
                    e.date = dateIso[0];
                    if (existing == null) db.addEntry(e);
                    else db.updateEntry(e);
                    cloudSync.onLocalChanged();
                    showProfile(p.id);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---------- Google login & cloud sync ----------

    private String cloudStatusText() {
        if (cloudSync == null) return "";
        FirebaseUser user = cloudSync.currentUser();
        if (user == null) {
            return "☁ Not signed in — data only on this phone. Tap to save online ›";
        }
        String who = user.getEmail() != null ? user.getEmail() : "Google account";
        switch (cloudSync.status()) {
            case SAVING: return "☁ Saving online… (" + who + ")";
            case OFFLINE: return "☁ Offline, will sync later (" + who + ")";
            case CONFLICT: return "☁ Two registers found — tap to choose ›";
            case ERROR: return "☁ Cloud problem — tap for details ›";
            default: return "☁ Saved online ✓ (" + who + ")";
        }
    }

    private LinearLayout accountCard() {
        LinearLayout card = card();
        card.addView(serif("Account & cloud", 18, EMERALD));
        FirebaseUser user = cloudSync.currentUser();
        if (user == null) {
            TextView hint = tv("Log in with Google so your register is saved "
                    + "online. Delete the app, reinstall, log in again — "
                    + "your data comes back. Only you can see your register.",
                    14, MUTED, false);
            hint.setPadding(0, dp(4), 0, dp(10));
            card.addView(hint);
            Button signIn = primaryButton("Sign in with Google");
            signIn.setOnClickListener(v -> startSignIn());
            card.addView(signIn);
        } else {
            String name = user.getDisplayName();
            String email = user.getEmail();
            TextView who = tv((name != null && !name.isEmpty() ? name + "\n" : "")
                    + (email != null ? email : "Signed in with Google"),
                    15, INK, true);
            who.setPadding(0, dp(4), 0, dp(6));
            card.addView(who);
            TextView status = tv(cloudStatusText(), 14, MUTED, false);
            status.setPadding(0, 0, 0, dp(10));
            cloudStatusView = status;
            card.addView(status);

            Button syncNow = primaryButton("Sync now");
            syncNow.setOnClickListener(v -> cloudSync.syncNow());
            card.addView(syncNow);
            View gap = new View(this);
            gap.setLayoutParams(new LinearLayout.LayoutParams(1, dp(10)));
            card.addView(gap);
            Button signOut = plainButton("Sign out");
            signOut.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Sign out?")
                    .setMessage("Your register stays on this phone and stays "
                            + "saved online in your Google account. It will "
                            + "stop syncing until you log in again.")
                    .setPositiveButton("Sign out", (d, w) -> doSignOut())
                    .setNegativeButton("Cancel", null)
                    .show());
            card.addView(signOut);
        }
        return card;
    }

    private GoogleSignInClient googleClient() {
        GoogleSignInOptions.Builder builder = new GoogleSignInOptions
                .Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail();
        // default_web_client_id is generated by the google-services
        // plugin only after the app SHA-1 is added in Firebase and
        // google-services.json is re-downloaded. Look it up by name so
        // the app still builds/runs before that step; sign-in then
        // shows the friendly error until setup is completed.
        int webClientId = getResources().getIdentifier(
                "default_web_client_id", "string", getPackageName());
        if (webClientId != 0) {
            builder.requestIdToken(getString(webClientId));
        }
        return GoogleSignIn.getClient(this, builder.build());
    }

    private void startSignIn() {
        try {
            startActivityForResult(googleClient().getSignInIntent(), REQ_SIGN_IN);
        } catch (Exception e) {
            signInError();
        }
    }

    private void handleSignInResult(Intent data) {
        try {
            Task<GoogleSignInAccount> task =
                    GoogleSignIn.getSignedInAccountFromIntent(data);
            GoogleSignInAccount account = task.getResult(ApiException.class);
            if (account == null || account.getIdToken() == null) {
                signInError();
                return;
            }
            AuthCredential credential =
                    GoogleAuthProvider.getCredential(account.getIdToken(), null);
            FirebaseAuth.getInstance().signInWithCredential(credential)
                    .addOnSuccessListener(result -> {
                        Toast.makeText(this, "Signed in — checking your "
                                + "saved register…", Toast.LENGTH_LONG).show();
                        if (onToolsPage) showTools();
                        cloudSync.syncNow();
                    })
                    .addOnFailureListener(e -> signInError());
        } catch (Exception e) {
            signInError();
        }
    }

    private void signInError() {
        new AlertDialog.Builder(this)
                .setTitle("Sign-in did not work")
                .setMessage("Please check your internet and try again. "
                        + "Your register on this phone is safe either way.")
                .setPositiveButton("OK", null)
                .show();
    }

    private void doSignOut() {
        cloudSync.signOutFirebase();
        try {
            googleClient().signOut().addOnCompleteListener(task -> {
                if (onToolsPage) showTools();
                else showHome("");
            });
        } catch (Exception e) {
            if (onToolsPage) showTools();
            else showHome("");
        }
    }

    private void showConflictDialog(Backup.Data cloudData, long cloudUpdatedAt) {
        Backup.Data local = currentBackupData();
        String when = cloudUpdatedAt > 0
                ? "\nSaved online: " + new SimpleDateFormat(
                        "d MMM yyyy, h:mm a", Locale.ENGLISH)
                        .format(new java.util.Date(cloudUpdatedAt))
                : "";
        String message = "Two different registers were found.\n\n"
                + "This phone: " + local.people.size() + " people, "
                + local.entries.size() + " entries.\n"
                + "Saved online: " + cloudData.people.size() + " people, "
                + cloudData.entries.size() + " entries." + when + "\n\n"
                + "Which one should be kept? The other one will be replaced. "
                + "Tip: tap Cancel and take a Backup file first if unsure.";
        new AlertDialog.Builder(this)
                .setTitle("Which register to keep?")
                .setMessage(message)
                .setPositiveButton("Keep this phone",
                        (d, w) -> cloudSync.resolveConflict(true))
                .setNegativeButton("Download saved",
                        (d, w) -> cloudSync.resolveConflict(false))
                .setNeutralButton("Cancel", (d, w) -> cloudSync.dismissConflict())
                .setCancelable(false)
                .show();
    }

    private long parsePaise(String s) {
        try {
            s = s.trim().replace(",", "").replace("₹", "");
            if (s.isEmpty()) return 0;
            double v = Double.parseDouble(s);
            return Math.round(v * 100);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
