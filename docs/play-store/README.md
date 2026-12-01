# Publishing FitNiti on Google Play

A personal developer account (created after November 2023) must run a **closed test with at least 12 testers for
14 days in a row** before Google allows a production release. Plan for about three weeks from first upload to public
listing.

Files in this folder:

| File | Use |
|---|---|
| `listing.md` | Store listing text: name, short and full description, category, contact |
| `data-safety.md` | Answers for the Data safety form |
| `declarations.md` | App content declarations: app access, content rating, audience, health, Health Connect, foreground service |
| `release-notes.md` | "What's new" text for each release |
| `graphics/` | Icon, feature graphic and phone screenshots, plus the script that makes them |

## 1. One-time setup on your computer

1. **Support email.** In `release.properties` (project root), replace `REPLACE_ME@example.com` with the address you'll
   publish. Do the same in `docs/privacy-policy.html` (it appears twice). The app's "Contact & feedback" item and coach
   reply reports use it.
2. **Privacy policy online.** On GitHub, open the `fitness` repository → Settings → Pages → Source: *Deploy from a
   branch* → Branch `main`, folder `/docs` → Save. After a minute,
   <https://yatinpatil.github.io/fitness/privacy-policy.html> should open. If you host it elsewhere, put that URL in
   `release.properties` (`privacyPolicyUrl`) and in the Play Console.
3. **Upload key.** Already created:
   - Keystore: `C:\Users\User\.fitniti\fitniti-upload.jks`
   - Passwords: `keystore.properties` in the project root, with a copy at `C:\Users\User\.fitniti\keystore.properties.backup`
   - Both are kept out of git. **Back up the `.fitniti` folder** to somewhere safe (a USB drive, a password manager).
     Google holds the real app-signing key, so a lost upload key can be reset through Play support. It's slow, though.
4. **Coach reply reports (optional but recommended).** Google's AI-content policy wants users to report bad AI replies
   without leaving the app. Without a form, reports open an email draft instead, which may be questioned in review. To
   send them in-app:
   1. Create a Google Form with four short or paragraph questions: *Reason*, *Reply*, *Details*, *Note*.
   2. Form ⋮ → *Get pre-filled link* → type `a`, `b`, `c`, `d` in the four fields → *Get link*. The link contains
      `entry.111111=a&entry.222222=b…`.
   3. In `release.properties`, set `reportFormUrl` to the form's address with `viewform` replaced by `formResponse`,
      and `reportFormFields` to the four entry ids in order, e.g. `entry.111111,entry.222222,entry.333333,entry.444444`.
   4. Rebuild. Reports land in the form's responses sheet.

## 2. Build the release

```powershell
cd "G:\Mobile Apps\Fitness"
.\gradlew.bat :app:bundleRelease
```

Upload `app\build\outputs\bundle\release\app-release.aab`. Before every new upload, raise `versionCode` in
`app/build.gradle.kts` (1, 2, 3…), and `versionName` when you want a new visible number.

If the build fails with "Unresolved reference" errors while the debug build is fine, delete
`app\build\kotlin\compileReleaseKotlin` and build again.

## 3. Play Console: create the app

1. <https://play.google.com/console> → *Create app* → name **FitNiti**, default language, **App**, **Free**, accept
   the declarations.
2. Leave **Play App Signing** on (the default). Google signs the app; your upload key signs what you upload.
3. *Policy → App content*: fill in everything from `declarations.md` and `data-safety.md`, including the privacy
   policy URL.
4. *Grow → Store presence → Main store listing*: copy from `listing.md`; upload the files from `graphics/`.
5. *Store settings*: category Health & Fitness, contact email.

## 4. Closed test (required for your account type)

1. *Test and release → Testing → Closed testing* → *Create track*, or use the default "Alpha".
2. *Testers*: add at least **12** people by email list or a Google Group. Aim for 15 to 20, since a tester who
   leaves can delay the clock.
3. *Create release* → upload the `.aab` → release notes from `release-notes.md` → *Review* → *Start rollout*. The first
   review can take a few days.
4. Send testers the opt-in link (shown on the track). Each must accept, install from Play and keep it installed. The
   14 days count from when 12 testers are opted in.
5. Ask testers to actually use it: a few workouts, step counting, a meal photo if they have an AI key. Google asks
   about this when you apply.
6. Fix anything they find, raise `versionCode`, and upload again to the same track. The 14-day count continues.

## 5. Apply for production

After 14 days with 12+ opted-in testers, *Dashboard → Apply for production* becomes available. Google asks how you
recruited testers, what feedback you got and what you changed. Answer plainly. Approval usually takes a few days.
Then create a production release (a staged rollout of 20% first is a good habit) with the same or a newer `.aab`.

## 6. Things to know

- **Your own phone.** The Play app is `com.fitniti.personal`. The version you've been sideloading
  (`com.fittrack.personal`) is a different app. Move your data across with Profile → Data & backup → Save backup in
  the old app, then Restore from backup in FitNiti. Coach API keys aren't in backups, so re-enter them.
- **Pre-launch report.** Google runs the app on test devices after each upload. It can't sign in to an AI provider,
  so coach screens will show "Connect the coach". That's expected.
- **Health Connect review.** Google may ask for more detail on why each Health Connect permission is needed.
  `declarations.md` has the answers. Background reading is the one most often questioned.
- **Name and trademarks.** "FitNiti" hasn't been checked against trademark databases. Search the Play Store and your
  country's trademark registry before you commit to it publicly.
- **Before each release**, check whether a change affects the Data safety form or the privacy policy, for example
  new data sent anywhere, or a new SDK.
