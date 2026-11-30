# FitTrack: personal fitness app (Android)

A private, offline-first training planner and log built from
`Personal_Fitness_OS_Design_Technical_Spec.pdf`. It's a single-user app with no account, backend or analytics.
Everything works offline except the optional AI coach, which calls the Anthropic API with your own key.

## Build & install

Requirements: Android SDK (platform 36), Android Studio's bundled JDK 21 (configured in `gradle.properties`).

```powershell
# Unit tests (planner, progression, readiness, records, reminders, weekly review)
.\gradlew.bat :app:testDebugUnitTest

# Installable APK (minified, ~8 MB, signed with the debug key for sideloading)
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
| AI coach | Optional chat (spec §6.15/§12) on Claude Opus 5.5 by default. Answers questions from your data, builds workouts, turns "walked 25 min after lunch" into a log, moves sessions, adjusts targets. Replies are structured JSON; every proposal is re-validated by the app (catalog ids, equipment, restrictions, ranges, dates) and needs your tap. Red-flag symptoms get a local stop-and-get-help banner before any model call. Daily message cap and monthly budget; usage and applied changes are recorded with model and prompt version. |

### Setting up the coach

1. Create an API key at console.anthropic.com (usage is billed to that account).
2. In the app: **Profile → AI coach**, paste the key, then **Test connection** (uses the free Models endpoint).
3. Optional: pick a model (Opus 5.5 / Sonnet 5.5 / Haiku 5.5), thinking depth, and spending limits.

The key is stored on the phone only, separately from settings, so JSON backups and CSV exports never contain it.
Entry points: the sparkle button on Home, Activity → "Describe it", Weekly review → "Ask the coach about this week",
and "Ask the coach about this" on Home insights.

## Code map

```
app/src/main/java/com/fittrack/
  domain/          pure rules (unit-tested): planner/, progression/, readiness/, records/, review/, coach/, Units
  domain/coach/    provider interface, response schema, prompt (versioned), context formatter, proposal validator, safety screen
  data/coach/      Claude provider (Anthropic Java SDK) and the coach repository (limits, history, applying proposals)
  data/db/         Room entities, DAOs, converters (schema exported to app/schemas/)
  data/seed/       ~100-exercise text catalog with patterns, equipment, joint loading, variation chains
  data/repo/       repositories (plans, workouts, activity, catalog, profile)
  data/health/     Health Connect adapter
  data/backup/     JSON/CSV export + restore
  notifications/   reminder scheduling (AlarmManager), receivers, rest timer
  ui/              Compose screens by feature; navigation/AppNavHost.kt wires them
```

## Deliberately deferred (per the spec's release plan)

- **Nutrition (spec V2).** Not started: needs an Indian food dataset with per-food serving conversions.
- **Cloud sync.** Not built. Use JSON backup or Android Auto Backup instead.

## Notes

- Schema version 2 (v2 added the coach tables; `data/db/Migrations.kt`). Any future change to the entities needs a Room
  `Migration` copied from the exported schema in `app/schemas`; destructive migration is intentionally off.
- Coach privacy toggles from the spec (excluding health data from prompts) were left out on purpose: this is a personal
  build and the owner opted out of privacy hardening. The display name is never sent.
- Reminder times can drift by a few minutes (inexact alarms that still fire in Doze). Only the rest timer uses exact alarms.
