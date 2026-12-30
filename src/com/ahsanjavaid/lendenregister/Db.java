package com.ahsanjavaid.lendenregister;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/** Local-only storage. No account, no server, no sample data: starts empty. */
public class Db extends SQLiteOpenHelper {

    public static class Person {
        public long id;
        public String name;
        public String note;
        public long receivedPaise;
        public long givenPaise;
        public long toReturnPaise() { return receivedPaise - givenPaise; }
    }

    public static class Entry {
        public long id;
        public long personId;
        public String direction; // "received" (they gave me) or "given" (I gave them)
        public long amountPaise;
        public String roti;
        public String tram;
        public String otherGift;
        public String occasion;
        public String reason;
        public String date; // yyyy-MM-dd
    }

    public Db(Context ctx) {
        super(ctx, "lenden.db", null, 1);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE people (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL, note TEXT NOT NULL DEFAULT '')");
        db.execSQL("CREATE TABLE entries (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "person_id INTEGER NOT NULL REFERENCES people(id) ON DELETE CASCADE, " +
                "direction TEXT NOT NULL, amount_paise INTEGER NOT NULL DEFAULT 0, " +
                "roti TEXT NOT NULL DEFAULT '', tram TEXT NOT NULL DEFAULT '', " +
                "other_gift TEXT NOT NULL DEFAULT '', occasion TEXT NOT NULL DEFAULT '', " +
                "reason TEXT NOT NULL DEFAULT '', entry_date TEXT NOT NULL)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) { }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    public long addPerson(String name, String note) {
        ContentValues v = new ContentValues();
        v.put("name", name);
        v.put("note", note);
        return getWritableDatabase().insert("people", null, v);
    }

    public void updatePerson(long id, String name, String note) {
        ContentValues v = new ContentValues();
        v.put("name", name);
        v.put("note", note);
        getWritableDatabase().update("people", v, "id=?", new String[]{String.valueOf(id)});
    }

    public void deletePerson(long id) {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("entries", "person_id=?", new String[]{String.valueOf(id)});
        db.delete("people", "id=?", new String[]{String.valueOf(id)});
    }

    public List<Person> listPeople() {
        List<Person> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT p.id, p.name, p.note, " +
                "COALESCE(SUM(CASE WHEN e.direction='received' THEN e.amount_paise END),0), " +
                "COALESCE(SUM(CASE WHEN e.direction='given' THEN e.amount_paise END),0) " +
                "FROM people p LEFT JOIN entries e ON e.person_id=p.id " +
                "GROUP BY p.id ORDER BY p.name COLLATE NOCASE", null);
        while (c.moveToNext()) {
            Person p = new Person();
            p.id = c.getLong(0);
            p.name = c.getString(1);
            p.note = c.getString(2);
            p.receivedPaise = c.getLong(3);
            p.givenPaise = c.getLong(4);
            out.add(p);
        }
        c.close();
        return out;
    }

    public Person getPerson(long id) {
        for (Person p : listPeople()) if (p.id == id) return p;
        return null;
    }

    public long addEntry(Entry e) {
        return getWritableDatabase().insert("entries", null, values(e));
    }

    public void updateEntry(Entry e) {
        getWritableDatabase().update("entries", values(e), "id=?",
                new String[]{String.valueOf(e.id)});
    }

    public void deleteEntry(long id) {
        getWritableDatabase().delete("entries", "id=?", new String[]{String.valueOf(id)});
    }

    private ContentValues values(Entry e) {
        ContentValues v = new ContentValues();
        v.put("person_id", e.personId);
        v.put("direction", e.direction);
        v.put("amount_paise", e.amountPaise);
        v.put("roti", e.roti);
        v.put("tram", e.tram);
        v.put("other_gift", e.otherGift);
        v.put("occasion", e.occasion);
        v.put("reason", e.reason);
        v.put("entry_date", e.date);
        return v;
    }

    /** Every entry in the register, oldest first per person. Used for backup. */
    public List<Entry> allEntries() {
        List<Entry> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("entries", null, null, null, null, null,
                "person_id ASC, entry_date ASC, id ASC");
        while (c.moveToNext()) out.add(readEntry(c));
        c.close();
        return out;
    }

    /**
     * Replaces the whole register in one transaction (used by restore).
     * entriesPerPerson.get(i) holds the entries for people.get(i); the
     * personId on those entries is ignored and set to the new row id.
     * If anything fails, the old register is left untouched.
     */
    public void replaceAll(List<Person> people, List<List<Entry>> entriesPerPerson) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("entries", null, null);
            db.delete("people", null, null);
            for (int i = 0; i < people.size(); i++) {
                Person p = people.get(i);
                ContentValues v = new ContentValues();
                v.put("name", p.name);
                v.put("note", p.note == null ? "" : p.note);
                long newId = db.insertOrThrow("people", null, v);
                for (Entry e : entriesPerPerson.get(i)) {
                    e.personId = newId;
                    db.insertOrThrow("entries", null, values(e));
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    private Entry readEntry(Cursor c) {
        Entry e = new Entry();
        e.id = c.getLong(c.getColumnIndexOrThrow("id"));
        e.personId = c.getLong(c.getColumnIndexOrThrow("person_id"));
        e.direction = c.getString(c.getColumnIndexOrThrow("direction"));
        e.amountPaise = c.getLong(c.getColumnIndexOrThrow("amount_paise"));
        e.roti = c.getString(c.getColumnIndexOrThrow("roti"));
        e.tram = c.getString(c.getColumnIndexOrThrow("tram"));
        e.otherGift = c.getString(c.getColumnIndexOrThrow("other_gift"));
        e.occasion = c.getString(c.getColumnIndexOrThrow("occasion"));
        e.reason = c.getString(c.getColumnIndexOrThrow("reason"));
        e.date = c.getString(c.getColumnIndexOrThrow("entry_date"));
        return e;
    }

    public List<Entry> entriesFor(long personId) {
        List<Entry> out = new ArrayList<>();
        Cursor c = getReadableDatabase().query("entries", null, "person_id=?",
                new String[]{String.valueOf(personId)}, null, null,
                "entry_date DESC, id DESC");
        while (c.moveToNext()) out.add(readEntry(c));
        c.close();
        return out;
    }
}
