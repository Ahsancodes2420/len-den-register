<div align="center">

# 📒 Len-Den Register

### Kashmiri Mubarak hisaab, person by person

![Android](https://img.shields.io/badge/Android-7.0%2B-0B3D2E?style=for-the-badge&logo=android&logoColor=white)
![Java](https://img.shields.io/badge/Java-0B3D2E?style=for-the-badge&logo=openjdk&logoColor=white)
![Offline](https://img.shields.io/badge/Works-offline-C9A227?style=for-the-badge)
![No account](https://img.shields.io/badge/No-account%20needed-C9A227?style=for-the-badge)

**[⬇️ Download Len-Den-Register.apk](https://github.com/Ahsancodes2420/len-den-register/releases/latest/download/Len-Den-Register.apk)**

</div>

---

A Kashmiri len-den register Android app by **Ahsan Javaid Ganaie** —
FYIMP Data Science & AI, University of Kashmir.

In Kashmir, when someone passes an exam, marries, or has a khushi,
people come with Mubarak money, roti and tram. This app keeps that
hisaab person by person, so you always know who gave what, and how
much to return when their occasion comes.

## Download

**[Download Len-Den-Register.apk](https://github.com/Ahsancodes2420/len-den-register/releases/latest/download/Len-Den-Register.apk)**

Install it on an Android phone (7.0 or above). Android will ask to
allow "install unknown apps" once — allow it, then install.
Everyone who installs it gets their own empty register on their own
phone. No account, no internet, no permissions.

## Features

- People-only home screen with overall hisaab: Mubarak received,
  you gave, still to return
- Each person's profile records entries with columns:
  **Date | Occasion | Money | Roti | Tram | Other gift | Reason**
- Direction: they gave me / I gave them; zero-money roti/tram-only
  entries allowed
- Still-to-return balance per person, "Barabar" when settled
- Search people, edit/delete entries, delete person with confirmation
- Data saved locally on the phone (SQLite), starts completely empty

## Build

Native Java, no Gradle — compiled with `javac` + `d8` + `aapt2`.
Needs JDK 17 and Android SDK platform 34 / build-tools 34.0.0:

```bash
bash build.sh
```

Every push to `main` also builds the APK on GitHub Actions and
publishes it to the `v1.0` release.
