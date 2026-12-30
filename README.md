<div align="center">

# 📒 Len-Den Register

### Kashmiri Mubarak hisaab, person by person

**Founder · Ahsan Javaid**

![Android](https://img.shields.io/badge/Android-7.0%2B-0B3D2E?style=for-the-badge&logo=android&logoColor=white)
![Java](https://img.shields.io/badge/Java-0B3D2E?style=for-the-badge&logo=openjdk&logoColor=white)
![Google login](https://img.shields.io/badge/Google-login%20%26%20cloud%20sync-C9A227?style=for-the-badge&logo=google&logoColor=white)
![Offline](https://img.shields.io/badge/Works-offline-C9A227?style=for-the-badge)

**[⬇️ Download Len-Den-Register.apk](https://github.com/Ahsancodes2420/len-den-register/releases/latest/download/Len-Den-Register.apk)**

</div>

---

A Kashmiri len-den register Android app by **Ahsan Javaid Ganaie** —
FYIMP Data Science & AI, University of Kashmir.

In Kashmir, when someone passes an exam, marries, or has a khushi,
people come with Mubarak money, roti and tram. This app keeps that
hisaab person by person, so you always know who gave what, on which
occasion, and how much to return when their occasion comes.

The app logo is deep emerald and gold: an ornate Kashmiri traam arc
over an open register book, with a chinar leaf and a rupee coin.

## Download

**[Download Len-Den-Register.apk](https://github.com/Ahsancodes2420/len-den-register/releases/latest/download/Len-Den-Register.apk)**

Install it on an Android phone (7.0 or above). Android will ask to
allow "install unknown apps" once — allow it, then install.
Everyone who installs it gets their own empty register on their own
phone.

## Google login & cloud sync (v2.0)

- **Sign in with Google** from the Backup, restore & PDF page
  (**Account & cloud** card) and your register is saved online in
  your own Google-linked account.
- **Delete the app, reinstall, log in again — your data comes back.**
- Entries work fully offline and sync when internet returns.
- If the phone register and the saved online register both changed,
  the app asks which one to keep — it never silently deletes data.
- Signing out keeps the register on the phone and stops syncing.

### Privacy

Your register is stored in Firebase (Google Cloud) under your own
account, in one document `users/{your-user-id}`. Firestore security
rules allow only you to read or write your own document:

```
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    match /users/{userId} {
      allow read, write: if request.auth != null
                         && request.auth.uid == userId;
    }
  }
}
```

Without signing in, everything stays only on your phone, exactly as
before. The app now uses the Internet permission for login and sync.

## Features

- Clean people-only front page: overall hisaab (Mubarak received,
  you gave, still to return), search, add person, people list, and a
  small cloud status line. Account, backup, restore and PDF live on
  their own second page, reached with the **Backup, restore & PDF**
  button
- Each person's profile records entries with columns:
  **Date | Occasion | Money | Roti | Tram | Other gift | Reason**
- Direction: they gave me / I gave them; zero-money roti/tram-only
  entries allowed
- Still-to-return balance per person, "Barabar" when settled
- Search people, edit/delete entries, delete person with confirmation
- **Google login + cloud sync** — register saved online, restored
  after reinstall by logging in again
- **Backup & restore file** — save your whole register as one
  `len-den-backup-YYYY-MM-DD.json` file (Files, Google Drive,
  WhatsApp…) and restore it on a new phone. Restore checks the file
  first and asks before replacing your current register
- **PDF download** — from the Backup, restore & PDF page, choose
  **Download whole register PDF** or tap one person's name for their
  PDF only (also available inside each person's profile),
  as `len-den-register-YYYY-MM-DD.pdf` / `len-den-<person>-YYYY-MM-DD.pdf`.
  Emerald-and-gold formatted pages with per-person totals and the
  Date | Occasion | Money | Roti | Tram | Other gift | Reason table
  (+ received / − given)
- Data saved locally on the phone (SQLite), starts completely empty
- About card on the second page — **Founded by Ahsan Javaid**

## Version

2.0 (versionCode 5) — Google login with cloud sync (data comes back
after reinstall) and a new emerald-and-gold logo. (1.3 added a small
founder credit; 1.2 moved backup,
restore and PDF to their own page; 1.1 added backup/restore and PDF.)

## Build

Native Java with Gradle (Android Gradle Plugin + Firebase).
Needs JDK 17 and Android SDK platform 34 / build-tools 34.0.0.
`build.sh` downloads a pinned Gradle distribution if needed, decodes
the stable signing key (`signing.keystore.b64`) and the logo PNGs
(`logo-base64/*.b64`), then runs `assembleRelease` and copies the APK
to `Len-Den-Register.apk`:

```bash
bash build.sh
```

The signing key in this repo is a debug-grade key so every published
APK has the same signature and updates install over old versions.
It is not a private release key; a proper release key kept in GitHub
secrets is the step before any Play Store release.

Every push to `main` also builds the APK on GitHub Actions and
publishes it to the `v1.0` release.
