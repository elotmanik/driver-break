# Architecture

Update this file in the same pull request whenever the structure changes.

## Module layout

```
app/                  Android app (Kotlin, Jetpack Compose)
functions/            Cloud Functions (TypeScript)
web/                  Web dashboard for the admin and merchants (React, TypeScript)
firestore-tests/      Security rule tests (Jest), and the npm scripts that test fixtures/
fixtures/             TEST ONLY sample data and seed for the local emulators (#65, #66)
firestore.rules       Firestore security rules
firestore.indexes.json
firebase.json         Firebase and emulator configuration
.firebaserc           Firebase project alias, demo-driver-break by default
gradle/               Gradle wrapper and version catalog (libs.versions.toml)
.github/workflows/    CI, run on every pull request
.github/scripts/      CI helper scripts for the self-hosted Mac runner
docs/                 Product documentation
```

`fixtures/` is not part of the app. It holds fictional merchants around the Android emulator's position and test accounts, with a seed that only writes to the local emulators of a `demo-*` project. It follows the Firestore structure below without adding fields: the extra sample data (category, hours, rating, reviews, avatars) stays in its files. See [fixtures/README.md](fixtures/README.md).

The default Firebase project is `demo-driver-break`. A `demo-` project only ever reaches the local emulators, so nothing in the repository points at a real project. The real project and its `app/google-services.json` are set up outside git.

The web dashboard in `web/` is built and tested in CI, and runs locally against the emulators as described in [README.md](README.md#web-dashboard). It is not hosted or deployed. It uses React, Vite and TypeScript, with Vitest and Testing Library for unit tests and Playwright for end-to-end tests:

```
web/
  src/main.tsx            Entry point: initializes Firebase, then renders App
  src/App.tsx             Router, auth and profile providers
  src/routes.tsx          Routes, sign-in guard and role guards
  src/core/auth/          Firebase Auth sign-in state, sign-in page
  src/core/profile/       The caller's users/{uid} profile and role
  src/core/ui/            Shared layout, loading and error states, French messages
  src/admin/              Admin pages under /admin/*
  src/merchant/           Merchant pages under /merchant/*
  src/firebase.ts         Firebase JS SDK, Auth and Firestore only
  src/firestoreNames.ts   Collection and field names
  e2e/                    Playwright tests, shared helpers in e2e/support/
```

- `firebase.ts` reads the `VITE_FIREBASE_*` variables documented in `web/.env.example`, and refuses to start when one is missing. With `VITE_USE_FIREBASE_EMULATOR=true`, it ignores them, uses the `demo-driver-break` project and connects to the Auth (9099) and Firestore (8080) emulators from `firebase.json`. The real config lives in `web/.env.local`, outside git.
- Sign-in and role routing are described in [web/README.md](web/README.md), the admin's restaurant validation page in [web/src/admin/README.md](web/src/admin/README.md), and the merchant dashboard in [web/src/merchant/README.md](web/src/merchant/README.md).
- `firestoreNames.ts` mirrors `core/firebase/FirestoreNames.kt` and `functions/src/firestoreNames.ts`. Its unit test reads both and fails when they differ.

Android package: `com.elotmanik.driverbreak`, organized by feature:

```
com.elotmanik.driverbreak
  core/        Shared code: Firebase access, models, navigation
  account/     Sign-in, role selection, driver QR code
  driver/      Activation, search, voice, bubble, navigation hand-off
  merchant/    Sign-up, dashboard, QR code scan
```

Driver and merchant code must not depend on each other. Anything both need goes in `core/`.

In `core/`:

- `core/firebase/FirestoreNames.kt` holds every collection and field name. `functions/src/firestoreNames.ts` mirrors it for Cloud Functions.
- `core/firebase/FirebaseSetup.kt` initializes Firebase and, in emulator mode, connects to the local emulators.
- `core/model/` holds the Firestore models (`UserProfile`, `Restaurant`, `Visit`, `UserRole`).
- `core/data/` holds `AuthRepository`, `UserProfileRepository` and `Outcome`, the result type repositories return instead of throwing. `firebaseCall` turns a Firebase exception into that result. In a debug build it writes the exception type and Firebase code to logcat. In a release build, an unexpected failure (`AppError.UNKNOWN`) is also sent to Crashlytics as a non-fatal report with that same text and the stack frames, and uncaught crashes are sent the same way. The original exception message is not sent. See [SECURITY.md](SECURITY.md). The merchant dashboard repository lives in `merchant/dashboard/` and the visit scan repository in `merchant/scan/`, so driver code does not depend on them.
- `core/navigation/` holds `AppRoot` and `RootViewModel`, which pick the screen from the sign-in state and the profile's role: sign-in, role selection, or the driver, merchant or admin home. `SessionScope` gives each session (a signed-in uid, or signed out) its own ViewModel store, so no screen keeps the previous user's state.
- A missing profile only sends the user to role selection once the server confirms it. A cache-only answer, such as offline on a new phone, keeps the app loading.
- `core/geo/Geo.kt` holds the geohash encoding, the GeoFire query bounds and distances, used by the driver search and the merchant sign-up.
- `core/ui/theme/` holds the Material 3 theme (#82): `Color.kt` (petrol brand, light and dark tokens, the fixed `ActionTokens` for accept and decline, the theme-independent `OverlayTokens` for the bubble), `Type.kt` (Roboto, the Material 3 scale in sp) and `Theme.kt` (`DriverBreakTheme`, no dynamic color). `res/values/colors.xml` and `res/values-night/colors.xml` hold the same values for the XML window theme `Theme.DriverBreak` (`Theme.Material3.DayNight.NoActionBar`), the bubble and the notification. See [docs/THEME.md](docs/THEME.md).
- `core/AppContainer.kt` creates the repositories once. ViewModels get them through `appViewModelFactory`.

In `account/`:

- `signin/`: email and password sign-in or account creation, and Google sign-in through Credential Manager. The Google button only appears when the build has a Google client ID, which comes from `google-services.json`.
- `role/`: first-launch choice between driver and merchant, which creates the `users` profile.
- `qr/`: the driver's QR code, drawn from the `qrToken` on their profile, and the button that regenerates it. Opened from the driver home.

In `driver/`:

- `home/`: the driver's landing screen, with the "I'm looking for food" button that starts the search. Tapping it asks, in one system dialog, for what is missing: location, which alone gates the search, the microphone, and on API 33 and up notifications (#64), through `NotificationPermission`. The microphone and notifications are asked at most once per session (`DriverHomeViewModel`, `AskingPermission`), and refusing them still starts the search. The screen says the notification shows that location is in use until the search ends. Once a position arrives, the screen shows the nearest partner, or that none is in the 200 to 500 meter band. While the search is on and the driver has not allowed the bubble, the screen explains why and opens the system "display over other apps" screen. Once the search actually starts, after any permission dialog, and the bubble is allowed, the screen sends the app to the background with `moveTaskToBack` (#78): the driver is back on Home or the navigation app, and only the bubble shows the offer and its ✓ and ✗ buttons. `DriverHomeUiState.Searching.hideApp` asks for it once per search, and `onAppHidden` clears it, so reopening the app does not hide it again. Without the bubble, the screen stays: it is the only place for the buttons and for allowing the bubble.
- `search/`: finds that partner. The Firestore query filters `validated == true`, `offerActive == true` and a `location.geohash` range (the composite index). The ranges cover the 500 meter radius; the 200 meter minimum and the exact distance are applied to those documents. The driver's position is not stored or logged. A fix that has not moved 50 meters does not start another query. Voice (#6) announces the result. The bubble (#7) is what stays on screen over other apps.
- `location/`: `LocationTracker` and its Play services implementation, `FusedLocationTracker`. `updates()` is a cold flow: the device is asked for its location only while it is collected. `DriverHomeViewModel` collects it only during an activated search. `SearchLocationService` is the foreground service of type `location` that keeps that search receiving fixes while Waze, Google Maps or any other app is in front, with or without the bubble (decided in #30, see [Search behind a navigation app](#search-behind-a-navigation-app)). When `RECORD_AUDIO` is granted it is also type `microphone`, which is meant to keep the microphone available after the app hides (#89, see [Microphone while the app is hidden](#microphone-while-the-app-is-hidden)). A spoken "oui" or "non" in that situation, on a real phone, is pending and not done. Without that permission the type stays `location` only. `ForegroundSearchLocation`, behind the `SearchForeground` interface, starts it when the activated search starts on screen, and turns its `active` flag off when the search ends. The service stops itself on that flag, after `startForeground`, and removes its notification, `SearchNotification`, which the bubble's service shares. From API 33 the notification shows only once the driver allows notifications (`POST_NOTIFICATIONS`). `AndroidNotificationPermission` says whether to ask: on API 33 and up, while not granted. Below API 33 nothing is asked. Refused, the notification stays hidden and the service runs and stops as before (#64). Its channel, "Recherche d'un repas" (`driver_break_search`), replaces the bubble's former "Bulle de navigation" channel (`driver_break_bubble`), which the app deletes when it creates the new one. A cleared ViewModel stops it only if it still owns it, so a session switch does not end the next session's search. If Android refuses to start it, the search falls back to running while the driver home is on screen or the bubble is up, and the service is tried again when the screen returns. The request and the service stop when the search ends in any way (the driver stops it, accepts an offer, a search error, location turned off, the permission lost, no fresh position in time) or the session ends, including while another app is in front. Turning location off or a failed request ends the flow with a terminal update, which ends the search. Losing the signal does not, because updates resume when it returns: `LocationAvailability` is a best guess, so it is not used to end a search. Each position may include a speed. The speed is not stored or logged. It only decides whether the car is stopped.
- `voice/`: the voice announcement of an offer and the driver's answer. `VoiceOffer` is what is announced: name, distance, parking line and offer line, never the driver's position. The driver home builds it from the search result. `VoiceOfferHost`, always on the driver home, follows `DriverHomeViewModel.announcedOffer` and the voice state as they come, without waiting for the screen to redraw, so the announcement and the handling of the answer go on while the app is in the background (#78). The search service's microphone type is meant to keep a spoken "oui" or "non" available while the app is hidden (#89). That spoken answer, on a real phone, is pending and not done. The bubble's ✓ and ✗ work either way, including when the microphone was refused. `announcedOffer` is its own flow so that following it does not count as the screen watching the search. The host calls back once with accepted, declined or dismissed, then returns to hidden so a later search can announce the same restaurant again. `VoiceOfferPanel` shows the listening hint, and the ✓ and ✗ buttons only while the bubble is not allowed: with the bubble, they are the bubble's, so there is never a second pair on screen when the driver reopens the app. The restaurant's name is only in the driver home's title, with the distance (#76). `VoiceOfferPrompt` puts the host and the panel together for a single offer. The offer stays the same while the same partner is found again a few meters on, so the announcement is not restarted. A declined or expired partner stays on screen without being announced again until the driver starts a new search. `DriverHomeViewModel` asks for the microphone when the search starts, through `VoiceInput.shouldRequestMicrophone`. Only the location result gates the search. `VoiceOfferViewModel` speaks the French sentence built by `offerAnnouncement` from string resources, then listens up to twice for "oui" or "non". `VoiceAnswerParser` accepts natural variants such as "ouais" or "non merci", and ignores a sentence holding both. The ✓ and ✗ buttons work the whole time, including during the announcement, and the first answer wins: it stops the voice and the microphone and plays a short tone. With no answer after 30 seconds, the offer dismisses itself. A parking line that promises a spot, such as "place garantie", is announced as "stationnement souvent disponible" instead. Voice output, recognition and the tone sit behind `VoiceOutput`, `VoiceInput` and `AnswerSound`, implemented with `TextToSpeech`, `SpeechRecognizer` and `ToneGenerator` on the media stream, and replaced by fakes in `app/src/sharedTest/.../testing/FakeVoice.kt` in tests.
- `bubble/`: the floating bubble over Waze, Google Maps or any other app. `BubbleOverlayService` is a foreground service of type `specialUse`, the overlay. It posts the search's notification under the same id as `SearchLocationService`, so the driver sees one notification, and Android keeps it until both services have stopped. The service does not read location and does not restart after process death. Revoking the overlay tells the ViewModel, which hides the bubble. The search keeps running behind the location service, and only stops there when that service could not start and the driver home is not on screen. The window shows a drag-only icon. While an offer is waiting for an answer, a ✓ button sits above the icon and a ✗ button below it. ✓ and ✗ answer through `OfferAnswerListener` into `DriverHomeViewModel.onOfferAnswer`, which shares the voice prompt's outcome: ✓ starts the navigation hand-off, ✗ silences the partner on the bubble and the prompt for the rest of the search. Offer details are drawn only when the car is stopped, and not after a decline, nor while the driver home is on screen, which already shows them (`BubbleModel.driverHomeVisible`, #76). While the bubble is allowed, the searching driver home keeps its content clear of both edges, so the bubble does not cover its stop button at rest. At rest the icon sticks to the left or right edge, 16 dp out of the screen (`BubbleLayout`, #79). It starts on the right edge, and after a drag it goes to the nearest edge at the height where the driver dropped it. The buttons and the details line up on the visible part of that edge, and the details are at most 40% of the screen wide, so they stay clear of its center. The whole group stays between the status and navigation bars, and where a bar or a cutout is on the side, the icon stops against it.
- `navigation/`: the hand-off to the driver's navigation app. `DriverHomeViewModel.onOfferAccepted` is the one entry point for an accepted offer, from the voice prompt and the bubble: it ends the search, which stops the location request and removes the bubble, then calls `NavigationHandoff.startRoute` with the restaurant's name and position, never the driver's. `NavigationAppPicker` on the idle driver home lists the installed apps that open a `geo:` place (the manifest declares that intent in `<queries>`) and stores the driver's choice in the `navigation` shared preferences, on the phone only. `resolveNavigationTarget` opens the chosen app while it is installed, or the only app when there is one. With several apps and no installed choice, nothing opens: Android's default or chooser is not the driver's choice and would not start guidance, so the idle home asks the driver to pick one in the picker below the message. Every route intent is pinned to the app's package. `NavigationRoutes` builds the URI that starts guidance: `google.navigation:` for Google Maps, `https://waze.com/ul?...&navigate=yes` for Waze, and a named `geo:` place for any other app, or when the chosen app rejects its own URI. With no app, the home says to install Waze or Google Maps. `IntentNavigationHandoff` and `AndroidNavigationAppRepository` are replaced by fakes in `app/src/sharedTest/.../testing/FakeNavigation.kt`.

In `merchant/`:

- `MerchantHomeScreen` and `home/MerchantHomeViewModel` pick the merchant's screen from `dashboard/`'s `ownerUid` listener: loading, the sign-up form once the server confirms there is no restaurant, or the dashboard once there is one. An empty answer from the cache alone keeps the screen loading, with sign-out available. From a restaurant card, the QR scan (#11) replaces the dashboard until the merchant comes back.
- `dashboard/`: the merchant's restaurants, from an `ownerUid` query. Each one turns `offerActive` on or off, edits `offerText` (200 characters, one line) and shows the visit count. The count is an aggregate query on `visits` filtered by `restaurantId`. It does not download visit documents. Rules allow that read only when the caller owns the restaurant. A restaurant that is not validated yet says so: drivers still cannot see it. The count reloads when the dashboard is shown again, including when the merchant comes back from a scan.
- `restaurant/MerchantRestaurantRepository`: creates the restaurant with every field the rules require, `validated` false and `createdAt` the server timestamp.
- `signup/`: the restaurant sign-up form: name and address required, parking line and offer line optional, offer switch on by default. Lengths are cut to the rule limits. `AddressGeocoder` turns the address into the position and geohash the driver search uses. `AndroidAddressGeocoder` uses Android's `Geocoder`, which needs the network and a geocoding service on the phone; an unknown address or no answer is shown to the merchant and nothing is written. The document ID is chosen once per form, so a retry after a timeout writes the same restaurant. Tests replace the geocoder with `FakeAddressGeocoder` in `app/src/sharedTest/.../testing/FakeMerchant.kt`.
- `scan/`: the merchant points the camera at the driver's QR code. The code holds only the `qrToken`. `QrFrameDecoder` reads it with ZXing. `FunctionsVisitScanRepository` sends `{ qrToken, restaurantId }` to `scanDriverQr` and the screen shows the visit as recorded, or what the merchant can do when the function rejects it. The camera permission is asked on this screen. The picture is not stored or logged. The same code still in frame does not create a second visit or repeat an error: after a success, a rejection, or a code that is not a Driver Break code, it is ignored until it has been seen again and then left the frame. A camera that fails to start can be tried again. Opening the scan screen again is a new session and can record the same code. Debug builds also accept a code through `ScanCodeInjector`, so an emulator test can record a visit with no QR in front of the lens. The release build's injector does nothing.

## Search behind a navigation app

Decided by the lead developer on 2026-11-16, in #30.

The driver usually has Waze or Google Maps in front while looking for food, so the bubble (#7) and the voice announcement (#6) need the search to keep running with no Driver Break screen visible. The app only holds "while in use" location. #26 found that on API 34 the fused provider then gives the app no positions at all once nothing of it is on screen.

**Choice:** a foreground service of type `location`, `SearchLocationService`.

- It starts only when the driver activates the search ("Je cherche à manger"), on screen, and never on its own, at boot or after process death.
- It shows its required notification for the whole search. From Android 13, that notification is visible once the driver allows notifications, asked when the search starts (#64).
- It stops, and removes that notification, when the search ends in any way, including while the app is in the background.
- On Android 14 and up it needs `FOREGROUND_SERVICE_LOCATION`, with `FOREGROUND_SERVICE` on every version. Both are normal permissions, granted at install.
- Location stays "while in use": a location service started from the foreground keeps the location the driver already allowed. `ACCESS_BACKGROUND_LOCATION` is not requested.

**Why:** the search keeps updating as the car moves, the driver can switch to a navigation app right after tapping the button, and no new location permission is asked. A `location` service is the type Android and the Play Store expect for an ongoing, user-started task that needs location. The notification tells the driver location is in use.

**Options not chosen:**

- Finding the partner once in the foreground before the driver switches apps, so the bubble only shows a result. The result would go stale as the car moves, and a driver who opens the navigation app right away would get nothing.
- Background location (`ACCESS_BACKGROUND_LOCATION`). The hardest for Play Store approval, a second permission screen for the driver, and against [SECURITY.md](SECURITY.md).

## Microphone while the app is hidden

The lead developer approved `FOREGROUND_SERVICE_MICROPHONE` and the `microphone` type on `SearchLocationService` on 2026-11-28, for #89. The rest of this section is how that approval is applied. It does not add any other permission.

Since #78 the app hides as soon as the search starts, when the bubble is allowed. Android then silences `RECORD_AUDIO` for an app that is not in front (`App op 27 missing, silencing record` on API 37), so a spoken "oui" or "non" was not heard. The bubble's ✓ and ✗ still worked. Whether the type below actually keeps that spoken answer heard, on a real phone, is pending and not done. Issue #89 stays open for that check.

**Choice:** `SearchLocationService` declares `foregroundServiceType="location|microphone"`. While the app is still in front, at the driver's activation, `startForeground` includes the microphone type only when `RECORD_AUDIO` is granted. The recognizer is unchanged: it runs only while an offer waits for an answer, and what it hears is not stored. Granting `RECORD_AUDIO` in settings during a search does not add the type until the next search: it is chosen when the service starts, and the app may already be hidden.

**Why:** Android allows a microphone foreground type to be added only while the app is in front. The offer arrives later, after the app has hidden, so the type has to be set at the start of the search and kept until the search ends. The type does not open the microphone. Without `RECORD_AUDIO`, the type stays `location`: on API 34 and above, `startForeground` with the microphone type and no `RECORD_AUDIO` throws and would stop the search.

## Cloud Functions

Callable functions in `europe-west1`, in `functions/src/`. The app calls them through `FirebaseSetup.FUNCTIONS_REGION`.

| Function | Caller | Does |
| --- | --- | --- |
| `issueQrToken` | Driver | Writes a new random `qrToken` (32 bytes, base64url) to the caller's profile and returns it. The previous token stops working. Rejects a call within 60 seconds of the last one with `resource-exhausted` (see SECURITY.md). |
| `scanDriverQr` | Merchant | Takes `{ qrToken, restaurantId }`. Checks the caller owns the restaurant and that it is validated, finds the driver holding the token, then creates the visit. Returns `{ visitId }`. |

Both check the caller's role from their `users` profile. `scanDriverQr` rejects an unknown or regenerated token with `not-found`.

### Firebase emulator mode

The debug build connects to the local emulators when built with `-Pdriverbreak.useFirebaseEmulator=true`. The emulator host defaults to `10.0.2.2`, the host machine seen from the Android emulator, and can be changed with `-Pdriverbreak.firebaseEmulatorHost=<host>` to `localhost` or `127.0.0.1`, the only other hosts the debug network security config allows. Without `google-services.json`, emulator mode uses the `demo-driver-break` project, and Firestore keeps its cache in memory only. Release builds never use the emulators and fail without `google-services.json`. Outside emulator mode, the app refuses to start without a Firebase app.

## Firestore structure

Use these collection and field names exactly. Changing them requires updating this file, the security rules and their tests in the same pull request.

### `users`

Document ID: the Firebase Authentication uid.

| Field | Type | Notes |
| --- | --- | --- |
| `uid` | string | Same as the document ID |
| `role` | string | `driver`, `merchant` or `admin` |
| `name` | string | |
| `email` | string | |
| `qrToken` | string | Random token, drivers only. Written only by Cloud Functions |
| `qrTokenIssuedAt` | timestamp | When `issueQrToken` last wrote `qrToken`, to limit rotations. Written only by Cloud Functions |
| `createdAt` | timestamp | |

Read access, decided in #48:

- A user reads their own profile.
- The admin reads every profile, to see who owns a restaurant before validating it.

### `restaurants`

| Field | Type | Notes |
| --- | --- | --- |
| `id` | string | Same as the document ID |
| `ownerUid` | string | uid of the merchant |
| `name` | string | |
| `address` | string | |
| `location` | map | `geopoint` (geopoint) and `geohash` (string) |
| `parkingInfo` | string | Keep it honest, for example "stationnement souvent disponible" |
| `offerText` | string | One free-form offer line |
| `offerActive` | boolean | |
| `validated` | boolean | Written only by the admin |
| `createdAt` | timestamp | |

### `visits`

| Field | Type | Notes |
| --- | --- | --- |
| `id` | string | Same as the document ID |
| `driverUid` | string | |
| `restaurantId` | string | |
| `scannedAt` | timestamp | |
| `scannedByUid` | string | uid of the merchant who scanned |

Written only by the scan Cloud Function.

Read access, decided in #2:

- A driver reads their own visits (`driverUid`).
- A merchant reads the visits of restaurants they own, which gives the dashboard count (#10) with a `restaurantId` query.
- The admin reads all visits.

### Indexes

`firestore.indexes.json` declares the composite index for the driver search: `validated`, `offerActive`, then `location.geohash`.

## Key flows

- **Search:** the driver taps "I'm looking for food" on the driver home, the app asks for the precise location permission if needed and gets the location, then queries validated restaurants with an active offer using the geohash, 200 to 500 meters away.
- **Hand-off to navigation:** the driver picks a navigation app on the home screen, once. When a partner is announced and the driver says "oui" or taps ✓, the search ends and the route to the restaurant starts in that app.
- **Dashboard:** the merchant turns today's offer on or off (`offerActive`), edits the offer line (`offerText`) and sees how many visits the scan function recorded for their restaurant. With no restaurant yet, the merchant signs it up.
- **Scan:** from a restaurant card, the merchant opens the scan screen, allows the camera and frames the driver's QR code. The app sends the token and that restaurant id to `scanDriverQr`. The function verifies the token and creates the visit. The screen confirms it, and the dashboard count includes it when the merchant comes back.
- **Merchant sign-up:** a new merchant fills in the restaurant form. The app geocodes the address and creates the restaurant with `validated` false. The merchant lands on the dashboard, where it is marked as waiting for validation, and drivers do not find it. The admin sets `validated` to true on the web dashboard (`/admin`), the mark goes away, and drivers find it while its offer is active.
- **First launch:** the user signs in, picks driver or merchant, and the app creates their profile. A driver lands on the driver home. A driver without a token gets one from `issueQrToken` the first time the QR code screen opens.

## Security rule details

On top of the rules in [SECURITY.md](SECURITY.md), `firestore.rules` enforces:

- Roles are read from the caller's `users` document. A signed-in user without a profile has no role and cannot read restaurants.
- `users`: a user reads only their own profile. The admin reads every profile (#48).
- `users`: the client writes only `uid`, `role`, `name`, `email` and `createdAt` on create, never `qrToken` or `qrTokenIssuedAt`, then only `name` and `email`. `createdAt` must be the server timestamp.
- `restaurants`: a merchant creates a restaurant with every field listed above, `id` equal to the document ID, `ownerUid` equal to their uid and `validated` false. They can then change only `name`, `address`, `location`, `parkingInfo`, `offerText` and `offerActive`, so they can never add other fields. The admin can change only `validated`.
- A merchant sees all their own restaurants, validated or not. The admin sees every restaurant.
- Driver queries must filter on `validated == true` and `offerActive == true`, or Firestore rejects them.
- No client can delete users, restaurants or visits.
