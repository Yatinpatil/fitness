# FitNiti: personal fitness app (Android)

A private, offline-first training planner and log built from
`Personal_Fitness_OS_Design_Technical_Spec.pdf`. It's a single-user app with no account, backend or analytics.
Everything works offline except the optional AI coach, which calls the AI provider you pick (Anthropic Claude, OpenAI, Google Gemini, OpenRouter, Groq, Mistral, DeepSeek, xAI, or your own OpenAI-compatible server such as Ollama) with your own key.

## Publishing on Google Play

Everything for the Play Store listing is in [`docs/play-store/`](docs/play-store/README.md): a step-by-step checklist
(including the 12-tester closed test that new personal accounts need), listing text, Data safety answers, policy
declarations and store graphics. The privacy policy is [`docs/privacy-policy.html`](docs/privacy-policy.html), served by
GitHub Pages. Published values (support email, privacy policy URL, optional report form) live in `release.properties`.
The upload key is outside the repo; `keystore.properties` (git-ignored) points to it.

## Build & install

Requirements: Android SDK (platform 36), Android Studio's bundled JDK 21 (configured in `gradle.properties`).

```powershell
# Unit tests (planner, progression, readiness, records, reminders, weekly review, coach, nutrition)
.\gradlew.bat :app:testDebugUnitTest

# Installable APK (minified, ~10 MB). Signed with the Play upload key when keystore.properties exists, else the debug key
.\gradlew.bat :app:assembleRelease
adb install -r app\build\outputs\apk\release\app-release.apk

# App Bundle for Google Play
.\gradlew.bat :app:bundleRelease
```

Alternatively, open the folder in Android Studio and run the `app` configuration. The debug build installs
side by side as `com.fitniti.personal.debug`.

## What's in it

| Area | What it does |
|---|---|
| Onboarding | Goal, experience, days, session length, equipment (incl. the dumbbells/kettlebells you own), restrictions, optional measurements. Previews a first week before saving. |
| Planner | Rule-based weekly plan: split chosen from days × experience × goal, hard days spread out, upper/lower when days are adjacent, slot-based workouts filled from the catalog (equipment, restrictions, level, favourites, continuity). |
| Short on time | Fits any session to 10–45 min: trims accessories first, keeps main lifts, drops from the most-represented movement group to stay balanced, rounds rests to 15 s. Fully restorable. |
| Missed sessions | "Do it today / Next free day / Let it go". No shame messaging. Moving a hard day next to another warns gently. |
| Workout logger | Sets prefilled from last time, weight carries forward to later sets, rest timer with ±15 s/skip that alerts with the screen off (exact alarm + ongoing notification), pause/resume, swap (alternatives filtered by restrictions), discomfort flag with stop/seek-help guidance, warm-up/cool-down, survives process death. |
| Progression | Double progression (spec §11.4): load increase only after two sessions at the top of the range with no discomfort, using your actual dumbbell set or sensible kg/lb steps; bodyweight moves progress to harder variations. Never auto-applied. |
| Check-in | Optional sleep/energy/stress/soreness/mood → transparent readiness heuristic with its factors listed. Sleep is pre-filled from last night's sleep log. |
| Sleep & recovery | Sleep log (bed and wake time, quality), imported from Health Connect when a phone or watch tracks it. Last night, 7-night average and trend, typical bedtime and how regular it is, 14-night chart, and an energy/soreness/stress recovery summary from check-ins. A log, not a sleep assessment. |
| Activity | Manual activities, steps (manual or Health Connect), active minutes counted as a union of intervals (no double counting), sedentary time (still waking hours from Health Connect hourly steps, or time since you last logged movement, labelled by source), movement-break ideas, water with your own containers, habits. |
| Progress | Workouts, active minutes, steps, volume per week; weight with 7-day average; personal records; tap-to-inspect charts with table fallback. |
| Goals | Targets with an optional date: body weight, waist, workouts a week, daily steps, or a weight to lift. Progress comes from what you already log (weight uses the 7-day average); dated weight goals show the pace needed vs your recent trend and flag a steep pace gently. Reached goals are marked with the date. |
| Monthly review | Workouts, planned done, active days and minutes, steps, workouts by week, records, weight first week vs last, sleep, habits and food for any month, with "ask the coach about this month". |
| Weekly review | Adherence, activity, records, up to 3 observations, next week's plan as a preview you accept (optionally with "one fewer day"/"shorter sessions"). |
| Reminders | Workout, movement breaks (work hours/days), water, check-in, weekly review, per-habit; quiet hours, snooze, re-registered after reboot. |
| Step counting | Optional, Profile → Steps. FitNiti counts steps itself with the phone's hardware step sensor while you carry it; no other app is needed. A foreground service keeps the sensor registered (Android blocks sensor events to background apps) and shows a quiet, minimised notification with today's steps. The sensor reports a running total since the phone started, so FitNiti stores the difference between readings, spreads each gap over clock hours (a walk across midnight lands on both days), detects phone restarts, and resumes after a restart or app update. Hourly counts also feed sedentary time. Needs the Physical activity permission. With Health Connect on too, each day uses the higher count; counted steps beat a manual entry. |
| Health Connect | Read-only steps, distance, exercise sessions, weight, sleep, resting heart rate, active calories and hourly steps; deduplicated; syncs hourly in the background (WorkManager, where Health Connect allows background reads) and on open; required rationale screen included. |
| Food (optional) | Spec §6.9. Meals by occasion (breakfast/lunch/snack/dinner/custom) from a built-in catalog of ~180 Indian and everyday foods with household measures (roti, katori, plate, glass, piece…) or grams/ml. Search copes with spellings and other names (chapathi, daal, panner, idly). Recent foods, favourites, saved meals for one-tap logging, your own foods (per 100 g or per serving). A quick log that skips counting: meal quality plus protein and fruit/veg servings. Daily totals for calories, protein, carbs, fat and fiber, with optional protein/calorie/fruit-veg targets. Every number is labelled as an estimate, and the source, serving assumptions and update date are shown in Food settings. Can be switched off. |
| Meal from a photo | Snap or pick a photo of your plate, add a note if you like ("cooked in ghee"), and the coach's model lists what it sees. Foods it matches to the catalog are priced by the app; anything else gets the model's own estimate. Each item shows a confidence level, the total shows a likely calorie range, and you get one follow-up question when an answer would sharpen the estimate. You review and adjust everything in the meal editor before saving; the photo is kept with the meal. Uses your coach key and limits (a few US cents a photo). |
| Data | Full JSON backup/restore, daily automatic backup to a file you choose (for example in Google Drive), CSV zip export (including meals and sleep), delete everything. Meal photos stay on the phone and aren't in backups. Android Auto Backup is enabled. |
| Look | Dark by default (Light and System in Profile → Appearance): near-black surfaces, one neon-green accent for actions, violet/amber/blue for data. Floating pill tab bar, rounded cards with a soft hero gradient, pill buttons, date strip, segmented pills, meter rings and a macro donut. Charts use a colourblind-checked palette, a highlighted bar with a value bubble, hairline grids and a table view. The live workout has a "Now" card (set / weight / reps / rest tiles, one Complete-set button) that turns into a rest-timer ring; the photo estimate shows a scan frame and nutrient tiles. |
| Extras | Exercise library filters by movement, muscle, level and equipment; "Watch a demo" opens a YouTube search for the exercise; share a workout summary as text; speak to the coach with Android's voice input. |
| AI coach | Optional chat (spec §6.15/§12). Claude Opus 5.5 by default; any of the providers above can be picked instead. Answers questions from your data (including food), builds workouts, turns "walked 25 min after lunch" or "2 rotis and dal for lunch" into a log, moves sessions, adjusts targets. Meal proposals use the app's food list; the app prices them itself. Replies are structured JSON; every proposal is re-validated by the app (catalog ids, equipment, restrictions, ranges, dates) and needs your tap. Red-flag symptoms get a local stop-and-get-help banner before any model call. Daily message cap and monthly budget; usage and applied changes are recorded with model and prompt version. |

### Setting up the coach

1. In the app: **Profile → AI coach**, pick a provider: Anthropic Claude, OpenAI, Google Gemini, OpenRouter, Groq,
   Mistral, DeepSeek, xAI Grok, or **Other (OpenAI-compatible)** for anything else that speaks the OpenAI
   `/chat/completions` API over HTTPS (a company gateway, or Ollama/LM Studio behind HTTPS; a server running on the
   phone itself can use `http://localhost`).
2. Create an API key on that provider's site (the screen says where), paste it, then **Test connection**.
3. Pick a model. For Claude choose Opus 5.5 / Sonnet 5.5 / Haiku 5.5; for the others tap **Choose from your account**
   to list the models your key can use (or type a name). Photo estimates need a model that accepts images; DeepSeek
   has none.
4. Optional: thinking depth (Claude and OpenAI), spending limits, and for non-Claude providers your prices per million
   tokens so the monthly budget can be estimated (OpenRouter reports real cost, self-hosted servers are free).

Keys are stored on the phone only, one per provider, separately from settings, so JSON backups and CSV exports never
contain them. Switching providers keeps each one's key and model.

How the other providers work: Claude goes through Anthropic's Java SDK with schema-constrained output. Everything else
goes through one OpenAI-compatible client (`data/coach/OpenAiCoachProvider.kt`) that sends the same prompt, context and
JSON schema. It asks for schema-constrained output first and falls back to JSON mode and then plain text when a
provider rejects that, remembering what worked per model. The reply is pulled out of code fences or extra text,
parsed leniently, and then goes through the same proposal validator as Claude's, so a weaker model can't apply
anything unchecked. Plain `http://` is allowed only to the phone itself (`localhost`); everything else must be HTTPS, so health data never crosses a network unencrypted.
Entry points: the sparkle button on Home, Activity → "Describe it", Food → "Describe a meal to the coach",
Weekly review → "Ask the coach about this week", and "Ask the coach about this" on Home insights.

### Food

Open it from the Food card on Activity, the Meal quick action on Home, or Profile → Food (settings and targets).
The catalog lives in `data/seed/FoodSeed.kt`: values per 100 g (or 100 ml) plus household units in grams. A unit test
checks every entry's calories against its macros, so typos in the table get caught. Bump `FoodSeed.VERSION` after
editing; the app re-syncs the built-in foods and keeps favourites and your own foods.

Photo estimates: Food → "Snap a meal", the camera button on the Activity Food card, Home → Meal → "Snap a photo", or
"From a photo" inside the meal editor (adds to the meal you're editing). They use the coach's provider and key. A photo can't
show oil, ghee, sugar or what's under other food, so treat the numbers as a starting point and adjust portions.

## Code map

```
app/src/main/java/com/fittrack/
  domain/          pure rules (unit-tested): planner/, progression/, readiness/, records/, review/, coach/, nutrition/, Units
  domain/nutrition/ portion maths, day totals, food search, photo estimate schema/prompt/pricing
  domain/sleep/, domain/goals/, domain/activity/ (sedentary time), domain/review/ (weekly and monthly)
  domain/coach/    provider interface, response schema, prompt (versioned), context formatter, proposal validator, safety screen
  data/coach/      providers: Claude (Anthropic Java SDK) and OpenAI-compatible (OkHttp; OpenAI, Gemini, OpenRouter, Groq,
                   Mistral, DeepSeek, xAI, Ollama…), the provider list, and the coach repository (limits, history, applying proposals)
  data/db/         Room entities, DAOs, converters (schema exported to app/schemas/)
  data/seed/       ~100-exercise text catalog with patterns, equipment, joint loading, variation chains; ~180-food catalog
  data/repo/       repositories (plans, workouts, activity, nutrition, catalog, profile)
  data/health/     Health Connect adapter
  data/backup/     JSON/CSV export + restore
  notifications/   reminder scheduling (AlarmManager), receivers, rest timer, WorkManager jobs (Health Connect sync, auto-backup)
  ui/              Compose screens by feature; navigation/AppNavHost.kt wires them
```

## Deliberately deferred (per the spec's release plan)

- **Multi-device sync.** Not built: it needs a server and an account. The daily automatic backup to Google Drive (or any
  cloud folder) plus restore covers moving to a new phone.
- **Wearables beyond Health Connect.** Not built on purpose: Samsung Health, Fitbit, Garmin Connect, Mi Fitness and most
  others already write into Health Connect, which the app reads.

## Notes

- Schema version 4 (v2 added the coach tables, v3 the food tables and nutrition targets, v4 sleep, goals, meal photos and Health Connect extras; `data/db/Migrations.kt`). Any future change to the entities needs a Room
  `Migration` copied from the exported schema in `app/schemas`; destructive migration is intentionally off.
- Coach privacy toggles from the spec (excluding health data from prompts) were left out on purpose: this is a personal
  build and the owner opted out of privacy hardening. The display name is never sent.
- Reminder times can drift by a few minutes (inexact alarms that still fire in Doze). Only the rest timer uses exact alarms.
