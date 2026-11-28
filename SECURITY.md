# Security

## Keys and secrets

- No keys, tokens, passwords or service account files in the code or in git history.
- `google-services.json`, service account files and `.env` files stay out of git.
- If a secret is committed, treat it as leaked: revoke it and tell the lead developer. Deleting the file is not enough.

### Test accounts for the local emulators

`fixtures/` has test accounts (8 drivers, 2 merchants, 1 admin) with one shared password written in the repository, `driverbreak-test`, and a README that lists them. This is not an exception to the rule above, because that password protects nothing:

- It is a dummy value for the local emulators, like `password123` in `web/e2e/support/seed.ts`. The emulators hold only fictional data and forget it when they stop.
- `fixtures/seed-emulators.mjs` refuses to run unless `FIREBASE_AUTH_EMULATOR_HOST` and `FIRESTORE_EMULATOR_HOST` are set and point to `localhost`, `127.0.0.1` or `::1`, and the project starts with `demo-`, which never reaches a real project. It uses the emulators' `owner` token and no credential. CI tests these refusals.
- The emails use the reserved `.test` domain. The admin account is only ever created by this seed, in the emulator, never from the app.
- `TEST_ACCOUNTS_PASSWORD` replaces the password. Never create these accounts or reuse this password in a real project.

## Firestore rules

Access is denied by default. Each rule below has tests for both allowed and denied cases.

- A user can only edit their own profile. A driver or a merchant can only read their own profile.
- The admin can read every profile, to see the owner's name and email before validating a restaurant. The admin cannot create, edit or delete another user's profile.
- A user chooses `driver` or `merchant` when creating their profile. The client can never set `admin` or change `role` afterwards.
- The client can never write `qrToken` or `qrTokenIssuedAt`. Only Cloud Functions do.
- A merchant can only edit their own restaurant and cannot change `validated`. A new restaurant always starts with `validated` set to false.
- Drivers only see validated restaurants with an active offer.
- Only the admin can validate a restaurant.
- Visits are created only by the scan Cloud Function. No client can write or delete a visit.
- A driver can read only their own visits (`driverUid`). A merchant can read visits, and count them, only for a restaurant they own. That count is what the merchant dashboard shows (#10). Firestore applies the same rule to a count query and to a document read, so the rules cannot allow the count while hiding the documents. The dashboard requests only the count. Listing every visit, or counting visits for someone else's restaurant, is denied. The admin can read every visit.

The admin role is assigned manually, never from the app.

Security rules are not the only check: Cloud Functions verify the caller's identity and role themselves.

## Driver QR code

- The QR code holds a random token, never the uid or email.
- The token is generated with a cryptographically secure random source.
- The token can be regenerated if it leaks, which invalidates the previous one.
- Scan verification happens only in the Cloud Function.
- `issueQrToken` issues at most one token per driver every 60 seconds. It stores the time of the last issue in `qrTokenIssuedAt` on the profile and rejects an earlier call with `resource-exhausted`, without changing the token. The check and the write run in one transaction, so concurrent calls cannot both pass. This stops a stolen session or a client bug in a loop from invalidating the driver's code over and over. A driver without a stored issue time, such as a new driver, always gets a token.
- App Check is not enforced on the callable functions yet. It needs App Check set up in the app and debug tokens for the emulators, and is left for a separate issue.

## Location data (GDPR)

- Location is collected only after the driver activates the search, and stops when the search ends.
- Driver location is used to find nearby restaurants and is not stored. No Firestore collection holds it.
- Never log location or send it to analytics or third parties.
- The hand-off to navigation passes only the restaurant's name and position to the driver's navigation app, never the driver's position. The chosen app's package name is the only thing stored, on the phone.
- Any change to what is collected, stored or shared needs the lead developer's approval and an updated privacy policy.

## Android permissions

- Request only what a feature needs, when the driver uses that feature, and explain why.
- Prefer foreground location. Do not request background location unless the lead developer has approved it.
- The expected permissions are location, microphone, notifications for the search notification, camera for merchant scanning, and display over other apps. The app also declares the normal foreground-service permissions `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_LOCATION`, `FOREGROUND_SERVICE_MICROPHONE` and `FOREGROUND_SERVICE_SPECIAL_USE`. They are granted at install and show no dialog. `ACCESS_BACKGROUND_LOCATION` is not requested.
- `FOREGROUND_SERVICE_LOCATION` and the `location` service type are for `SearchLocationService`, approved by the lead developer on 2026-11-16 in #30 (see [ARCHITECTURE.md](ARCHITECTURE.md#search-behind-a-navigation-app)). It keeps the driver's search receiving positions while Waze or Google Maps is in front. Without it, Android gives a "while in use" app no positions once none of its screens is visible.
  - The driver's activation, on screen, is the only thing that starts it.
  - It stops, and removes its notification, as soon as the search ends: stopped, offer accepted, search error, location turned off, permission lost, no fresh position, or the session ends. That holds while the app is in the background too. It does not restart after process death or at boot.
  - Its notification says the position is used to find a partner until the search ends. From Android 13, Android shows it only once the driver allows notifications (`POST_NOTIFICATIONS`, see below). Without it, Android hides the notification from the drawer and still lists the running service in the task manager.
  - The service itself does not read, store or send location. Positions reach the search the same way as when the driver home is on screen.
- `FOREGROUND_SERVICE_SPECIAL_USE` is for the bubble's overlay service. That service does not use location.
- `FOREGROUND_SERVICE_MICROPHONE` and the `microphone` service type on `SearchLocationService` were approved by the lead developer on 2026-11-28, for #89. The permission is normal: granted at install, with no dialog. The service adds the `microphone` type only when `RECORD_AUDIO` is already granted, together with `location`, and it is started while the app is still in front, on the driver's activation. The type is meant to keep the microphone available after the app hides. A spoken "oui" or "non" while the app is hidden, on a real phone, is pending and not done. Issue #89 stays open for that check. Without `RECORD_AUDIO`, the type stays `location` only, so a refusal cannot make `startForeground` fail, and the search and the bubble's ✓ and ✗ still run. The type stays for the whole search because the app hides as soon as the search starts, before an offer exists, and Android will not add the microphone type once the app is in the background. The type does not open the microphone. The recognizer still does that only while an offer waits for "oui" or "non". What it hears is still not stored, logged or sent. The search notification keeps saying that location is in use: the microphone is not open for the whole search, and the status-bar indicator shows while the recognizer is listening. Granting `RECORD_AUDIO` in settings during a search leaves the type at `location` until the next search.
- Justify any new permission in the pull request.
- The microphone (`RECORD_AUDIO`) is asked when the driver starts a search, in the same dialog as location when that is missing too, and at most once per session so a refusal is not asked again on every tap. It is used only while an offer waits for "oui" or "non". What the recognizer hears is matched against those answers and is not stored, logged or sent by the app. Denying it leaves the ✓ and ✗ buttons.
- Notifications (`POST_NOTIFICATIONS`) were decided by the lead developer on 2026-11-16, in #64. They are a runtime permission from Android 13 (API 33) only. They exist so the driver sees, in the drawer, that location is in use for the whole search: the notification of `SearchLocationService`, shared with the bubble's service. The app posts no other notification.
  - They are asked when the driver starts a search, on API 33 and up, in the same dialog as location and the microphone when those are missing too, and at most once per session so a refusal is not asked again on every tap. Below API 33 nothing is asked, and the notification shows without a permission.
  - The answer never gates the search. Refusing starts the search as before, with the notification hidden and the service still running and stopping with the search. Only location gates it.
  - The driver home says the notification shows that location is in use until the search ends. The notification holds no position, restaurant or account data.
- The camera (`CAMERA`) is asked when the merchant opens the scan screen. It is used only to read the driver's QR code. The image is not stored, logged or sent. Only the token is sent to `scanDriverQr`. A phone without a camera can still install the app. Denying the camera leaves the scan screen with no way to read a code.

## Crash and error reports

The lead developer approved this collection on 2026-11-10. The privacy policy is [docs/PRIVACY.md](docs/PRIVACY.md).

Release builds send reports to Google Firebase Crashlytics, in the Firebase project from `google-services.json` (that file stays out of git). Debug builds set `firebase_crashlytics_collection_enabled` to false and do not upload. They keep the `FirebaseCall` logcat line.

What a release build sends:

- Uncaught crashes. Before the crash is handed to Crashlytics, the throwable is replaced. The replacement message is the exception type, the Firebase code when there is one, and the cause type. Stack frames are copied from the original throwable. On API 30 and above, Crashlytics also records Application Not Responding traces as stack traces. That collection is part of the SDK. It was not given its own test.
- Non-fatal records only for `AppError.UNKNOWN` from `firebaseCall`, with that same text and those stack frames. Expected failures, such as a wrong password, a network outage or a rejected QR code, are not sent.
- If the cause is an `IOException`, its message is included, because it only describes the connection. No other exception message is included.
- The device context Crashlytics attaches on its own: app version, operating system, device model and an installation id.

The app does not call `setUserId`, `setCustomKey` or `log`. Google Analytics is not a dependency, so there are no breadcrumb logs.

What a report must not include:

- Location, speed or any position.
- Email addresses, names, account ids, passwords, tokens or QR codes.
- Offer text, restaurant addresses or anything else the user typed.
- The original exception message, except an `IOException` cause as above.

R8 mapping files stay on the machine that built the release. They are uploaded only when that build is run with `-Pdriverbreak.uploadCrashlyticsMapping=true`. Without the mapping file, stack frames and app class names in the summary stay obfuscated. `ReportedFailure` itself is kept, so the report type name stays readable. Platform and Firebase exception names are not obfuscated. The release crash path and an R8 build were not exercised on a device.

## CI runner

The CI jobs run on a self-hosted runner, the lead developer's Mac (see [TESTING.md](TESTING.md#ci-runners)). A job runs with the access of that user account, so whoever can change the workflow or the code it builds can run commands on the Mac.

- The repository stays private. A self-hosted runner must never serve a public repository.
- Pull requests from forks must never run on this runner. Keep "Run workflows from fork pull requests" turned off in Settings > Actions > General (off on 2026-11-12, checked with `gh api repos/elotmanik/driver-break/actions/permissions/fork-pr-workflows-private-repos`). The workflow also skips every job of a pull request whose branch comes from another repository, unless it runs on `ubuntu-latest`.
- Do not add `pull_request_target` or other triggers that run code from a fork with this repository's permissions.
- The runner is registered for this repository only, with the `driver-break` label. Jobs get no secrets, and the workflow token stays read-only (`permissions: contents: read`).

## Reporting

Report a security problem privately to the lead developer, not in a public issue.
