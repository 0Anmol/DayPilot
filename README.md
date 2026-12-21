# DayPilot

DayPilot is an offline-first daily planner, smart alarm and productivity companion for Android.
It is native Kotlin with Jetpack Compose and Material 3.

- **Private by default.** No account, backend, ads, analytics or network permission; data stays on the phone.
- **Small.** The release APK is about 2.8 MB.
- **Wide support.** Runs on Android 8.0 (API 26) and above; targets Android 15 (API 35).

## What it does

| Area | Features |
|---|---|
| **Planning** | Evening planning reminder (default 9 PM, "Let's plan your tomorrow.", opens tomorrow's planner). Add, edit, delete and reorder tasks with autosave. Copy today → tomorrow, duplicate a day to any date, carry forward unfinished tasks. Five built-in templates plus "save day as template". Overlap warnings, free-time gaps, and day / week / month / checklist views. |
| **Tasks** | Each task has title, description, start/end, duration, priority, category, reminder, repeat (daily, weekdays, weekends, weekly, monthly, custom days), status, notes, colour, icon and a fixed flag. There are 11 default categories, and you can add your own. |
| **Natural language** | Offline parser, e.g. "Study Python tomorrow at 8 AM for 2 hours", "Gym every weekday 6:30am 1h #exercise", "Team sync 3-4pm friday !high". Voice input uses the system speech recognizer, so no microphone permission is needed. |
| **Wake-up alarms** | Multiple alarms with repeat days (weekdays/weekends/custom), ringtone, vibration, gradual volume and snooze (5/10/15). They ring with the app closed, after a reboot, and over the lock screen. The morning dashboard appears after dismissing. |
| **Home** | Greeting, live clock, progress ring, current/next task, remaining and productive time, timeline, quick add, swipe to complete/delete with undo, and colour-coded status. |
| **Notifications** | Planning, before/at start/at end of tasks, night review, habits and important dates. Action buttons: Start / Complete / Snooze / Skip / +15 min / Reschedule. Each type can be muted, and quiet hours are supported. |
| **Smart rescheduling** | Start now, next free slot, +15/+30, tomorrow, skip. Auto-adjust the rest of the day, including a late-wake-up banner. Fixed, sleep and high-priority tasks are protected. Every automatic change is shown as a preview first and needs confirmation. |
| **Focus** | Pomodoro (25/5/15, configurable), custom timer and stopwatch. Runs in the background with a notification, has a full-screen mode, can start from a task, logs time per task, and can optionally turn on Do Not Disturb. |
| **Night review & insights** | Completion %, productivity score, planned vs actual, focus time, missed/skipped tasks, category split, weekly and monthly charts, streaks, mood and reflection. Buttons: Carry forward / Plan tomorrow / Finish my day. Tasks are **never** auto-completed. |
| **Habits** | Daily check-ins, weekly targets, streaks, 16-week heatmap, monthly report, reminders, and a "Done" button in the notification. |
| **Widgets** | Today's list (tick off tasks, quick add), Next task + progress, Focus timer (start/pause). |
| **Other** | Search and filters, birthdays and important dates, goals, JSON backup/restore, CSV export, biometric/screen-lock app lock, 12/24 h time, light/dark/AMOLED themes, seven accent colours, and onboarding with 8 skippable questions. |

## Build

Requirements: JDK 17 and the Android SDK (platform 35, build-tools 35). Android Studio Ladybug or newer works out of the box.

```bash
# Android Studio: File → Open → select this folder, then Run ▶.
# Command line:
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # install on a connected phone/emulator
./gradlew testDebugUnitTest      # JVM unit tests
./gradlew connectedDebugAndroidTest   # instrumented + UI tests (needs a device/emulator)
./gradlew assembleRelease        # R8-minified release APK
```

If Gradle hangs downloading on a network with broken IPv6, `gradle.properties` already sets `-Djava.net.preferIPv4Stack=true` for the daemon. For the wrapper download, also export `GRADLE_OPTS=-Djava.net.preferIPv4Stack=true`.

### Signing a release build

1. Create a keystore once and keep it safe. Losing it means you can never update the app.
   ```bash
   keytool -genkeypair -v -keystore daypilot-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias daypilot
   ```
2. Create `keystore.properties` in the project root. It is git-ignored.
   ```properties
   storeFile=daypilot-release.jks
   storePassword=…
   keyAlias=daypilot
   keyPassword=…
   ```
3. Run `./gradlew assembleRelease` to get a signed APK at `app/build/outputs/apk/release/app-release.apk`. For Play Store, use `./gradlew bundleRelease` instead.

Without `keystore.properties`, the release build still works but produces `app-release-unsigned.apk`.

## Permissions and why

| Permission | Why |
|---|---|
| `POST_NOTIFICATIONS` | Reminders and alarm controls. Requested at runtime on Android 13+. |
| `USE_EXACT_ALARM` / `SCHEDULE_EXACT_ALARM` (≤ API 32) | On-time wake-up alarms and task reminders. DayPilot is an alarm-clock app. |
| `RECEIVE_BOOT_COMPLETED` | Re-arm alarms after a restart. |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Play the alarm sound while it rings. The service stops as soon as the alarm is dismissed, snoozed, or after 10 minutes. |
| `USE_FULL_SCREEN_INTENT` | Show the ringing alarm over the lock screen. |
| `VIBRATE`, `WAKE_LOCK` | Alarm vibration; keep the CPU awake while starting the alarm. |
| `ACCESS_NOTIFICATION_POLICY` | Optional: Do Not Disturb during focus. Only used if you turn it on and grant access. |
| `USE_BIOMETRIC` | Optional app lock. |

There is no internet, location, contacts, storage or microphone permission. Backups use the system file picker.

## Reliability and Android's limits

- **Scheduling.** Wake-up alarms use `AlarmManager.setAlarmClock`, which Doze cannot delay. Task reminders use exact alarms, falling back to windowed alarms if exact alarms aren't allowed. There is no background polling: one alarm is set per upcoming event (yesterday to tomorrow), plus a midnight tick and a 12-hour WorkManager safety net.
- **When alarms are rebuilt.** Alarms are rebuilt after reboot, app update, time changes and timezone changes. Times are stored as local date + minute-of-day, so DST and travel are handled correctly.
- **Force stop.** Android cancels every alarm of a force-stopped app until it is opened again. Cleaner apps sometimes do this.
- **Manufacturer battery killers.** Xiaomi, Oppo, Vivo, Realme, OnePlus, Huawei and Samsung "sleeping apps" can block alarms. Set DayPilot to *Unrestricted* battery and allow *Autostart*.
- **Doze.** It limits non-alarm-clock reminders to about one per 9 minutes per app while the phone is idle.
- **Status screen.** *Settings → Alarm & notification status* checks every relevant permission, links to the right system page, and can ring a test alarm.

## Architecture

```
domain/       pure Kotlin: models, time maths (DST-safe), schedule logic, recurrence,
              natural-language parser, stats — fully unit-tested
data/db       Room (entities, DAOs, schema exported to app/schemas, migrations policy)
data/prefs    DataStore settings
data/repo     repositories (all writes trigger a debounced alarm/widget refresh)
scheduling/   AlarmManager scheduling, alarm service, notifications, receivers, focus engine
widget/       Jetpack Glance widgets
ui/           Compose screens (MVVM view models), theme, shared components
```

**Database migrations.** The schema is version 1, and its JSON is committed in `app/schemas`. Future versions add a `Migration` to `Migrations.ALL` and a `MigrationTest` case. There is deliberately no destructive fallback, so user data is never wiped silently.
