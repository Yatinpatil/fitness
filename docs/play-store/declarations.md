# App content declarations (Play Console → Policy → App content)

Answers and justification text for each declaration FitNiti needs. Paste the quoted text where a field asks for it.

## Privacy policy

`https://yatinpatil.github.io/fitness/privacy-policy.html`. The page must open before you submit; see README step 2.

## Ads

**No**, the app doesn't contain ads.

## App access

Choose **All or some functionality is restricted** and add this instruction:

> Everything works without an account or login. The optional AI coach and the "photo meal estimate" need an API key from an AI provider (Profile → AI coach). All other features (workout plans, workout logging, step counting, Health Connect, food logging, reviews) can be tested without one.

If you want reviewers to try the coach, also give them a key with a small spending cap (for example an OpenAI or
Anthropic key limited to US$5). Add it under "Instructions" with the line "Profile → AI coach → OpenAI → paste key → Choose from your account → pick any model". Revoke it after review.

## Content rating (IARC questionnaire)

- Category: **Utility, Productivity, Communication or Other** (the fitness questionnaire branch if offered)
- Violence, fear, sexuality, language, gambling, controlled substances: **No** to all
- Does the app let users interact or exchange content with each other? **No**
- Does the app share the user's current physical location with other users? **No**
- Does the app allow users to purchase digital goods? **No**
- Does the app contain AI-generated content? **Yes**. It's a chat coach that answers fitness questions. Replies can be reported in-app.

Expected rating: Everyone / PEGI 3 or similar.

## Target audience and content

- Target age groups: **18 and over** only. Health data and exercise advice are aimed at adults, and this keeps the app out of the Families policy.
- Could the app unintentionally appeal to children? **No**

## News app

**No**

## Health apps declaration

- Features: **Activity and fitness tracking**, **Nutrition and weight management**, **Sleep tracking**. Add **Medical** only if a future version claims medical use (it doesn't).
- Medical device: **No**. FitNiti doesn't diagnose, treat or monitor any condition, and says so in the app (Profile → Safety).

## Health Connect permissions (declared when you upload a build that requests them)

For each permission, the form asks how the data is used. Suggested answers:

| Permission | Justification |
|---|---|
| Steps (`READ_STEPS`) | Shows daily steps, the step goal and a 7-day chart; feeds weekly and monthly reviews and movement-break reminders. |
| Distance (`READ_DISTANCE`) | Shows the day's walking distance next to steps. |
| Exercise (`READ_EXERCISE`) | Counts workouts and activities recorded by the user's watch or other apps toward active minutes and the weekly review. |
| Weight (`READ_WEIGHT`) | Shows the weight trend on the Progress screen and in goals. |
| Sleep (`READ_SLEEP`) | Fills the sleep log and prefills the daily check-in's sleep hours. |
| Resting heart rate (`READ_RESTING_HEART_RATE`) | Shown with the user's other body measurements. |
| Active calories burned (`READ_ACTIVE_CALORIES_BURNED`) | Shown on the Activity screen as the device's own estimate. |
| Read health data in the background (`READ_HEALTH_DATA_IN_BACKGROUND`) | An hourly background sync keeps steps and sleep current, so movement-break reminders and the sedentary-time card are accurate when the app isn't open. Optional; the app also syncs when opened. |

Also state:
- Data is read only, never written.
- It is stored on the device and never sold or used for advertising.
- It is sent off the device only when the user uses the optional AI coach, to the AI provider the user chose, after an in-app consent screen.
- The rationale screen (shown from Health Connect) explains this and links the privacy policy.

If review pushes back on background reading, remove `READ_HEALTH_DATA_IN_BACKGROUND` from `AndroidManifest.xml` and the
permission list in `HealthConnectRepository`. The app still syncs whenever it's opened.

## Foreground service (Android 14+ declaration)

- Type: **Health** (`FOREGROUND_SERVICE_HEALTH`)
- Feature: "Count steps with this phone" (Profile → Steps)
- Description:

> When the user turns on step counting, FitNiti keeps the phone's step-counter sensor registered so steps are counted while the phone is in a pocket or hand. Android doesn't deliver sensor events to background apps, so this needs a foreground service. It runs only while the user has step counting on, shows a persistent notification with today's step count, and stops as soon as the user turns the feature off.

- User impact if deferred or interrupted: "Steps walked while the service isn't running would not be counted."
- Video: record a 30-second screen capture: Profile → Steps → turn on → allow Physical activity → the notification appears → walk or shake the phone → the count rises. Upload it unlisted to YouTube and paste the link.

## Exact alarms

The app requests `SCHEDULE_EXACT_ALARM`, which the user grants in "Alarms & reminders". It doesn't use the restricted
`USE_EXACT_ALARM`, so no exact-alarm declaration is needed. If one is asked for anyway: "Workout rest timer. Alerts the
user when a rest period between sets ends; falls back to an inexact alarm if not granted."

## Activity recognition

Runtime permission, requested only when the user turns on step counting. No declaration form, but mention it in the
foreground service description (done above).

## Government apps, financial features, real-money gambling

**No** to all.
