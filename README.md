<div align="center">

<img src="docs/screenshots/banner.jpg" alt="Period Timer — Offline-First School Timetable, Live Bell Countdown & Syllabus Sync for Teachers" width="100%" />

<br /><br />

# Period Timer

**An offline-first native Android timetable, live bell countdown, and classroom companion built specifically for teachers.**

[![GitHub Release](https://img.shields.io/github/v/release/andysavegames/Periods-Tracker?style=for-the-badge&logo=github&color=F5C518&labelColor=12263A)](https://github.com/andysavegames/Periods-Tracker/releases/latest)
[![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026–36)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://developer.android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Gradle](https://img.shields.io/badge/Gradle-9.3.1%20%7C%20AGP%209.1.1-02303A?style=for-the-badge&logo=gradle&logoColor=white)](https://gradle.org)
[![Offline First](https://img.shields.io/badge/Core%20App-100%25%20Offline--First-0F3D3A?style=for-the-badge)](#permissions--privacy)

[Features](#-key-features) • [Screenshots](#-screenshots) • [Architecture](#-architecture--project-structure) • [Download APK](#-download--install) • [Build & Test](#-building--testing-locally) • [Permissions](#-permissions--privacy)

</div>

---

## Overview

**Period Timer** keeps teachers effortlessly on schedule throughout the school day — from morning assembly through the final bell. Designed around a high-contrast **Deep School Navy & Bus Yellow** Material 3 palette, it combines an accurate second-by-second live countdown, lock-screen visibility, spoken classroom bell alerts, offline photo OCR timetable scanning, parallel-section syllabus tracking, and reliable modular backups in one lightweight native app.

---

## 📱 Screenshots

<div align="center">

| Live Now & Lab Status | Bell Schedule Editor | Syllabus & Section Sync | Settings, Chimes & Voice |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/now-live.jpg" alt="Live Now Screen with Countdown and Computer Lab Status" width="210" /> | <img src="docs/screenshots/bell-editor.jpg" alt="Bell Time Editor with Instant Presets and Auto-Chain" width="210" /> | <img src="docs/screenshots/syllabus-sync.jpg" alt="Syllabus and Parallel Section Sync Tracker" width="210" /> | <img src="docs/screenshots/settings-alerts.jpg" alt="Collapsible Settings with Custom Chimes and Spoken Announcements" width="210" /> |
| Active class countdown, quick bell switcher, Up Next & live Computer Lab free indicator | Instant presets (*Default* & *Winter*), offline photo scan, bulk time shift & auto-chaining | Compare chapters across parallel sections (e.g., `5A` vs `5B`) with lag alerts | Grouped dropdown accordion with built-in chimes, phone tones & offline TTS voice |

</div>

---

## ✨ Key Features

### ⏱️ Live Now Dashboard & Instant Bell Switcher
- **Automatic School-Day State Engine:** Automatically detects *Holidays / No School*, *Before School*, *Active Class* (subject, bus-yellow class chip, tabular countdown, progress bar, and latest topic), *Free Period*, *Assembly / Recess / Reading*, *Between-Slot Gaps*, and *School Over* with next school day lookahead.
- **Up Next & Next-Class Lookahead:** Always displays both the immediately upcoming slot (such as Recess or Free period) and the next actual class to attend.
- **One-Tap Bell Schedule Switcher:** Switch between *Default*, *Winter (9:40 AM)*, *Exam Day*, or any custom preset directly from the **Now** screen — changes apply immediately across the countdown, widgets, and alarms.

### 🔒 Three-Layer Lock Screen & Desk Mode Access
1. **Live Lock-Screen Notification (`VISIBILITY_PUBLIC`):** Works on every Android phone with a ticking countdown chronometer, current class, up next, and quick actions (**Desk View**, **Note / Topic**, **Mute today**).
2. **Home & Lock Screen Widgets (`2×1` & `4×2`):** Declared with `home_screen|keyguard` for instant placement on home screens and supported Android 15/16+ / OEM lock screens (e.g., Samsung Good Lock / LockStar).
3. **Full-Screen Desk Mode:** Keep-awake, high-contrast tabular countdown designed to sit on a teacher's desk — optionally accessible read-only over the lock screen without unlocking.

### 🗓️ Monthly Calendar View & Flexible Day / Week Editing
- **Expandable Monthly Calendar (Day Tab):** View an entire month at a glance with color-coded indicator dots for **Holidays / No-School days**, **Custom Bell Override dates**, and **Edited / Noted days**. Tap any date to jump straight to its full schedule.
- **One-Day Overrides vs. Permanent Edits:** Swap periods, mark substitutions, or add one-day reminders without corrupting your base weekly timetable. Weekly cell edits safely default to *"This day only"* to prevent accidental permanent overwrites.
- **Holiday Ranges:** Define inclusive multi-day holiday ranges (e.g., Winter Break) that automatically mark no-school days and silence background bell alarms.

### 📘 Class Notes & Syllabus / Chapter Sync Tracker
- **Structured Class Notes:** Organized cleanly by **Grade → Section → Subject** with search, hide/restore filters, crash-safe **auto-saved drafts**, bulk multi-select delete, and offline export/sharing as **PDF, TXT, or ZIP**.
- **Syllabus / Chapter Sync Tracker:** Switch to **Syllabus Sync** inside the **Notes** tab to auto-discover parallel sections from your timetable (e.g., `Class 5 • COMPUTER → 5A, 5B`), add chapters individually or in bulk, tap section chips to mark completion, and spot lagging sections immediately (`5B behind by 1 chapter` + catch-up hints).

### 🔔 Spoken Bell Announcements, Custom Chimes & Exact Alarms
- **Offline Spoken Announcements:** Built-in Android `TextToSpeech` announces period changes and pre-end warnings aloud (converting Roman numerals like *Period IV* to natural speech *"Period 4"*).
- **Custom Bell Chimes:** Choose from **System beep**, synthesized harmonic **School bell**, **Soft chime**, **Double tone**, or pick any notification tone from your device via the zero-permission Android Ringtone Picker — with live **Test chime** and **Test voice** buttons in Settings.
- **Reliable Background Scheduling:** Rolling 7-day `AlarmManager` exact alarms (`SCHEDULE_EXACT_ALARM` with graceful inexact fallback), boot/time/timezone recovery receivers, and a daily `WorkManager` safety net.

### 📷 Offline Photo OCR, Spreadsheet Import & Computer Lab Checker
- **On-Device OCR Scanning (100% Offline):** Scan printed bell timing notices or Mon–Sat timetables (upright or rotated) using bundled ML Kit Text Recognition, review and edit in an interactive grid, or paste plain text directly.
- **Bell Editor Power Tools:** Toggle **Auto-chain following slots** to ripple duration edits downstream automatically, or use **Shift** to offset an entire schedule in seconds.
- **Zero-Permission `.xlsx` & `.csv` Importer:** Import timetables, bells, and teacher names using Android's Storage Access Framework.
- **Computer Lab Free Checker:** Optionally compare your Class 3–5 periods against another teacher's timetable (*Free period only* or *Free or non-Computer* rules) for live lab availability on the **Now** tab and a weekly summary.

### 🗂️ Modular Backups, Auto-Backup & In-App Update Checker
- **Selective ZIP & JSON Backups:** Export chosen categories (*Bell Timings*, *Timetable*, *Notes & Syllabus*, *Holidays & Settings*) into a single `.zip` archive and selectively import with **Merge** or **Replace** for notes.
- **Scheduled Auto-Backup:** Run automatic **Daily**, **Weekly**, or **Monthly** snapshots via `WorkManager` with retention pruning and optional SAF folder mirroring.
- **In-App Update Checker (GitHub Releases):** Check for newer APK builds directly from **Settings → App Updates**, preview release notes, and download new releases via your browser — no silent installs or invasive permissions.

---

## 🏗️ Architecture & Project Structure

Period Timer follows **MVVM + Clean Domain Separation** with unidirectional `StateFlow` UI updates and pure-Kotlin domain engines verified by JVM unit tests:

```text
app/src/main/java/com/example/
├── MainActivity.kt               # Edge-to-edge Compose shell, adaptive NavBar/NavRail, SAF/Picker launchers
├── DeskModeActivity.kt           # Full-screen keep-awake Desk Mode over lock screen
├── model/
│   └── PeriodTimerModels.kt      # AppData, BellSlot, HolidayRange, TopicEntry, SyllabusSubjectTrack
├── domain/
│   ├── ScheduleEngine.kt         # Pure live phase evaluator, day resolver & 7-day alarm planner
│   ├── MonthlyCalendarBuilder.kt # Annotated month grid generator (holidays, bell overrides, edits)
│   ├── SyllabusSyncEngine.kt     # Timetable section discovery, sync lag analyzer & CRUD mutations
│   ├── ComputerLabComparator.kt  # Live & weekly lab availability comparison engine
│   ├── BellNoticeParser.kt       # Offline OCR & text parser for bell schedules + auto-chaining/shifting
│   ├── TimetableGridParser.kt    # Offline OCR & text parser for 6×8 Mon–Sat timetables
│   ├── SpreadsheetImporter.kt    # Native lightweight .xlsx (ZIP/XML) & .csv importer
│   ├── ModularBackupArchiver.kt  # Selective .zip / legacy .json backup exporter & importer
│   ├── NotesHierarchyBuilder.kt  # Grade → Section → Subject grouping, filtering & PDF/TXT/ZIP export
│   └── GitHubUpdateChecker.kt    # On-demand GitHub Releases API version comparator (Moshi)
├── data/
│   ├── TimetableRepository.kt    # Preferences DataStore JSON persistence & data migrations
│   ├── NotesDraftStore.kt        # Crash-safe auto-saved note & period-sheet drafts
│   └── AutoBackupManager.kt      # WorkManager periodic backup scheduler & SAF folder mirroring
├── alerts/
│   ├── AlertScheduler.kt         # Rolling 7-day exact AlarmManager + ongoing lock-screen sync
│   ├── AlertReceivers.kt         # Alarm, boot, time-change & notification action receivers
│   ├── BellAudioAnnouncer.kt     # AudioTrack harmonic bell synthesizer & Android TextToSpeech
│   └── NotificationHelper.kt     # Live chronometer lock-screen notification & alert channels
├── widget/
│   ├── PeriodWidgetSmallProvider.kt   # 2×1 Home & Lock Screen widget
│   └── PeriodWidgetMediumProvider.kt  # 4×2 Home & Lock Screen widget
└── ui/
    ├── PeriodTimerViewModel.kt   # Central state holder & 1-second clock-aligned live ticker
    ├── screens/                  # NowScreen, DayScreen, WeekScreen, NotesScreen, SettingsScreen
    ├── components/               # MonthlyCalendarCard, SyllabusSyncView, BellScheduleEditorCard, etc.
    └── theme/                    # Deep School Navy & Bus Yellow Material 3 light/dark themes
```

---

## 🛠️ Tech Stack & Toolchain

| Component | Technology / Version |
| :--- | :--- |
| **Language** | Kotlin `2.4.21` |
| **UI Framework** | Jetpack Compose (BOM `2024.09.00`) + Material 3 |
| **Android SDK** | `minSdk 26` (Android 8.0) • `targetSdk / compileSdk 36` |
| **Build System** | Gradle `9.3.1` • Android Gradle Plugin `9.1.1` • JDK `21` (Temurin) |
| **Persistence** | Jetpack DataStore Preferences + Moshi `1.15.2` |
| **Background Tasks** | Android `AlarmManager` + Jetpack `WorkManager` `2.10.0` |
| **On-Device OCR** | Google ML Kit Text Recognition `16.0.1` (100% offline) |
| **Audio & Voice** | Android `AudioTrack` (synthesized chimes), `RingtoneManager`, `TextToSpeech` |
| **Testing** | JUnit 4 + Kotlin Coroutines Test (`PeriodTimerAcceptanceTest` — 21 test suites) |

---

## 📥 Download & Install

### Option 1: Install from GitHub Releases (Recommended)
1. Open the **[Latest GitHub Release](https://github.com/andysavegames/Periods-Tracker/releases/latest)** and download **`PeriodTimer-v1.0.N.apk`** (or check directly inside the app under **Settings → App Updates**).
2. Tap the downloaded APK on your Android phone to install *(enable "Install unknown apps" for your browser or Files app if prompted)*.
3. On first launch, allow **Notifications** and **Alarms & reminders** so bell alerts and the live lock-screen countdown work reliably even when the app is closed.
4. **Seamless Upgrades:** Every release built by GitHub Actions is automatically signed with a persistent signing keystore and an incrementing `versionCode`, so future APK updates install directly over older versions **without uninstalling** or losing your timetable and notes.

### Option 2: Automated CI/CD Builds (GitHub Actions)
The included workflow (`.github/workflows/build-apk.yml`) triggers automatically on every push to `main` (and via manual **Run workflow** dispatch):
- Restores or initializes a persistent CI signing keystore automatically so package signatures stay identical across releases.
- Auto-increments `versionCode` (`github.run_number`) and `versionName` (`1.0.<run_number>`).
- Builds **`PeriodTimer-v1.0.N.apk`**, uploads it as a workflow artifact, publishes a versioned **GitHub Release** (`v1.0.N`), and automatically updates root **`version.json`** (`[skip ci]`) so the in-app updater detects new builds immediately without hitting GitHub API rate limits.

---

## 💻 Building & Testing Locally

### Prerequisites
- **JDK 21** (Temurin recommended)
- **Android SDK 36** (`ANDROID_SDK_ROOT` configured)
- **Gradle 9.3.1** (or Android Studio Meerkat / Narwhal+)

### Commands
```bash
# Build debug APK
gradle assembleDebug

# Build with explicit version code & name
gradle assembleDebug -PappVersionCode=10 -PappVersionName=1.0.10

# Run full offline domain & acceptance test suite
gradle :app:testDebugUnitTest --tests com.example.PeriodTimerAcceptanceTest
```

The generated APK is output to `app/build/outputs/apk/debug/app-debug.apk`.

---

## 🔐 Permissions & Privacy

Period Timer is designed with **privacy and least-privilege access** in mind — your timetable, class notes, syllabus progress, and photos never leave your device:

| Permission / API | Purpose |
| :--- | :--- |
| `POST_NOTIFICATIONS` *(runtime)* | Delivers period start/pre-end bell alerts and the live lock-screen countdown notification. |
| `SCHEDULE_EXACT_ALARM` *(optional)* | Fires bell alerts on the exact minute; gracefully falls back to inexact alarms if denied. |
| `RECEIVE_BOOT_COMPLETED` | Automatically reschedules upcoming bell alarms and widgets after a device reboot. |
| `VIBRATE` | Provides haptic bell alerts (including vibrate-only mode). |
| `INTERNET` *(updates only)* | Used **exclusively** to check `version.json` on `raw.githubusercontent.com` (with GitHub Releases API fallback) and download the release APK in-app with a live progress bar. Can be turned off anytime; zero analytics, telemetry, or ads. |
| `REQUEST_INSTALL_PACKAGES` *(sideload updates)* | Lets Period Timer hand off a newly downloaded update APK directly to Android's native Package Installer after your confirmation, without opening a file manager. |
| **Zero-Permission System Pickers** | Uses Android Photo Picker (`PickVisualMedia`), Storage Access Framework (`OpenDocument` / `CreateDocument` / `OpenDocumentTree`), and System Ringtone Picker — **no broad storage or media permissions required**. |

---

<div align="center">

Built with ❤️ for teachers by **Badrinath Choudhary**

</div>
