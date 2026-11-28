# Period Timer (Android)

An offline-first native Android timetable and live period countdown app for teachers, built with **Kotlin**, **Jetpack Compose**, and **Material 3**.

## Build Toolchain Versions
- **Gradle:** 9.3.1
- **Android Gradle Plugin (AGP):** 9.1.1
- **Kotlin:** 2.4.21
- **JDK:** 21 (Temurin)
- **minSdk:** 26 (Android 8.0+) • **targetSdk / compileSdk:** 36

## Features
- **Live Now Screen:** Automatic evaluation of holidays, pre-school countdown, active class (subject + yellow class chip + countdown + progress bar), free period, recess, assembly, reading time, gaps, and school over, plus **Up next** and next-class lookahead.
- **Three-Layer Lock Screen Access:**
  1. **Live Lock-Screen Notification (`VISIBILITY_PUBLIC`):** Works on all Android phones with a ticking countdown chronometer, current class, up next, and quick actions (**Desk View**, **Note / Topic**, **Mute today**, plus tap body to jump to **Today's Day Schedule**).
  2. **Home & Lock Screen Widgets (2x1 & 4x2):** Declared with `home_screen|keyguard` so supported Android 15/16+ phones, tablets, and OEM lock-screen hosts (e.g., Samsung Good Lock/LockStar) can place them directly on the lock screen or home screen.
  3. **Desk Mode (Widget View):** Full-screen, keep-awake, huge tabular countdown that can display read-only directly over the lock screen without unlocking.
- **Day & Week Editing:** One-day overrides vs. permanent weekday edits, period swaps, one-day notes, class-keyed topic log (latest 20 kept, 3 shown in editor, newest shown on Now/Up Next), special named bell schedules (e.g., Exam day), and inclusive holiday date ranges.
- **Offline Storage & Import:** Preferences DataStore JSON storage, native lightweight `.xlsx` and `.csv` timetable/bell/teacher importer (zero storage permissions via Storage Access Framework), and JSON copy/share/file backup & restore.
- **Reliable Background Alerts:** Rolling 7-day `AlarmManager` exact alarms (`SCHEDULE_EXACT_ALARM` with graceful inexact fallback), boot/time/timezone receivers, and daily WorkManager safety net.

## Phone-Only APK Build Guide (GitHub Actions)

1. Create a free GitHub account and a new repository from your phone browser (or push directly from AI Studio's GitHub export).
2. Upload the project files to the repository (using GitHub Codespaces in the browser to unzip and push, or pushing the exported repo).
3. Open the **Actions** tab in your GitHub repository, choose **Build APK**, and tap **Run workflow** (or push to `main`). Wait for the green checkmark.
4. Open the completed run, download the **`period-timer-apk`** artifact, unzip it on your phone, and tap **`app-debug.apk`** to install (enable *"Install unknown apps"* for your browser or Files app if prompted).
5. On first launch, allow **Notifications** and **Alarms & reminders** when prompted so bell alerts and the live lock-screen countdown run reliably even when the app is closed.

## Notes on Permissions & Lock Screen
- **Offline Only:** This app declares no `INTERNET` permission and makes zero network calls.
- **Exact Alarms:** Uses `SCHEDULE_EXACT_ALARM` with a settings prompt and automatic inexact fallback if denied.
- **Lock Screen Widgets:** Android does not allow apps to force a widget onto the lock screen automatically. Keep **Live lock-screen notification** enabled in Settings for instant lock-screen display on every Android phone, and add the Period Timer widget via your phone's lock-screen customization menu if supported by your Android version/manufacturer.
