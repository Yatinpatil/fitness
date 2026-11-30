# FitTrack: personal fitness app (Android)

A private, offline-first training planner and log built from
`Personal_Fitness_OS_Design_Technical_Spec.pdf`. It's a single-user app with no account, backend or analytics.

## Build & install

Requirements: Android SDK (platform 36), Android Studio's bundled JDK 21 (configured in `gradle.properties`).

```powershell
# Unit tests (planner, progression, readiness, records, reminders, weekly review)
.\gradlew.bat :app:testDebugUnitTest

# Installable APK (minified, ~5 MB, signed with the debug key for sideloading)
.\gradlew.bat :app:assembleRelease
adb install -r app\build\outputs\apk\release\app-release.apk
```

Alternatively, open the folder in Android Studio and run the `app` configuration. The debug build installs
side by side as `com.fittrack.personal.debug`.

## What's in it

| Area | What it does |
|---|---|
| Onboarding | Goal, experience, days, session length, equipment (incl. the dumbbells/kettlebells you own), restrictions, optional measurements. Previews a first week before saving. |
| Planner | Rule-based weekly plan: split chosen from days × experience × goal, hard days spread out, upper/lower when days are adjacent, slot-based workouts filled from the catalog (equipment, restrictions, level, favourites, continuity). |
| Short on time | Fits any session to 10–45 min: trims accessories first, keeps main lifts, drops from the most-represented movement group to stay balanced, rounds rests to 15 s. Fully restorable. |
| Missed sessions | "Do it today / Next free day / Let it go". No shame messaging. Moving a hard day next to another warns gently. |
| Workout logger | Sets prefilled from last time, weight carries forward to later sets, rest timer with ±15 s/skip that alerts with the screen off (exact alarm + ongoing notification), pause/resume, swap (alternatives filtered by restrictions), discomfort flag with stop/seek-help guidance, warm-up/cool-down, survives process death. |
| Progression | Double progression (spec §11.4): load increase only after two sessions at the top of the range with no discomfort, using your actual dumbbell set or sensible kg/lb steps; bodyweight moves progress to harder variations. Never auto-applied. |
| Check-in | Optional sleep/energy/stress/soreness/mood → transparent readiness heuristic with its factors listed. |
| Activity | Manual activities, steps (manual or Health Connect), active minutes counted as a union of intervals (no double counting), movement-break ideas, water, habits. |
| Progress | Workouts, active minutes, steps, volume per week; weight with 7-day average; personal records; tap-to-inspect charts with table fallback. |
| Weekly review | Adherence, activity, records, up to 3 observations, next week's plan as a preview you accept (optionally with "one fewer day"/"shorter sessions"). |
| Reminders | Workout, movement breaks (work hours/days), water, check-in, weekly review, per-habit; quiet hours, snooze, re-registered after reboot. |
| Health Connect | Read-only steps, distance, exercise sessions, weight; deduplicated; required rationale screen included. |
| Data | Full JSON backup/restore, CSV zip export, delete everything. Android Auto Backup is enabled. |

## Code map

```
app/src/main/java/com/fittrack/
  domain/          pure rules (unit-tested): planner/, progression/, readiness/, records/, review/, Units
  data/db/         Room entities, DAOs, converters (schema exported to app/schemas/)
  data/seed/       ~100-exercise text catalog with patterns, equipment, joint loading, variation chains
  data/repo/       repositories (plans, workouts, activity, catalog, profile)
  data/health/     Health Connect adapter
  data/backup/     JSON/CSV export + restore
  notifications/   reminder scheduling (AlarmManager), receivers, rest timer
  ui/              Compose screens by feature; navigation/AppNavHost.kt wires them
```

## Deliberately deferred (per the spec's release plan)

- **AI coach (spec V1.2).** The data model and validation rules are in place; it needs a provider and an API key.
- **Nutrition (spec V2).** Not started: needs an Indian food dataset with per-food serving conversions.
- **Cloud sync.** Not built. Use JSON backup or Android Auto Backup instead.

## Notes

- Schema version 1. Any future change to the entities needs a Room `Migration`; destructive migration is intentionally off.
- Reminder times can drift by a few minutes (inexact alarms that still fire in Doze). Only the rest timer uses exact alarms.
