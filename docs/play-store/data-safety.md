# Data safety form (Play Console → Policy → App content → Data safety)

How FitNiti handles data, mapped to Google's questions. These answers are deliberately conservative: data the person
sends to the AI provider they chose is declared as both **collected** and **shared**, even though it never reaches the
developer. Overstating is allowed; understating can get the app removed.

If you change what the app sends (for example, add analytics or crash reporting), update this form before releasing.

## Overview questions

| Question | Answer | Why |
|---|---|---|
| Does your app collect or share any of the required user data types? | **Yes** | The optional AI coach sends data to a third-party AI provider; coach reply reports reach the developer. |
| Is all of the user data collected by your app encrypted in transit? | **Yes** | All requests use HTTPS. Plain HTTP is only allowed to the phone itself (`localhost`), so no data crosses a network unencrypted. |
| Do you provide a way for users to request that their data is deleted? | **Yes** | In-app: Profile → Data & backup → Reset erases everything; coach chats and keys can be deleted in coach settings; uninstalling removes all data. Reports and emails: on request to the support address. |

## Data types

For every type below, answer: **Collected: yes · Shared: yes · Processed ephemerally: no · Required or optional: optional
(users can choose)**. Purposes: **App functionality** (and **Personalization** where noted). Explanations are for you; the form has no free-text field.

| Category → type | When it leaves the phone | Purposes |
|---|---|---|
| Health and fitness → **Health info** | In coach requests: restrictions and the restriction note, check-ins (soreness, stress, sleep), resting heart rate, weight. | App functionality, Personalization |
| Health and fitness → **Fitness info** | In coach requests: workouts, activities, steps, active minutes, sleep, height, targets, food log. | App functionality, Personalization |
| Personal info → **Other info** | Approximate age (from birth year) in coach requests. | App functionality, Personalization |
| Photos and videos → **Photos** | A meal photo, only when the person asks for a photo estimate. | App functionality |
| App activity → **Other user-generated content** | Coach chat messages; a reported reply and its note (to the developer). | App functionality |

Not collected: name, email, phone, address, user or device IDs, location, contacts, calendar, files, audio, web history,
financial info, app interactions or diagnostics, crash logs. The display name is never sent. The app has no analytics,
ads or crash-reporting SDKs.

## Sharing exemptions

Data sent to the AI provider is a transfer that **the user starts and expects**, which Google allows you not to
declare as sharing. Declaring it anyway is the safer choice, especially because it can include data read from Health Connect.

## Security section on the listing

- Data is encrypted in transit: **Yes**
- You can request that data be deleted: **Yes**
- Independent security review: **No** (unless you get one)
