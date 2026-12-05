# Google Play playbook (any FaradayMicrosystems app)

The repeatable path from "it builds" to "it's on the Play Store". Truckie went first; for a new app,
copy the bits marked **copy**. Written 2 December 2026; Play changes its rules often, so trust the
Console's own wording where it differs.

## The shape of it

```
GitHub push ──CI──> signed AAB ──service account──> Play track
  experimental  ─────────────────────────────────>  Internal testing (you, instantly)
  main          ─────────────────────────────────>  Closed testing (12+ testers)  ─┐
                                                     after 14 days: apply for       │
                                                     production access ─────────────┘
                                                     then main -> Production (as a draft you send for review)
```

## One-off, per developer account (Aurora)

1. **Account type.** Personal accounts created after 13 Nov 2023 must run a **closed test with at
   least 12 testers opted in for 14 days in a row** before "Apply for production" unlocks. This is per
   app, so every new app needs its own 14 days. Organisation accounts skip it but need a D-U-N-S number.
2. **Identity and contact** verified in Play Console > Settings (developer email, phone, address).
   The developer email shows publicly on every listing, so use a work address, not a personal one.
3. **One public home for privacy policies.** Every app needs a privacy policy at a public URL, and
   these repos are private. Recommended: one public repo `FaradayMicrosystems/privacy` with GitHub
   Pages on, one page per app (`/truckie/`, `/next-app/`). Reason: one place, free, never expires,
   and nothing private in it.
4. **Service account for CI uploads** (one for all apps):
   1. console.cloud.google.com: create a project (e.g. `play-uploads`), enable **Google Play Android
      Developer API**.
   2. IAM > Service accounts > Create (`github-play-upload`). No Cloud roles needed.
   3. Its **Keys** tab > Add key > JSON. A file downloads; this is a password, keep it out of chats and repos.
   4. Play Console > **Users and permissions** > Invite new user > the service account's email.
      Under **App permissions**, add each app and tick: *Release apps to testing tracks*, and
      (once you trust it) *Release to production*. Leave account-wide admin off.
   5. In each app's GitHub repo: Settings > Secrets and variables > Actions > New secret
      `PLAY_SERVICE_ACCOUNT_JSON`, paste the whole JSON file.
   (If Google says key creation is blocked by an organisation policy, the project sits under a
   Workspace organisation; make the project with no organisation, or ask the admin.)

## Per app: code (copy)

- `applicationId` = `app.<name>`, `targetSdk` = the API level Play currently requires (36 in 2026).
- A `play` build type (see Truckie's `app/build.gradle.kts`): same upload key, `PLAY_BUILD = true`,
  no GitHub token, no self-updater.
- `app/src/play/AndroidManifest.xml` removes anything Play restricts that the GitHub APK uses:
  `REQUEST_INSTALL_PACKAGES`, non-disability **Accessibility services**, and (if ever used)
  `QUERY_ALL_PACKAGES`, `MANAGE_EXTERNAL_STORAGE`, SMS/call log permissions.
- CI (`.github/workflows/android.yml`): build `:app:bundlePlay`, then the two steps
  **Pick Google Play track** and **Upload to Google Play**. Change `packageName`. versionCode is the
  GitHub run number, so never upload a locally built AAB after CI has uploaded (Play refuses a lower number).
- Signing: the permanent key in `signing/` is the **upload key**; Play keeps the real app signing key
  (Play App Signing, chosen when the app is created). If the upload key ever leaks or is lost,
  Play Console > App integrity > request upload key reset. Nothing is lost for users.

## Per app: Play Console (Aurora)

1. **Create app**: name, default language, App, Free/Paid (Free can never become paid later).
2. **First upload by hand**: the API can't create an app's first release. Download the newest
   `-play.aab` from GitHub Releases, Testing > Internal testing > Create release > upload > Roll out.
   After that, CI does every upload.
3. **App content** (Policy > App content): privacy policy URL, ads, app access, content rating,
   target audience, data safety, plus any permission declarations. Each app keeps its answers in
   `docs/google-play/store-listing.md`, ready to paste.
4. **Store listing**: short and full description (same file), 512x512 icon, 1024x500 feature
   graphic, 2 to 8 phone screenshots.
5. **Closed testing** (personal accounts): Testing > Closed testing > Create track (or use the default
   "Closed testing - Alpha", which is what CI's `alpha` means). Add testers as a Google Group or an email
   list, share the opt-in link, and make sure 12+ stay opted in for 14 days. Then push to `main`
   (on Aurora's order) or roll out an internal build to the closed track by hand.
6. **Apply for production** (Dashboard) once the 14 days are up. Google asks a few questions about
   the test (how you found testers, what feedback changed). Answer honestly; approval usually takes days.
7. **Production**: set repository variable `PLAY_MAIN_TRACK` = `production`. From then on a `main`
   build lands in Production as a **draft**: open Publishing overview, check, **Send for review**.
   Start with a staged rollout (e.g. 20%) if users matter; first reviews take from hours to a week.

## Gotchas we already hit

- **Android Auto** only lists Play-installed apps; car screens get a manual quality review that
  blocks open testing and production, but not internal or closed testing.
- **Foreground service declarations** need a short screen-recording video link (unlisted YouTube is fine).
- A Play install and a GitHub APK of the same app can't update each other (different signing keys).
  Uninstall one before installing the other.
- Content rating "Everyone" is fine for tools. Target audience 18+ keeps the Families policy out of it.
