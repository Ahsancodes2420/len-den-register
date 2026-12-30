package com.ahsanjavaid.lendenregister;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Backup file format: one human-readable JSON file holding the whole register.
 * Pure Java (no Android APIs) so the serialize/parse round-trip can be
 * unit-tested on a desktop JVM.
 *
 * <pre>
 * {
 *   "app": "len-den-register",
 *   "formatVersion": 1,
 *   "exportedAt": "2026-12-30",
 *   "people":  [ { "id": 1, "name": "...", "note": "..." } ],
 *   "entries": [ { "personId": 1, "direction": "received", "amountPaise": 50000,
 *                  "roti": "", "tram": "", "otherGift": "",
 *                  "occasion": "...", "reason": "...", "date": "2026-12-30" } ]
 * }
 * </pre>
 * Person ids are local to the backup file only; entries reference them.
 */
public final class Backup {

    public static final String APP_ID = "len-den-register";
    public static final int FORMAT_VERSION = 1;

    private Backup() { }

    public static class PersonData {
        public long id;
        public String name = "";
        public String note = "";
    }

    public static class EntryData {
        public long personId;
        public String direction = "received"; // "received" or "given"
        public long amountPaise;
        public String roti = "";
        public String tram = "";
        public String otherGift = "";
        public String occasion = "";
        public String reason = "";
        public String date = ""; // yyyy-MM-dd
    }

    public static class Data {
        public String exportedAt = "";
        public final List<PersonData> people = new ArrayList<>();
        public final List<EntryData> entries = new ArrayList<>();
    }

    /** Friendly, user-facing problem with a backup file. Nothing was changed. */
    public static class BackupException extends Exception {
        public BackupException(String message) { super(message); }
    }

    // ---------- writing ----------

    public static String toJson(Data data) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"app\": ").append(quote(APP_ID)).append(",\n");
        sb.append("  \"formatVersion\": ").append(FORMAT_VERSION).append(",\n");
        sb.append("  \"exportedAt\": ").append(quote(data.exportedAt)).append(",\n");
        sb.append("  \"people\": [");
        if (!data.people.isEmpty()) sb.append('\n');
        for (int i = 0; i < data.people.size(); i++) {
            PersonData p = data.people.get(i);
            sb.append("    { \"id\": ").append(p.id)
                    .append(", \"name\": ").append(quote(p.name))
                    .append(", \"note\": ").append(quote(p.note)).append(" }");
            sb.append(i + 1 < data.people.size() ? ",\n" : "\n");
        }
        sb.append(data.people.isEmpty() ? "],\n" : "  ],\n");
        sb.append("  \"entries\": [");
        if (!data.entries.isEmpty()) sb.append('\n');
        for (int i = 0; i < data.entries.size(); i++) {
            EntryData e = data.entries.get(i);
            sb.append("    {\n");
            sb.append("      \"personId\": ").append(e.personId).append(",\n");
            sb.append("      \"direction\": ").append(quote(e.direction)).append(",\n");
            sb.append("      \"amountPaise\": ").append(e.amountPaise).append(",\n");
            sb.append("      \"roti\": ").append(quote(e.roti)).append(",\n");
            sb.append("      \"tram\": ").append(quote(e.tram)).append(",\n");
            sb.append("      \"otherGift\": ").append(quote(e.otherGift)).append(",\n");
            sb.append("      \"occasion\": ").append(quote(e.occasion)).append(",\n");
            sb.append("      \"reason\": ").append(quote(e.reason)).append(",\n");
            sb.append("      \"date\": ").append(quote(e.date)).append("\n");
            sb.append("    }").append(i + 1 < data.entries.size() ? ",\n" : "\n");
        }
        sb.append(data.entries.isEmpty() ? "]\n" : "  ]\n");
        sb.append("}\n");
        return sb.toString();
    }

    private static String quote(String s) {
        if (s == null) s = "";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    // ---------- reading + validation ----------

    public static Data parse(String text) throws BackupException {
        if (text == null || text.trim().isEmpty()) {
            throw new BackupException("That file is empty, so there is nothing to restore.");
        }
        Object root;
        try {
            Parser parser = new Parser(text);
            root = parser.parseValue();
            parser.skipWhitespace();
            if (!parser.atEnd()) throw new IllegalArgumentException("trailing content");
        } catch (RuntimeException e) {
            throw new BackupException("That file could not be read as a Len-Den backup. "
                    + "Please choose the .json file saved by the Backup button.");
        }
        Map<String, Object> map = asObject(root, "This is not a Len-Den Register backup file.");

        Object app = map.get("app");
        if (!APP_ID.equals(app)) {
            throw new BackupException("This is not a Len-Den Register backup file.");
        }
        long version = asLong(map.get("formatVersion"), -1);
        if (version < 1) {
            throw new BackupException("This backup file is damaged (missing format version).");
        }
        if (version > FORMAT_VERSION) {
            throw new BackupException("This backup was made by a newer version of the app. "
                    + "Please update Len-Den Register first, then restore.");
        }

        Data data = new Data();
        data.exportedAt = asString(map.get("exportedAt"), "");

        List<Object> people = asArray(map.get("people"),
                "This backup file is damaged (people list missing).");
        Map<Long, Boolean> personIds = new LinkedHashMap<>();
        for (Object item : people) {
            Map<String, Object> pm = asObject(item, "This backup file is damaged (bad person).");
            PersonData p = new PersonData();
            p.id = asLong(pm.get("id"), -1);
            p.name = asString(pm.get("name"), "").trim();
            p.note = asString(pm.get("note"), "");
            if (p.id < 0 || p.name.isEmpty()) {
                throw new BackupException("This backup file is damaged (a person has no name).");
            }
            if (personIds.put(p.id, Boolean.TRUE) != null) {
                throw new BackupException("This backup file is damaged (duplicate person).");
            }
            data.people.add(p);
        }

        List<Object> entries = asArray(map.get("entries"),
                "This backup file is damaged (entries list missing).");
        for (Object item : entries) {
            Map<String, Object> em = asObject(item, "This backup file is damaged (bad entry).");
            EntryData e = new EntryData();
            e.personId = asLong(em.get("personId"), -1);
            e.direction = asString(em.get("direction"), "");
            e.amountPaise = asLong(em.get("amountPaise"), -1);
            e.roti = asString(em.get("roti"), "");
            e.tram = asString(em.get("tram"), "");
            e.otherGift = asString(em.get("otherGift"), "");
            e.occasion = asString(em.get("occasion"), "");
            e.reason = asString(em.get("reason"), "");
            e.date = asString(em.get("date"), "");
            if (!personIds.containsKey(e.personId)) {
                throw new BackupException(
                        "This backup file is damaged (an entry points to a missing person).");
            }
            if (!"received".equals(e.direction) && !"given".equals(e.direction)) {
                throw new BackupException("This backup file is damaged (bad entry direction).");
            }
            if (e.amountPaise < 0) {
                throw new BackupException("This backup file is damaged (bad money amount).");
            }
            if (!isValidDate(e.date)) {
                throw new BackupException("This backup file is damaged (bad entry date).");
            }
            data.entries.add(e);
        }
        return data;
    }

    private static boolean isValidDate(String s) {
        if (s == null || s.length() != 10 || s.charAt(4) != '-' || s.charAt(7) != '-') {
            return false;
        }
        try {
            int year = Integer.parseInt(s.substring(0, 4));
            int month = Integer.parseInt(s.substring(5, 7));
            int day = Integer.parseInt(s.substring(8, 10));
            return year >= 1900 && year <= 2200
                    && month >= 1 && month <= 12 && day >= 1 && day <= 31;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asObject(Object o, String error) throws BackupException {
        if (!(o instanceof Map)) throw new BackupException(error);
        return (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> asArray(Object o, String error) throws BackupException {
        if (!(o instanceof List)) throw new BackupException(error);
        return (List<Object>) o;
    }

    private static String asString(Object o, String fallback) {
        return o instanceof String ? (String) o : fallback;
    }

    private static long asLong(Object o, long fallback) {
        if (o instanceof Number) {
            double d = ((Number) o).doubleValue();
            if (d == Math.floor(d) && !Double.isInfinite(d)) return (long) d;
        }
        return fallback;
    }

    /** Minimal JSON parser: objects, arrays, strings, numbers, true/false/null. */
    private static final class Parser {
        private final String text;
        private int pos;

        Parser(String text) { this.text = text; }

        boolean atEnd() { return pos >= text.length(); }

        void skipWhitespace() {
            while (pos < text.length()) {
                char c = text.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') pos++;
                else break;
            }
        }

        Object parseValue() {
            skipWhitespace();
            if (atEnd()) throw new IllegalArgumentException("unexpected end");
            char c = text.charAt(pos);
            switch (c) {
                case '{': return parseObject();
                case '[': return parseArray();
                case '"': return parseString();
                case 't': expect("true"); return Boolean.TRUE;
                case 'f': expect("false"); return Boolean.FALSE;
                case 'n': expect("null"); return null;
                default: return parseNumber();
            }
        }

        private Map<String, Object> parseObject() {
            Map<String, Object> map = new LinkedHashMap<>();
            pos++; // {
            skipWhitespace();
            if (!atEnd() && text.charAt(pos) == '}') { pos++; return map; }
            while (true) {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                if (atEnd() || text.charAt(pos) != ':') {
                    throw new IllegalArgumentException("expected :");
                }
                pos++;
                map.put(key, parseValue());
                skipWhitespace();
                if (atEnd()) throw new IllegalArgumentException("unterminated object");
                char c = text.charAt(pos++);
                if (c == '}') return map;
                if (c != ',') throw new IllegalArgumentException("expected , or }");
            }
        }

        private List<Object> parseArray() {
            List<Object> list = new ArrayList<>();
            pos++; // [
            skipWhitespace();
            if (!atEnd() && text.charAt(pos) == ']') { pos++; return list; }
            while (true) {
                list.add(parseValue());
                skipWhitespace();
                if (atEnd()) throw new IllegalArgumentException("unterminated array");
                char c = text.charAt(pos++);
                if (c == ']') return list;
                if (c != ',') throw new IllegalArgumentException("expected , or ]");
            }
        }

        private String parseString() {
            if (atEnd() || text.charAt(pos) != '"') {
                throw new IllegalArgumentException("expected string");
            }
            pos++;
            StringBuilder sb = new StringBuilder();
            while (true) {
                if (atEnd()) throw new IllegalArgumentException("unterminated string");
                char c = text.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (atEnd()) throw new IllegalArgumentException("bad escape");
                    char e = text.charAt(pos++);
                    switch (e) {
                        case '"': sb.append('"'); break;
                        case '\\': sb.append('\\'); break;
                        case '/': sb.append('/'); break;
                        case 'b': sb.append('\b'); break;
                        case 'f': sb.append('\f'); break;
                        case 'n': sb.append('\n'); break;
                        case 'r': sb.append('\r'); break;
                        case 't': sb.append('\t'); break;
                        case 'u':
                            if (pos + 4 > text.length()) {
                                throw new IllegalArgumentException("bad unicode escape");
                            }
                            sb.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                            pos += 4;
                            break;
                        default: throw new IllegalArgumentException("bad escape");
                    }
                } else {
                    sb.append(c);
                }
            }
        }

        private Number parseNumber() {
            int start = pos;
            while (pos < text.length()
                    && "-+0123456789.eE".indexOf(text.charAt(pos)) >= 0) pos++;
            if (start == pos) throw new IllegalArgumentException("bad value");
            return Double.parseDouble(text.substring(start, pos));
        }

        private void expect(String literal) {
            if (!text.startsWith(literal, pos)) {
                throw new IllegalArgumentException("expected " + literal);
            }
            pos += literal.length();
        }
    }
}
