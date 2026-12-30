package com.ahsanjavaid.lendenregister;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java sync decisions + register normalisation/hashing.
 * No Android or Firebase APIs, so this is unit-tested on a desktop JVM.
 *
 * Safety rule: data is never silently destroyed. Whenever both sides
 * changed (or we cannot prove which side changed), the decision is
 * CONFLICT and the user chooses.
 */
public final class SyncLogic {

    private SyncLogic() { }

    public enum Decision {
        IN_SYNC,    // both sides identical; nothing to do
        UPLOAD,     // phone register wins; write it to the cloud
        DOWNLOAD,   // cloud register wins; replace phone register with it
        CONFLICT    // both changed / unknown; ask the user
    }

    /**
     * @param localEmpty    phone register has no people
     * @param cloudExists   a cloud document exists for this account
     * @param cloudEmpty    cloud register has no people (only if cloudExists)
     * @param localHash     hash of the phone register (see {@link #hash})
     * @param cloudHash     hash of the cloud register, or null if none
     * @param lastSyncedHash hash both sides agreed on at last successful
     *                      sync on THIS install for THIS account, or null
     *                      if this install never synced this account
     *                      (fresh install / reinstall / first sign-in)
     */
    public static Decision decide(boolean localEmpty, boolean cloudExists,
                                  boolean cloudEmpty, String localHash,
                                  String cloudHash, String lastSyncedHash) {
        if (!cloudExists) {
            // Nothing saved online yet: this phone's register becomes the
            // saved one (even if empty, so the account is established).
            return Decision.UPLOAD;
        }
        if (localHash != null && localHash.equals(cloudHash)) {
            return Decision.IN_SYNC;
        }
        if (lastSyncedHash == null) {
            // First sync on this install (includes reinstall).
            if (localEmpty && !cloudEmpty) return Decision.DOWNLOAD; // reinstall case
            if (!localEmpty && cloudEmpty) return Decision.UPLOAD;
            if (localEmpty && cloudEmpty) return Decision.IN_SYNC;
            return Decision.CONFLICT; // both have different data: ask
        }
        boolean localChanged = !lastSyncedHash.equals(localHash);
        boolean cloudChanged = !lastSyncedHash.equals(cloudHash);
        if (localChanged && !cloudChanged) return Decision.UPLOAD;
        if (!localChanged && cloudChanged) return Decision.DOWNLOAD;
        if (!localChanged && !cloudChanged) return Decision.IN_SYNC;
        return Decision.CONFLICT; // both changed since last sync: ask
    }

    /**
     * Canonical form of a register for cloud storage and hashing:
     * people sorted by name, person ids reassigned 1..n in that order,
     * entries remapped and sorted, exportedAt cleared. Two registers
     * with the same people/entries therefore produce identical JSON
     * even if their local database ids differ (e.g. after a restore).
     */
    public static Backup.Data normalize(Backup.Data in) {
        Backup.Data out = new Backup.Data();
        out.exportedAt = "";
        List<Backup.PersonData> people = new ArrayList<>(in.people);
        people.sort(Comparator
                .comparing((Backup.PersonData p) -> p.name.toLowerCase())
                .thenComparing(p -> p.note)
                .thenComparingLong(p -> p.id));
        Map<Long, Long> idMap = new HashMap<>();
        long next = 1;
        for (Backup.PersonData p : people) {
            Backup.PersonData copy = new Backup.PersonData();
            copy.id = next;
            copy.name = p.name;
            copy.note = p.note;
            idMap.put(p.id, next);
            next++;
            out.people.add(copy);
        }
        List<Backup.EntryData> entries = new ArrayList<>();
        for (Backup.EntryData e : in.entries) {
            Long mapped = idMap.get(e.personId);
            if (mapped == null) continue; // cannot happen for validated data
            Backup.EntryData copy = new Backup.EntryData();
            copy.personId = mapped;
            copy.direction = e.direction;
            copy.amountPaise = e.amountPaise;
            copy.roti = e.roti;
            copy.tram = e.tram;
            copy.otherGift = e.otherGift;
            copy.occasion = e.occasion;
            copy.reason = e.reason;
            copy.date = e.date;
            entries.add(copy);
        }
        entries.sort(Comparator
                .comparingLong((Backup.EntryData e) -> e.personId)
                .thenComparing(e -> e.date)
                .thenComparing(e -> e.direction)
                .thenComparingLong(e -> e.amountPaise)
                .thenComparing(e -> e.occasion)
                .thenComparing(e -> e.reason)
                .thenComparing(e -> e.roti)
                .thenComparing(e -> e.tram)
                .thenComparing(e -> e.otherGift));
        out.entries.addAll(entries);
        return out;
    }

    /** SHA-256 hex of the canonical JSON for a register. */
    public static String hash(Backup.Data data) {
        String json = Backup.toJson(normalize(data));
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(json.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            // SHA-256 is guaranteed on Android/JVM; fall back to the JSON
            // itself as an equality token rather than crashing.
            return "json:" + json;
        }
    }

    public static boolean isEmpty(Backup.Data data) {
        return data == null || data.people.isEmpty();
    }
}
