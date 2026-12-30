package com.ahsanjavaid.lendenregister;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;

import java.util.HashMap;
import java.util.Map;

/**
 * Google-account cloud sync.
 *
 * The whole register is stored as ONE Firestore document:
 *   users/{uid} = { registerJson, registerHash, peopleCount, entriesCount,
 *                   updatedAtMillis, updatedAt (server), device, appVersion }
 * registerJson is exactly the Backup.java JSON format (normalised), so
 * cloud restore and file restore share one format and one code path.
 *
 * Local SQLite stays the source for the UI and works fully offline.
 * Sync rules are in SyncLogic.decide(); conflicts are reported to the
 * listener so the user chooses — data is never silently overwritten.
 */
public class CloudSync {

    public enum Status {
        SIGNED_OUT, SAVED_ONLINE, SAVING, OFFLINE, ERROR, CONFLICT
    }

    public interface Listener {
        /** Sync state changed; refresh any account UI. */
        void onStatus(Status status, String detail);
        /** Cloud register was downloaded and applied locally; refresh UI. */
        void onDownloaded(int people, int entries);
        /** Both sides changed; user must choose. Call resolveConflict(). */
        void onConflict(Backup.Data cloudData, long cloudUpdatedAtMillis);
    }

    /** Supplies the current local register and applies a downloaded one. */
    public interface LocalStore {
        Backup.Data currentData();
        void applyData(Backup.Data data);
    }

    private static final String PREFS = "cloud_sync";
    private static final long UPLOAD_DEBOUNCE_MS = 2000;

    private final Context context;
    private final LocalStore store;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable pendingUpload = this::uploadNow;

    private Status status = Status.SIGNED_OUT;
    private String statusDetail = "";
    private boolean syncing = false;
    private boolean conflictPending = false;
    private Backup.Data conflictCloudData;
    private long conflictCloudUpdatedAt;

    public CloudSync(Context context, LocalStore store, Listener listener) {
        this.context = context.getApplicationContext();
        this.store = store;
        this.listener = listener;
        if (currentUser() != null) {
            setStatus(Status.SAVED_ONLINE, "");
        }
    }

    public FirebaseUser currentUser() {
        try {
            return FirebaseAuth.getInstance().getCurrentUser();
        } catch (Exception e) {
            return null;
        }
    }

    public Status status() { return status; }
    public String statusDetail() { return statusDetail; }

    private void setStatus(Status s, String detail) {
        status = s;
        statusDetail = detail == null ? "" : detail;
        listener.onStatus(s, statusDetail);
    }

    private SharedPreferences prefs() {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private String lastSyncedHash(String uid) {
        return prefs().getString("hash_" + uid, null);
    }

    private void rememberSynced(String uid, String hash) {
        prefs().edit().putString("hash_" + uid, hash).apply();
    }

    private DocumentReference doc(String uid) {
        return FirebaseFirestore.getInstance().collection("users").document(uid);
    }

    /** Call on app start and right after sign-in. */
    public void syncNow() {
        FirebaseUser user = currentUser();
        if (user == null) {
            setStatus(Status.SIGNED_OUT, "");
            return;
        }
        if (syncing || conflictPending) return;
        syncing = true;
        setStatus(Status.SAVING, "Checking your saved register…");
        final String uid = user.getUid();
        doc(uid).get(Source.SERVER)
                .addOnSuccessListener(snapshot -> {
                    syncing = false;
                    handleCloudSnapshot(uid, snapshot);
                })
                .addOnFailureListener(e -> {
                    syncing = false;
                    // Offline or rules not set up yet. Local data is safe;
                    // Firestore will retry queued writes when back online.
                    setStatus(Status.OFFLINE,
                            "Offline or cloud not ready — will sync when possible");
                });
    }

    private void handleCloudSnapshot(String uid, DocumentSnapshot snapshot) {
        Backup.Data local = store.currentData();
        String localHash = SyncLogic.hash(local);
        boolean cloudExists = snapshot != null && snapshot.exists()
                && snapshot.getString("registerJson") != null;

        Backup.Data cloud = null;
        String cloudHash = null;
        long cloudUpdatedAt = 0;
        if (cloudExists) {
            try {
                cloud = Backup.parse(snapshot.getString("registerJson"));
                cloudHash = SyncLogic.hash(cloud);
                Long updated = snapshot.getLong("updatedAtMillis");
                cloudUpdatedAt = updated == null ? 0 : updated;
            } catch (Exception e) {
                setStatus(Status.ERROR,
                        "Saved online register could not be read. Nothing was changed.");
                return;
            }
        }

        SyncLogic.Decision decision = SyncLogic.decide(
                SyncLogic.isEmpty(local), cloudExists,
                cloud == null || SyncLogic.isEmpty(cloud),
                localHash, cloudHash, lastSyncedHash(uid));

        switch (decision) {
            case IN_SYNC:
                rememberSynced(uid, localHash);
                setStatus(Status.SAVED_ONLINE, "");
                break;
            case UPLOAD:
                uploadNow();
                break;
            case DOWNLOAD:
                applyDownload(uid, cloud, cloudHash);
                break;
            case CONFLICT:
                conflictPending = true;
                conflictCloudData = cloud;
                conflictCloudUpdatedAt = cloudUpdatedAt;
                setStatus(Status.CONFLICT, "Both registers changed");
                listener.onConflict(cloud, cloudUpdatedAt);
                break;
        }
    }

    private void applyDownload(String uid, Backup.Data cloud, String cloudHash) {
        try {
            store.applyData(cloud);
            rememberSynced(uid, cloudHash);
            setStatus(Status.SAVED_ONLINE, "");
            listener.onDownloaded(cloud.people.size(), cloud.entries.size());
        } catch (Exception e) {
            setStatus(Status.ERROR,
                    "Downloaded register could not be applied. Nothing was changed.");
        }
    }

    /** User chose in the conflict dialog. keepPhone=true uploads local. */
    public void resolveConflict(boolean keepPhone) {
        FirebaseUser user = currentUser();
        Backup.Data cloud = conflictCloudData;
        conflictPending = false;
        conflictCloudData = null;
        if (user == null) {
            setStatus(Status.SIGNED_OUT, "");
            return;
        }
        if (keepPhone) {
            uploadNow();
        } else if (cloud != null) {
            applyDownload(user.getUid(), cloud, SyncLogic.hash(cloud));
        }
    }

    /** Call after every local data change; uploads are debounced. */
    public void onLocalChanged() {
        if (currentUser() == null || conflictPending) return;
        setStatus(Status.SAVING, "Saving online…");
        handler.removeCallbacks(pendingUpload);
        handler.postDelayed(pendingUpload, UPLOAD_DEBOUNCE_MS);
    }

    private void uploadNow() {
        FirebaseUser user = currentUser();
        if (user == null) {
            setStatus(Status.SIGNED_OUT, "");
            return;
        }
        if (conflictPending) return;
        final String uid = user.getUid();
        Backup.Data normalized = SyncLogic.normalize(store.currentData());
        final String hash = SyncLogic.hash(normalized);
        Map<String, Object> doc = new HashMap<>();
        doc.put("registerJson", Backup.toJson(normalized));
        doc.put("registerHash", hash);
        doc.put("peopleCount", normalized.people.size());
        doc.put("entriesCount", normalized.entries.size());
        doc.put("updatedAtMillis", System.currentTimeMillis());
        doc.put("updatedAt", FieldValue.serverTimestamp());
        doc.put("device", Build.MANUFACTURER + " " + Build.MODEL);
        doc.put("appVersion", "2.0");
        setStatus(Status.SAVING, "Saving online…");
        doc(uid).set(doc)
                .addOnSuccessListener(unused -> {
                    rememberSynced(uid, hash);
                    setStatus(Status.SAVED_ONLINE, "");
                })
                .addOnFailureListener(e -> setStatus(Status.OFFLINE,
                        "Offline, will sync when internet returns"));
    }

    /** User cancelled the conflict choice; ask again on next sync. */
    public void dismissConflict() {
        conflictPending = false;
        conflictCloudData = null;
        setStatus(Status.CONFLICT, "Two registers found — tap Sync now to choose");
    }

    /** Sign out of Firebase. Local register stays on the phone. */
    public void signOutFirebase() {
        handler.removeCallbacks(pendingUpload);
        conflictPending = false;
        conflictCloudData = null;
        try {
            FirebaseAuth.getInstance().signOut();
        } catch (Exception ignored) { }
        setStatus(Status.SIGNED_OUT, "");
    }
}
