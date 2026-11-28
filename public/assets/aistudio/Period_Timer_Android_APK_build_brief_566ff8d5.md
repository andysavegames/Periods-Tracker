# Period Timer: Android APK build brief

By Badrinath Choudhary. Hand this whole document to an AI coding model. It describes a school timetable app that already exists as a web app and must now be rebuilt as a native Android app, delivered as a buildable project plus a way to produce an installable APK.

## 1. Goal and constraints

Build an Android app called **Period Timer** for one teacher. It shows, live, which period is running, which class to go to, a countdown of time left, and what comes next. It has to keep alerting even when the app is closed, which is the main reason for going native.

- The owner has **only an Android phone and no PC**. The APK must be built in the cloud (GitHub Actions, section 11), and every step must be doable from a phone browser.
- Deliver **complete source files**, not snippets. Every file must be shown with its full path above it.
- Use **Kotlin, Jetpack Compose, Material 3**. minSdk 26, targetSdk 35, compileSdk 35. Offline only; no accounts, no ads, no analytics, no network use.
- App name: Period Timer. Package: `com.badrinath.periodtimer`.
- Show a small, faded watermark at the bottom right of the main screen: “Made by Badrinath Choudhary”.
- Times use the phone’s clock and time zone. Week is Monday to Saturday; Sunday is never a school day.

## 2. Default data (preload on first launch)

### Bell timings (minutes shown as clock times)

| Slot | Type | Start | End |
| --- | --- | --- | --- |
| Morning assembly | assembly | 07:30 | 07:50 |
| Period I | period | 07:50 | 08:30 |
| Period II | period | 08:30 | 09:10 |
| Period III | period | 09:10 | 09:50 |
| Period IV | period | 09:50 | 10:30 |
| Recess / Lunch | recess | 10:30 | 11:00 |
| Period V | period | 11:00 | 11:35 |
| Period VI | period | 11:35 | 12:10 |
| Period VII | period | 12:10 | 12:45 |
| Period VIII | period | 12:45 | 13:20 |
| Reading time | reading | 13:20 | 13:40 |

School starts at the first slot start and is over at the last slot end (13:40). Teacher arrival is 07:15 and is not shown.

### Weekly timetable (Computer Instructor)

Each cell is free text such as `COMPUTER 5A`. The last token that looks like `5A` or `3` is the **class**; the rest is the **subject**. An empty cell means a **free period**.

| Day | I | II | III | IV | V | VI | VII | VIII |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Mon | free | COMPUTER 5A | ART 2B | COMPUTER 3A | free | COMPUTER 4A | ART 1B | LIBRARY 5A |
| Tue | COMPUTER 3B | COMPUTER 4B | LIBRARY 5B | COMPUTER 5B | free | ART 2B | free | VE 6A |
| Wed | COMPUTER 3B | COMPUTER 5A | free | LIBRARY 3B | ART 3A | LIBRARY 5A | ART 4B | free |
| Thu | free | ART 1A | COMPUTER 5B | free | LIBRARY 1B | COMPUTER 4B | ART 2A | VE 6B |
| Fri | free | LIBRARY 3A | ART 1A | free | ART 1B | COMPUTER 4A | GAMES 3A | free |
| Sat | CLA 3A | free | LIBRARY 1B | COMPUTER 3A | ART 3A | ART 4A | free | LIBRARY 1A |

The app must work for any timetable, so none of this is hard-coded in logic. It is only the seed data.

## 3. Core logic: what the main screen shows

Compute from the current local time, today’s date and today’s effective timetable. Use the **effective schedule** for the date (section 5). Evaluate in this order:

1. **No school**: Sunday, a day marked “No school”, or a date inside a holiday range. Big text “No school today” and the first class of the next school day (“Tomorrow: ART 2B at 9:10 AM”).
2. **Before first slot**: “School starts soon”, countdown to the first slot.
3. **Inside a slot** (start inclusive, end exclusive):
   - Period with text: subject big, a chip “Go to class 5A”, countdown, progress bar.
   - Period with empty text: **Free period**, countdown, progress bar (teal style).
   - Recess: **Recess / Lunch**. Assembly: **Morning assembly**. Reading: **Reading time**.
4. **Gap between slots** (only if bell times leave one): “Break”, countdown to the next slot.
5. **After last slot**: **School over** plus the next school day’s first class.

Below the main card show an **Up next** card: the immediately following slot (name, class chip, start time), and, if that slot is free/recess, an extra line “Next class: …” pointing at the next period that has text. Also show on the main card, when present, “Note: …” for this period and today, and “Last topic: …” (see section 6).

Countdown format `MM:SS`, or `H:MM:SS` above one hour, updating every second. Clock format follows the 12/24-hour setting.

## 4. Screens

Bottom navigation with four tabs: **Now**, **Day**, **Week**, **Settings**.

- **Now**: the logic above. Buttons: “Notes and topic for this class” (only during a class period) and “Widget view”.
- **Widget view**: a full-screen, minimal version of the main card with a very large countdown and an Exit button. Keeps the screen awake while open.
- **Day**: previous/next day arrows (Today, Tomorrow, then weekday names), a “No school on this day” switch, a **Bell schedule** dropdown for that date, then a list of all slots with times. Current slot is highlighted. Free periods in italics. Edited periods marked “edited”. Notes shown under the period. Tap a period to open the edit sheet. A “Reset this day’s changes” button.
- **Week**: Monday to Saturday grid, periods I to VIII, free shown as “free”, today’s row highlighted. Horizontally scrollable.
- **Settings**: see section 7.

The top header shows the date, the teacher name (default “Period Timer” if blank) and the current time.

## 5. Editing model

Tap a period (Day tab or the Now button) to open a bottom sheet with:

- A text field for the period text (e.g. `COMPUTER 5A`).
- A scope choice: **This day only** or **Every \<weekday> (permanent)**.
- Buttons: **Save**, **Mark free**, **Swap with** another period of the same day (dropdown listing each period and its text), **Undo day change**, **Done**.
- A one-day **note** field for that period.
- A **topic covered** field (see section 6).

Rules: “This day only” stores an override keyed by date and period index; the effective text is the override if present, otherwise the weekly timetable. “Permanent” writes into the weekly timetable for that weekday and removes any override for that date and period. Swap exchanges the two effective texts using the chosen scope. Override data older than about 60 days may be pruned.

**Special bell schedules**: the user can create named schedules (e.g. “Exam day”, “Winter timings”) as copies of the current bell times, edit them, delete them, and assign one to any date from the Day tab. Dates with no assignment use the default schedule. Deleting a schedule clears its assignments.

**Holiday ranges**: name, from date, to date (inclusive). Listed in Settings with a Remove button. Any date inside a range is a no-school day.

## 6. Notes and topic log

- **Period note**: free text for one date and one period, shown on the Now card, Up next and the Day list.
- **Topic covered**: when the user types a topic and taps Done, store `{date, text}` against the **class key**, which is the period text trimmed and upper-cased (so “COMPUTER 5A” and “COMPUTER 5B” are separate). Keep the latest 20 per class. The edit sheet shows the latest 3. The Now card and Up next show “Last topic: …” using the newest entry for that class key.

## 7. Settings

- Teacher name (shown in the header).
- Theme: Match phone, Light, Dark. Use Material 3 dynamic colour off; use the palette in section 9.
- Alerts on/off, “warn before period ends” (Off, 2, 5, 10 minutes), beep with alerts on/off, 24-hour clock on/off.
- **Bell time editor**: for the selected schedule (Default or a named one) a start and end time picker per slot. Validate end after start. Create copy / Delete schedule controls.
- **Holidays** (section 5).
- **Excel import** (section 8).
- **Backup and restore** (section 10).
- Reset to the original timetable (two taps to confirm). Keep the theme.

## 8. Excel / CSV import

Let the user pick a `.xlsx`, `.xls` or `.csv` file with the Android file picker (Storage Access Framework, no storage permission). Use Apache POI (poi-ooxml-lite is acceptable) or a lighter reader you can justify. Parse every sheet:

- **Timetable**: find a row with at least four cells that are period names (`I`..`VIII` or `1`..`8`). Rows below whose first cell starts with mon, tue, wed, thu, fri or sat (case-insensitive) become that day’s eight periods. Blank means free.
- **Bell table**: rows with a first cell naming a period (`I`..`VIII`), or containing assembly, recess/lunch/break, or reading, plus two times anywhere in the row. Accept `07:50AM`, `7:50 AM`, `07:50`, `13:20`, and Excel time cells. Layouts like `Period | 07:50AM | TO | 08:30AM` must work. A time with no AM/PM and an hour below 7 means PM. Need at least four slots to accept it. Sort by start time.
- **Teacher name**: any cell starting with “Teacher” (not “Teacher’s arrival”) with a value after a colon or in the next cell.

Show a summary of what was loaded (days, slots, name) or a clear error. Importing clears one-day overrides but keeps notes, topics, holidays and schedules.

## 9. Visual design

School bell, not a generic template. Deep navy hero card `#12263A` with white text and a bus-yellow countdown `#F5C518`; free/recess/reading uses a dark teal card `#0F3D3A` with a mint countdown `#5EEAD4`. Light background `#EEF1F5`, dark background `#0B121A`, cards `#FFFFFF` / `#14202D`. Class chip is yellow with dark text. Tabular numerals for all countdowns. Rounded corners about 14dp. Bottom tab bar shows a yellow underline on the active tab. The watermark is 10sp, 70% opacity, bottom right, above the tab bar.

## 10. Storage and backup

Store everything locally (Room or Preferences DataStore with JSON). One JSON document model is fine:

```json
{
  "bells": [{"n":"I","t":"p","k":0,"s":470,"e":510}],
  "tt": {"1": ["","COMPUTER 5A","..."]},
  "teacher": "", "theme": "auto", "lead": 5, "notif": true,
  "ov": {"2026-11-27": {"2": "ART 2B"}},
  "hol": {"2026-12-25": true},
  "sched": {"2026-12-01": "Exam day"},
  "prof": {"Exam day": []},
  "hr": [{"a":"2026-11-10","b":"2026-11-14","n":"Diwali break"}],
  "pn": {"2026-11-27-2": "bring lab keys"},
  "tp": {"COMPUTER 5A": [{"d":"27/11","t":"MS Paint basics"}]},
  "h24": false, "snd": false
}
```

Bell fields: `t` is `p`, `r`, `a` or `d`; `k` is the period index 0..7; `s` and `e` are minutes since midnight. Weekday keys 1..6 are Monday..Saturday.

**Backup**: “Copy backup” puts this JSON on the clipboard and offers the Android share sheet; “Restore” accepts pasted JSON and also a `.json` file picked from storage. Validate that `tt` and `bells` exist before replacing data. Offer a prompt to back up after big changes.

## 11. Notifications, background work and widget

This is where native beats the web version. Everything must keep working with the app closed and the phone idle.

- Request `POST_NOTIFICATIONS` on Android 13+ with a friendly explanation. Create a channel “Period alerts”.
- Schedule alerts with **AlarmManager** `setExactAndAllowWhileIdle`. Use `USE_EXACT_ALARM` if suitable for a timetable/alarm-clock style app, otherwise `SCHEDULE_EXACT_ALARM` with a settings prompt. Fall back to inexact alarms if denied.
- Alerts: at the **start of every slot** (“Period III: ART 2B, 9:10 to 9:50 AM, class 2B”, including the note and last topic when present) and at **N minutes before a period ends** (skip if the period is not longer than N), with the next class. Free periods and recess also alert at their start.
- Schedule a rolling window (for example the next 7 days) using the effective schedule, overrides, holidays and bell schedules. **Reschedule** when data changes, on app start, on `BOOT_COMPLETED`, on time/timezone change, and daily with WorkManager as a safety net.
- Optional ongoing notification “Now” showing the current slot with a live countdown using a count-down chronometer. Toggle in Settings.
- Sound: when “Beep with alerts” is on use the notification’s default sound with vibration; otherwise vibrate only.
- **Home-screen widget** (Jetpack Glance or RemoteViews): current slot name, class chip, time left, and the next slot. Use a count-down Chronometer for the live timer if possible, otherwise refresh each minute through scheduled updates. Tapping opens the app. Provide a small (2x1) and a medium (4x2) size. It must reflect free periods, recess, school over and no-school days.

## 12. Build and delivery for a phone-only owner

Produce a standard Gradle project (Kotlin DSL, version catalog optional). **Do not rely on the Gradle wrapper JAR**, because binary files cannot be pasted. Instead the CI installs Gradle itself. Include `.github/workflows/build-apk.yml`:

```yaml
name: Build APK
on:
  push:
    branches: [main]
  workflow_dispatch:
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 17
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: 8.10.2
      - run: gradle assembleDebug --no-daemon
      - uses: actions/upload-artifact@v4
        with:
          name: period-timer-apk
          path: app/build/outputs/apk/debug/app-debug.apk
```

Adjust the Gradle and Android Gradle Plugin versions so they are mutually compatible, and say which versions you chose. Also include `settings.gradle.kts`, root and app `build.gradle.kts`, `AndroidManifest.xml` (permissions, receivers, widget provider), `.gitignore`, and a README.

Write a short **phone-only guide** at the end:

1. Create a free GitHub account and a new repository from the phone browser.
2. Get the project files into the repository. Easiest: open the repo in GitHub Codespaces in the browser, upload the zip, and run `unzip`, then commit and push. Or use github.dev and paste files.
3. Open the **Actions** tab, run “Build APK”, wait for green.
4. Download the `period-timer-apk` artifact, unzip, install `app-debug.apk`, allowing “Install unknown apps” for the browser or Files app.
5. Grant notification and alarm permissions when asked.

If you cannot output a zip, output every file in full, one fenced block each with its path as a heading, in this order: Gradle files, manifest, resources, Kotlin sources, workflow, README.

## 13. Acceptance checks (reason through these before finishing)

1. At 11:20 on a Monday the app shows “Free period”, a countdown to 11:35 and an Up next card for Period VI “COMPUTER 4A”, class 4A.
2. At 10:45 any weekday it shows “Recess / Lunch” with a countdown to 11:00 and Up next the next period.
3. At 13:45 it shows “School over” and tomorrow’s first class; on Saturday evening it names Monday’s first class.
4. Saturday Period I shows “CLA”, class 3A.
5. A permanent edit on Tuesday period II changes every Tuesday; a one-day edit changes only that date.
6. A holiday range from 10 to 14 November makes those five days “No school” and removes their alerts.
7. Changing Period II’s end time in the Exam-day schedule and assigning it to a date changes only that date.
8. Alerts still fire after the phone reboots and with the app swiped away.
9. Dark mode, 24-hour clock, Excel import of both the timetable grid and the `Period | 07:50AM | TO | 08:30AM` bell table, and backup then restore all work.

## 14. Things to avoid

- No network calls, trackers, or ads. No hard-coded teacher names in logic.
- Do not use a WebView wrapper around the web page. Build native screens.
- Do not store personal data outside the app. Keep all code and comments clear enough for a beginner to maintain.
- When something is uncertain (permissions policy, library versions), choose the safest working option and note it in the README.
