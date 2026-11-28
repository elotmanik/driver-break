# Testing

Integration tests are mandatory and run against the Firebase emulator. A feature without them is not done. The project uses stable, established tools only, with no Gherkin or Cucumber.

## Test tools

| Tests | Tools |
| --- | --- |
| Security rules | Jest with `@firebase/rules-unit-testing` |
| Cloud Functions (TypeScript) | Jest against the emulator |
| App and Firebase, Compose screens | JUnit 4 with `AndroidJUnitRunner` and Compose UI tests |
| Full journeys across apps | UI Automator on JUnit 4 |
| Web dashboard, unit and components | Vitest with Testing Library |
| Web dashboard, end to end | Playwright in Chromium, against the Auth and Firestore emulators |

## Expected coverage

- **Security rules:** one test per rule, covering both allowed and denied cases.
- **Cloud Functions:** the success case and each rejection, such as an unknown token, a regenerated token or an unauthorized caller.
- **Features:** at least one integration test per acceptance criterion that can be tested on an emulator.
- **Foundation:** sign-in, role selection, security rules and visit creation by scan.
- **Full journeys:** only the critical flows, such as the driver accepting an offer and the hand-off to navigation.

There is no percentage target. The list above is the requirement.

## Writing tests

- Tests run against the emulator only, never a real Firebase project.
- Each test sets up its own data and does not depend on another test.
- Test names describe the behavior, for example `merchantCannotChangeValidatedField`.
- Do not use fixed delays. Wait for a specific condition.

## Voice

Voice output and recognition sit behind an interface, with a fake for integration tests.

## Manual checklist on a real phone

An emulator cannot properly test these, so check them on a real phone when a pull request affects them:

- [ ] Real French voice announcement and "oui" or "non" answer, including with car noise
- [ ] The real Google sign-in screen
- [ ] The bubble and its ✓ and ✗ buttons over Waze and Google Maps
- [ ] After "Je cherche à manger", the app goes to the background, and the offer is announced by voice and answered with the bubble's ✓ or ✗, or with a spoken "oui" or "non", with only the bubble showing. A spoken answer while the app is hidden, on a real phone, is pending and not done (#89 stays open).
- [ ] Accepting an offer starts the route to the restaurant in Waze and in Google Maps, each chosen in turn
- [ ] The app staying alive on manufacturers that kill background apps

## Theme and tokens

The theme tokens (#82) are tested on both sides. On the JVM: `ThemeColorsResourceTest` compares `Color.kt` with `colors.xml`, `values-night/colors.xml` and `dimens.xml`; `ContrastTest` computes the WCAG ratios listed in [docs/THEME.md](docs/THEME.md); `ThemeTokensTest` checks the brand replaces the default violet and every type style is Roboto in sp. Instrumented: `ThemeResourcesTest` checks the compiled resources day and night, the XML DayNight theme and the absence of dynamic color; `ThemeFontScaleTest` checks the type styles and the offer's ✓ and ✗ at font scales ×1.3 and ×2.0: nothing is cut or shrinks, and text of 16 sp or less grows at least half as much as the scale (from API 34 Android enlarges large text less, so a display style barely grows at ×1.3); `BubbleFontScaleTest` checks the bubble's ✓, ✗ and disc hold their mark at ×1.3 and ×2.0, from a context at that scale, and the room left for the disc's shadow; `BubbleOverlayTest` samples the bubble's accept, decline, white rings and decline border against the same resources. It looks for the fills with a tolerance of 12, not 36: the pale decline is within 36 of a light wallpaper.

`BubbleOverlayTest.answeringHidesBothButtons` is flaky on the local API 37 emulator, on `main` too (1 run of 9 at 61e6091): the ✗ click lands 126 px below the button, where its accessibility bounds still are.

## Navigation hand-off

`NavigationHandoffJourneyTest` covers the hand-off with UI Automator. The navigation app is `FakeNavigationActivity`, declared for `geo:` places in `app/src/androidTest/AndroidManifest.xml`. It lives in the test APK, so Android treats it as another app, and it is written in Java because that process does not have the app's Kotlin runtime. The CI images do not reliably ship Waze or Google Maps, so their own URIs are covered by unit tests and checked on a phone.

## Running the tests

The Firebase emulators need Node.js 22 and Java 21.

| Tests | Command |
| --- | --- |
| Security rules | `cd firestore-tests && npm ci && npm test` |
| Emulator fixtures, their seed and the routes | `cd firestore-tests && npm ci && npm run test:fixtures`. Starts the Auth and Firestore emulators and runs `node --test` |
| Route tests, JVM | `./gradlew testDebugUnitTest --tests '*IdfRouteReplayTest'`. See [Route tests](#route-tests) |
| Route tests, instrumented | As the instrumented tests, with `-Pandroid.testInstrumentationRunnerArguments.class=com.elotmanik.driverbreak.driver.IdfRouteFlowTest`. The functions are not needed: `--only auth,firestore` is enough |
| Cloud Functions | `cd functions && npm ci && npm test`. Starts the Firestore emulator and runs Jest |
| Android unit tests and lint | `./gradlew testDebugUnitTest lintDebug` |
| Android instrumented tests | With an Android emulator running and the functions built (`cd functions && npm run build`): `firestore-tests/node_modules/.bin/firebase emulators:exec --only auth,firestore,functions --project demo-driver-break "./gradlew connectedDebugAndroidTest -Pdriverbreak.useFirebaseEmulator=true"` |
| Android ViewModel unit tests | `./gradlew testDebugUnitTest`. ViewModels run against fakes in `app/src/test/.../testing/` |
| Web dashboard checks and unit tests | `cd web && npm ci && npm run lint && npm run typecheck && npm test && npm run build` |
| Web dashboard end-to-end tests | `cd web && npx playwright install chromium`, once, then `npm run e2e`. Starts the Auth and Firestore emulators, then Playwright, which starts the Vite dev server in emulator mode |

`npm test` starts the emulators, runs Jest and stops them. Instrumented tests skip themselves unless the app is built in emulator mode.

## Sample data for the emulators

`fixtures/` holds fictional merchants around the Android emulator's default position, a fixed set of 111 fictional merchants in Arcueil, Gentilly, Cachan and Paris for real-phone checks (with a static map index, `fixtures/ile-de-france-merchants/merchants-map.html`), and test accounts (drivers, merchants and an admin) with an easy shared password, for signing in by hand on the local emulators. `fixtures/seed-emulators.mjs` loads them and refuses to run unless both emulator hosts are local and the project starts with `demo-`. **Test only, never use in production.** See [fixtures/README.md](fixtures/README.md). The other app tests, and the rules, functions and web tests, do not use it: each test sets up its own data. The [route tests](#route-tests) read the Île-de-France merchants and the routes built over them. The fixtures have their own integration test, `fixtures/test/fixtures.test.mjs` (`cd firestore-tests && npm run test:fixtures`), which CI runs in the security rules job: generator check, route generator check, seed refusals, seed run twice, a sign-in for each account through the Auth emulator REST API with its profile read back, and the driver search replayed under the rules, from the Mountain View point and from each Île-de-France search point.

## Web dashboard end-to-end tests

Specs in `web/e2e/` import `test` and `expect` from `web/e2e/support/fixtures.ts`, not from `@playwright/test`. That `test` clears the Auth and Firestore emulators before each test and fails a test when the page throws an uncaught error. `web/e2e/support/seed.ts` creates users, with an Auth account and a `users` profile, and restaurants with the Admin SDK, which bypasses the security rules. The tests share the emulators, so they run one at a time. Run `npm run e2e:playwright` instead of `npm run e2e` when the emulators are already running. In CI, a failed run uploads the `playwright-report` artifact, with the HTML report and traces.

## Automatic runs

All tests run automatically on every pull request, and a pull request cannot be accepted while they fail. The workflow is [.github/workflows/ci.yml](.github/workflows/ci.yml). It runs the security rule tests, the emulator fixtures test, the Cloud Functions build and tests, the web dashboard checks, unit tests, build and end-to-end tests, the Android build, unit tests and lint, and the instrumented tests against the Firebase emulators on Android emulators at API 30 and API 37. Where the jobs run is described in [CI runners](#ci-runners).

## CI runners

The jobs run on a self-hosted runner, the lead developer's Mac (Apple Silicon), labelled `self-hosted`, `macOS`, `ARM64` and `driver-break`. Its toolchain (JDK 21, Node 22, Playwright Chromium in `~/.ci-runner/ms-playwright`, the Android SDK in `~/.ci-runner/android-sdk` with the `google_apis` `arm64-v8a` images for API 30 and API 37.0) is installed by the `ci-runner-platform` repository, not by the workflow. On the Mac:

- The `actions/setup-*` and `gradle/actions/setup-gradle` steps are skipped: the runner's `.env` already provides `JAVA_HOME`, `ANDROID_HOME`, Node 22 on `PATH` and `PLAYWRIGHT_BROWSERS_PATH`.
- `.github/scripts/prepare-self-hosted-runner.sh` puts the runner's JDK 21 (`JAVA_HOME`) first on `PATH`, because the runner's `PATH` only has `/usr/bin/java` and `firebase-tools` runs `java` from `PATH`. It keeps the job's Gradle home, npm cache, Firebase emulator downloads and Android user home under `~/.ci-runner`, away from the developer's own `~/.gradle`, `~/.npm`, `~/.cache/firebase` and `~/.android`. The jobs that start the Firebase emulators fail early if one of their ports (9099, 8080, 5001, 4400, 4500) is taken, for example by a Firebase emulator started by hand from a checkout. The instrumented jobs do the same for their adb server port (5137) and emulator ports (5584, 5585).
- The web dashboard job uses that Node 22 and the Chromium already installed for Playwright. It does not run `playwright install`. On `ubuntu-latest` that step still installs Chromium with its system libraries.
- The instrumented tests do not use `reactivecircus/android-emulator-runner`, which would accept every SDK licence and update the runner's SDK. `.github/scripts/macos-emulator.sh` creates a fresh AVD in the job's temp directory from the installed `arm64-v8a` image, boots it on port 5584 and stops it at the end of the job, even after a failure. `ANDROID_SERIAL` keeps adb and Gradle on that emulator, and `ANDROID_ADB_SERVER_PORT` gives the job its own adb server, so emulators and phones the developer has connected are not used.
- `.github/scripts/clean-up-self-hosted-runner.sh` runs at the end of every job, even after a failure, a timeout or a cancellation. It stops what the job started: the Firebase emulators still listening on their ports, which were free when the job began, the Android emulator with its adb server and AVD, and the Gradle daemons of the job's Gradle home. It never touches the developer's adb server on port 5037 or `~/.gradle`. The web dashboard job calls it too, so its Auth and Firestore emulators are stopped the same way.
- There is one runner, so jobs queue and run one after the other, the two instrumented API levels included. `timeout-minutes` only counts from the moment a job starts. A new push to a pull request cancels its previous run; runs on `main` are not cancelled.

### Going back to GitHub-hosted runners

When the Mac is off, or the GitHub Actions minutes are available again, run the jobs on `ubuntu-latest`:

- **For every run:** set the repository variable `CI_RUNNER` to `ubuntu-latest`, with `gh variable set CI_RUNNER --body ubuntu-latest` or in Settings > Secrets and variables > Actions > Variables. Delete it, or set it to `self-hosted`, to come back to the Mac.
- **For one run:** Actions > CI > Run workflow, choose the branch and `runner: ubuntu-latest`, or `gh workflow run ci.yml --ref <branch> -f runner=ubuntu-latest`. The choice applies to that run only and wins over `CI_RUNNER`.

On `ubuntu-latest`, the workflow runs the steps it always ran there: `actions/setup-*`, freeing disk space, KVM, `npx playwright install --with-deps chromium` for the web dashboard, and `reactivecircus/android-emulator-runner` with `x86_64` images. Both runner kinds run the instrumented tests with `.github/scripts/run-instrumented-tests.sh`.

## Android versions

CI runs the instrumented tests on two emulators, Google APIs images with Play services: API 30, close to `minSdk` 26, and API 37, the newest Android. Run them locally on an emulator at either level.

`FusedLocationTrackerTest` and `DriverHomeFlowTest.turningLocationOffEndsTheSearchAndTheDriverCanRetry` were run on Google APIs emulators at API 26 and API 30 only. Both passed. API 27, 28, 29 and 31–36 were not run. CI runs the full instrumented suite on API 30 and API 37, and does not run it on API 26, so a break in the API 26 harness is not caught there.

The tracker still registers its receiver for `LocationManager.MODE_CHANGED_ACTION` with `ContextCompat.RECEIVER_NOT_EXPORTED`. On the API 26 run that flag is an app signature permission, and the system broadcast still arrived.

Below API 29 the harness turns location on and off with `settings`, because `cmd location` is not implemented before API 29. That path was run on API 26 only. It was not run on API 27 or 28. Below API 28 the harness grants the location permission with `pm grant`, because `UiAutomation.grantRuntimePermission` was added in API 28. GPS only is deliberate on that path: turning on the network provider makes Play services on the API 26 image cover the app with a consent dialog. API 29 and above keep `cmd location set-location-enabled`, which was run on API 30.

On API 29 and above, Play services can start `LocationOffWarningActivity` in its own task when that command turns location off while the app holds a request. This was seen on API 37 (Play services 26.11.36) in CI run 42507675032: the activity paused the driver screen and Compose reported no hierarchy in `DriverHomeFlowTest.turningLocationOffEndsTheSearchAndTheDriverCanRetry`. The same test passed on API 30 in that run. The shell user cannot disable the component (`pm disable-user` returns `SecurityException`). The harness polls `am stack list` until this app has stayed resumed for one second with no visible warning task, bounded by the 20 second instrumented-test timeout. A visible warning task is removed with `am stack remove`. On the local API 37 emulator that command leaves the task listed with `visible=false` and the previous screen resumed; a hidden task is not removed again. On the local API 30 emulator the same command drops the task. API 37 prints `RootTask id=` and `topResumedActivity=`. API 30 prints `Stack id=` and `mResumedActivity:`. Output with neither header fails the test. The API 26 path does not use this. After that wait replaced the fixed two-second watch, `DriverHomeFlowTest` and `FusedLocationTrackerTest` passed once on the local API 37 playstore emulator (4 tests; Play services 26.43.30 did not start the warning, so the test itself did not call `am stack remove`), once on the local API 30 emulator (4 tests), and once on the local API 26 emulator (4 tests). `am stack list` and `am stack remove` were checked on those API 37 and API 30 emulators by removing a Settings task.

On API 37, a System UI "isn't responding" dialog can sit above the bubble and become the accessibility root while the overlay window is still attached. CI sets `hide_error_dialogs` before the instrumented tests so that dialog is not shown, and `SystemDialogs.dismissNotResponding` answers Wait if one is already up. Crash and ANR stacks still go to logcat. This was seen on PR 47 before that harness landed (jobs 130143458783, 130165410513, and 130176343778).

On API 37, the accessibility bounds UI Automator reads for the bubble overlay can still show the old position right after `waitForIdle()`, though the window has moved. `BubbleOverlayTest.tappingTheIconDoesNothingAndDraggingItMovesTheGroup` polls the icon's bounds until they show the move, up to its 8 second timeout, then asserts as before. Reading them once failed that test on every run on the local API 37 emulator and in CI, including on `main`.

Espresso must be 3.7.0 or later. Compose UI tests pull in Espresso 3.5.0, which crashes every test on API 37 because `InputManager.getInstance` was removed, so `gradle/libs.versions.toml` declares a newer version.

## Search behind a navigation app

`SearchLocationServiceTest` covers the search with another app in front and no bubble (#30), with the real fused provider and the real location service. Waze or Google Maps is opened when installed, otherwise Home. The test checks:

- The service only starts on activation.
- New positions still reach the search, and it finds a new partner.
- Stopping the search, or turning location off, ends it and stops the service.

The harness allows notifications before each test (#64), so the notification is checked on every API level CI runs, with another app in front too. `DriverHomeFlowTest` answers the real notification request on API 33 and up: refused, the search still runs and the service stops with it; allowed, the notification shows during the search and goes when it ends. Below API 33 it checks that nothing is asked and the notification shows. Android kills the app when a granted runtime permission is revoked, so these tests run in name order with the refusal first, and skip themselves if an earlier class already allowed notifications. On API 30 the two API 33 tests skip themselves. `FusedLocationTrackerTest` keeps an activity open because it tests the tracker alone, without that service. On the local emulators, for #30:

- **API 30:** `SearchLocationServiceTest`, `BubbleBackgroundLocationTest`, `BubbleOverlayTest`, `BubblePermissionTest`, `FusedLocationTrackerTest`, `VoiceOfferPromptTest` and `DriverHomeScreenTest` passed in one run, 33 tests.
- **API 37:** the same classes ran once. Two failures: `BubbleBackgroundLocationTest`, fixed in the same change, and `BubbleOverlayTest.acceptSitsAboveTheIconAndDeclineSitsBelowIt`. A second run of `SearchLocationServiceTest`, `BubbleBackgroundLocationTest` and `BubbleOverlayTest` then passed, 10 tests.

The tests that need the Firebase emulators were left to CI.

## Hiding the app when the search starts

`HideAppOnSearchTest` (#78) shows the real driver home in a plain activity, not a Compose test rule, because the rule runs effects only when the test syncs with it, and the hide and the voice must run as in the app. It uses the real bubble and overlay permission, with a fake location source, partner search and voice. UI Automator taps the screen's test tags (`testTagsAsResourceId`). It checks:

- Tapping "Je cherche à manger" with the bubble allowed sends the app to the background, and the offer then shows on the bubble only.
- With the app hidden, the offer is announced, "oui" starts the route and ends the search, and "non" silences the offer on the bubble.
- Reopening the app during an offer shows the offer without the screen's ✓ and ✗, the bubble keeping its pair, and does not hide the app again. The bubble's details go while the driver home is on screen and come back when it leaves, the restaurant's name is on screen once, and the stop button is clear of the bubble on either edge and stops the search (#76).
- With location to ask for, the app hides only once the request is answered. The permission is granted beforehand so no dialog needs a tap.

Each test starts from Home. When `BubbleBackgroundLocationTest` ran just before and left Google Maps open, Maps came back in front of the hidden app, and on the local API 37 emulator UI Automator missed a bubble button for its whole 15 second wait in 2 of 3 runs of the two classes, while a screenshot taken at the failure showed ✓ and ✗ drawn and the bubble model waiting for an answer. Starting from Home, the two classes then passed 3 runs out of 3.

`HideAppViewModelTest` (JVM) covers the same rules in `DriverHomeViewModel`: no hide while a permission dialog is still to show or without the bubble, one hide per search, and `announcedOffer` following the offer with no screen. These tests use a fake voice input. The search service's type while the app is hidden is `BackgroundMicrophoneTest` (#89). A spoken answer on a real phone is pending and not done. Issue #89 stays open.

## Microphone while the app is hidden

`SearchForegroundTypeTest` (JVM) checks the service types: `location` only below API 30, and on API 30 and above `location|microphone` only when `RECORD_AUDIO` is granted. Without it the type stays `location`, which is what keeps `startForeground` from throwing on API 34 and above and stopping the search.

`BackgroundMicrophoneTest` uses the real search service, the real bubble and a fake location source, partner search and voice. It runs in name order, before the classes that grant `RECORD_AUDIO`. Revoking a granted runtime permission kills the app, so the refusal cannot be reset during a run. It does not speak "oui" or "non", and it does not treat a missing `silencing record` line as proof: under instrumentation a recording can still start with Home in front even without the microphone type. A spoken answer on a real phone is pending and not done. Issue #89 stays open.

- While `RECORD_AUDIO` is still missing, refusing it in the ViewModel starts the search, the service is `location` only, and the bubble's ✗ silences the offer. If an earlier class already granted `RECORD_AUDIO`, this test is skipped: it would otherwise pass while checking the granted type. The bubble's ✗ in that situation is not this test.
- With `RECORD_AUDIO` granted, the service is `location|microphone` after the app has left the screen. The test checks that type. It does not record.

Local runs of this class were on API 37 only. API 30 and API 37 in the full suite come from CI.

Outside instrumentation, on emulator-5554 (API 37), the installed debug app was given `RECORD_AUDIO` and the overlay. It started the real search service and the real offer listener (the announcement, then the recognizer), showed the bubble, and left the screen. A temporary build that keeps the service `location` only, which is what main does, logged `App op 27 missing, silencing record` while the app was in the background. The attribution chain names `com.google.android.tts` and then this app. The same steps with the microphone type (`appliedForegroundType=136`, location and microphone) reached listening and did not log that line. This is not a spoken "oui" or "non". The check on a real phone is pending and not done.

## Route tests

Simulated drives over the 111 fictional Île-de-France merchants (#71). `fixtures/generate-routes.mjs` builds them from `fixtures/ile-de-france-merchants/merchants.json` into `fixtures/ile-de-france-routes/` (`routes.json` and one GPX track per drive), with the partner expected at each point. See [fixtures/README.md](fixtures/README.md#simulated-drives-over-the-île-de-france-merchants). A Gradle task, `syncRouteFixtures`, copies `merchants.json` and `routes.json` into the JVM test resources and the test APK's assets, so the tests read the files of the repository. No real GPS, no network and no real Firebase project.

`IdfRouteReplayTest` (JVM, in the Android unit test job) replays every drive into `DriverHomeViewModel` through `FakeLocationTracker`. The partner search is the app's own `PartnerSearch` over the 111 merchants in memory (`FixturePartnerSearchRepository`), with the geohash ranges and the `validated` and `offerActive` filters of the Firestore query. Time is the test scheduler's, so the 30 s and 180 s position limits pass without waiting. It checks:

- The routes were built around the app's constants (`PartnerSearchLimits`, `PositionFreshness`, `CarMotion`), and the app's search finds the generator's expected partner at every route point.
- Across Cachan, Arcueil, Gentilly and Paris, every fix shows the nearest eligible partner 200 to 500 m away, with its name, offer and parking, or no partner. Where merchants of two communes are in the band, the nearest wins.
- Entering the band announces the partner once; closer or farther in the band keeps the same offer; leaving shows no partner. Coming back into the band unanswered announces it again; declined or expired, it comes back silent for the rest of the search, and a new search offers it again.
- In the Alésia cluster, one partner, the nearest in the band (`paris-05`), with three eligible merchants under 200 m and a pending one ignored. At a strictly equal distance, a twin at the same position, the smaller id wins.
- 200.0 and 500.0 m are in the band, 199.9 and 500.1 m are not. The points are on their bound to 1e-7 m, not to the last bit of a double, so the `<` against `<=` comparison at exactly 200.0 is left to `PartnerSearchTest.includesTheEdgesOfTheBand`, which injects the distance.
- At 25 m/s the search goes on: a query every second fix (50 m or more), each offer announced once while it stays the result, and a first fix 30 s old is not searched from.
- Stopped (0 and 0.99 m/s, under `CarMotion`'s 1 m/s) and GPS jitter under 50 m: no new query, the same offer, the search goes on. A fix fixed before the one in use is ignored. A 60 m jump queries again and the result follows.
- A 60 s tunnel goes back to finding the position after 30 s and queries again at the same place when fixes return. With no fix for 180 s, the search ends with the timeout message.
- Without the precise location permission the search does not start and says why; losing it during the drive ends the search.
- A merchant with its offer off or not validated is never proposed, even when it is the nearest in the band; alone in the band, or with only an eligible merchant under 200 m, there is no partner.

`IdfRouteFlowTest` (instrumented, in the existing instrumented jobs) seeds the Firestore emulator with every fixture merchant within 600 m of its points, whatever their status: more than the 500 m radius, so the same as seeding all 111 for those points, and shorter on the self-hosted runner. It sends the points with `MockLocation`:

- On the driver home: the Arcueil search point shows its partner with its offer and parking, a point where only `paris-11` (offer off) is in the band shows no partner, and the Alésia center shows `paris-05` and none of the closer or pending merchants.
- With the app behind Waze, Google Maps or Home and no bubble (#30), without background location: the search finds the Maison-Blanche partner, then no partner, from new fixes, and the location service stops with the search.

A real phone, real GPS and car noise stay in the manual checklist (#31). The accuracy of a fix is not read by `FusedLocationTracker`, so no test filters on it, and there is no speed mode or result limit to test.

On the local emulators, `IdfRouteFlowTest` and `PartnerSearchFlowTest` passed once on API 30 (`ci_api30`) and once on API 37 (`Medium_Phone_API_37.0`), 3 tests each, against the Auth and Firestore emulators.

## Diagnosing instrumented test failures in CI

When an `android-instrumented` job fails:

1. Open the **Run instrumented tests** step, or **Run instrumented tests on the self-hosted runner** on the Mac. After the Gradle run it prints the last 120 logcat lines tagged `FirebaseCall`, `FirebaseFunctions` or `AndroidRuntime`, or containing `ANR`. That is usually enough for a Firebase, crash or ANR failure.
2. Download the `instrumented-test-results-api<level>` artifact for the failed API level. It contains:
   - `logcat.txt` — the full logcat captured after the tests
   - `app/build/reports/androidTests/` — HTML reports
   - `app/build/outputs/androidTest-results/` — raw results

The workflow always uploads that artifact on failure. Failed Firebase calls in debug builds, including the CI instrumented tests, log under the `FirebaseCall` tag: exception type and code, never message text, plus stack frames when the error is unexpected. That logging does not run in release builds. Release builds send the same text to Crashlytics for unexpected failures and for crashes. See [SECURITY.md](SECURITY.md). Debug builds keep Crashlytics collection off.
