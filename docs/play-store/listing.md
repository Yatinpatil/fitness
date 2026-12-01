# Store listing (Play Console → Grow → Store presence → Main store listing)

Copy these into the matching fields. The limits are Google's.

## App name (max 30)

```
FitNiti: Workouts, Steps, Food
```

(30 characters. The name on the phone's home screen stays "FitNiti".)

## Short description (max 80)

```
Workout plans, step counting, Indian food log with photo estimates and AI coach
```

(79 characters.)

## Full description (max 4000)

```
FitNiti is a calm, practical fitness planner that fits your week, your equipment and your food.

PLAN THAT FITS YOU
• A weekly workout plan built from your goal, experience, training days, session length and the equipment you own
• Short on time? Shrink any session to 10–45 minutes and keep the main lifts
• Swap any exercise for one that suits your equipment and restrictions
• Missed a day? Do it today, move it, or let it go. No guilt, no catching up

TRAIN WITH LESS TAPPING
• Sets prefilled from last time, with a big "Complete set" button
• Rest timer with a countdown ring that alerts you even with the screen off
• Suggestions to add weight or reps when you're ready, explained in plain words
• Personal records, training volume and weekly progress

STEPS AND ACTIVITY
• Counts your steps with your phone's own step sensor. No other app needed
• Or connect Health Connect to bring in steps, workouts, sleep and weight from your watch or other apps
• Active minutes, movement-break reminders and a 7-day chart

FOOD THAT MATCHES HOW YOU EAT
• About 180 built-in Indian and everyday foods with household measures: roti, katori, plate, glass, piece
• Snap a photo of your plate for a calorie, protein, carb and fat estimate, then adjust before saving
• Optional protein, calorie and fruit-and-veg targets; quick logs when you don't want to count

AI COACH (OPTIONAL, BRING YOUR OWN KEY)
• Ask about your training, get a workout built for today, or say "2 rotis and dal for lunch" to log it
• Works with the AI provider you choose: Anthropic Claude, OpenAI, Google Gemini, OpenRouter, Groq, Mistral, DeepSeek, xAI, or your own compatible server
• Uses your own API key, so you control the cost; daily and monthly limits are built in
• Every suggestion is checked against your equipment and restrictions, and nothing changes until you tap to confirm

PRIVATE BY DESIGN
• No account, no ads, no analytics
• Your data is stored on your phone. Back up to a file or your own Google account whenever you like
• The coach sends data only to the provider you pick, only when you use it, and only after you agree

Weekly and monthly reviews, sleep log, daily check-in, water and habit tracking, reminders with quiet hours, and dark and light themes are included.

FitNiti gives general fitness information, not medical advice. Check with a doctor before starting a new exercise programme, especially if you have a health condition.
```

## Category and tags

- App or game: **App**
- Category: **Health & Fitness**
- Tags (pick up to 5): Workout, Fitness tracking, Step counter, Calorie counter, Personal trainer

## Contact details

- Email: your support address. Use the same one as `supportEmail` in `release.properties`.
- Website: optional, e.g. `https://yatinpatil.github.io/fitness/`
- Privacy policy: `https://yatinpatil.github.io/fitness/privacy-policy.html`

## Graphics (in `graphics/`)

| Field | File | Notes |
|---|---|---|
| App icon | `icon-512.png` | 512 × 512 PNG |
| Feature graphic | `feature-graphic-1024x500.png` | 1024 × 500 |
| Phone screenshots | `screenshot-1-home.png` … `screenshot-7-activity.png` | 1080 × 1920, upload in order |

`graphics/make_assets.py` rebuilds them from new emulator screenshots if the UI changes.
