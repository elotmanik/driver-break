# Testing

Integration tests are mandatory and run against the Firebase emulator. A feature without them is not done. The project uses stable, established tools only, with no Gherkin or Cucumber.

## Test tools

| Tests | Tools |
| --- | --- |
| Security rules | Jest with `@firebase/rules-unit-testing` |
| Cloud Functions (TypeScript) | Jest against the emulator |
| App and Firebase, Compose screens | JUnit 4 with `AndroidJUnitRunner` and Compose UI tests |
| Full journeys across apps | UI Automator on JUnit 4 |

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
- [ ] The app staying alive on manufacturers that kill background apps

## Running the tests

The Firebase emulators need Node.js 22 and Java 21.

| Tests | Command |
| --- | --- |
| Security rules | `cd firestore-tests && npm ci && npm test` |
| Cloud Functions | `cd functions && npm ci && npm test`. Starts the Firestore emulator and runs Jest |
| Android unit tests and lint | `./gradlew testDebugUnitTest lintDebug` |
| Android instrumented tests | With an Android emulator running and the functions built (`cd functions && npm run build`): `firestore-tests/node_modules/.bin/firebase emulators:exec --only auth,firestore,functions --project demo-driver-break "./gradlew connectedDebugAndroidTest -Pdriverbreak.useFirebaseEmulator=true"` |
| Android ViewModel unit tests | `./gradlew testDebugUnitTest`. ViewModels run against fakes in `app/src/test/.../testing/` |

`npm test` starts the emulators, runs Jest and stops them. Instrumented tests skip themselves unless the app is built in emulator mode.

## Automatic runs

All tests run automatically on every pull request, and a pull request cannot be accepted while they fail. The workflow is [.github/workflows/ci.yml](.github/workflows/ci.yml). It runs the security rule tests, the Cloud Functions build and tests, the Android build, unit tests and lint, and the instrumented tests against the Firebase emulators on Android emulators at API 30 and API 37.

## Android versions

CI runs the instrumented tests on two emulators, Google APIs images with Play services: API 30, close to `minSdk` 26, and API 37, the newest Android. Run them locally on an emulator at either level.

`FusedLocationTrackerTest` and `DriverHomeFlowTest.turningLocationOffEndsTheSearchAndTheDriverCanRetry` were run on Google APIs emulators at API 26 and API 30 only. Both passed. API 27, 28, 29 and 31–36 were not run. CI runs the full instrumented suite on API 30 and API 37, and does not run it on API 26, so a break in the API 26 harness is not caught there.

The tracker still registers its receiver for `LocationManager.MODE_CHANGED_ACTION` with `ContextCompat.RECEIVER_NOT_EXPORTED`. On the API 26 run that flag is an app signature permission, and the system broadcast still arrived.

Below API 29 the harness turns location on and off with `settings`, because `cmd location` is not implemented before API 29. That path was run on API 26 only. It was not run on API 27 or 28. Below API 28 the harness grants the location permission with `pm grant`, because `UiAutomation.grantRuntimePermission` was added in API 28. GPS only is deliberate on that path: turning on the network provider makes Play services on the API 26 image cover the app with a consent dialog. API 29 and above keep `cmd location set-location-enabled`, which was run on API 30.

On API 37, Play services can start `LocationOffWarningActivity` in its own task when that command turns location off while the app holds a request. The activity pauses the driver screen. Compose then reports no hierarchy, which failed `DriverHomeFlowTest.turningLocationOffEndsTheSearchAndTheDriverCanRetry` in CI on API 37 (run 42507675032) while the same test passed on API 30. The shell user cannot disable that component. After turning location off, the harness watches `am stack list` for about two seconds and removes the warning's task if it appears, then waits until this app is resumed. `pm disable-user` was tried locally on API 37 and rejected with `SecurityException`.

Espresso must be 3.7.0 or later. Compose UI tests pull in Espresso 3.5.0, which crashes every test on API 37 because `InputManager.getInstance` was removed, so `gradle/libs.versions.toml` declares a newer version.

## Diagnosing instrumented test failures in CI

When an `android-instrumented` job fails:

1. Open the **Run instrumented tests** step. After the Gradle run it prints the last 120 logcat lines tagged `FirebaseCall`, `FirebaseFunctions` or `AndroidRuntime`. That is usually enough for a Firebase or crash failure.
2. Download the `instrumented-test-results-api<level>` artifact for the failed API level. It contains:
   - `logcat.txt` — the full logcat captured after the tests
   - `app/build/reports/androidTests/` — HTML reports
   - `app/build/outputs/androidTest-results/` — raw results

The workflow always uploads that artifact on failure. Failed Firebase calls in debug builds, including the CI instrumented tests, log under the `FirebaseCall` tag: exception type and code, never message text, plus stack frames when the error is unexpected. That logging does not run in release builds.
