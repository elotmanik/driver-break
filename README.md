# Driver Break

An Android app for taxi and ride-hailing drivers. When a driver is free and hungry, a short voice announcement suggests a nearby partner restaurant or café, 200 to 500 meters away, with easy parking and an optional promotion unlocked by a QR code the merchant scans.

**Status:** foundation in progress. The Android project, Firestore structure and security rules are in place.

## Stack

- Android app: Kotlin and Jetpack Compose. One app with driver and merchant roles.
- Backend: Firebase Authentication, Firestore and Cloud Functions. Release builds also send crash reports to Firebase Crashlytics. See [the privacy policy](docs/PRIVACY.md).

## Build and test

Requirements: JDK 21, the Android SDK and Node.js 22.

```bash
./gradlew assembleDebug
```

```bash
cd firestore-tests && npm ci && npm test
```

See [TESTING.md](TESTING.md) for every test command and [ARCHITECTURE.md](ARCHITECTURE.md) for the emulator mode.

## Web dashboard

The admin validates restaurants and merchants manage their offer on the web dashboard in `web/`. It is not hosted: run it locally against the Firebase emulators.

```bash
cd web && npm ci
npx firebase emulators:start --only auth,firestore --project demo-driver-break
```

`npm ci` installs `firebase-tools` in `web/`, so `npx firebase` needs no global install. Then, in another terminal:

```bash
cd web && npm run dev:emulator
```

Open the URL Vite prints. Accounts and their profile are created in the Android app or seeded in the emulators. The admin role is set outside the client. See [web/README.md](web/README.md) for sign-in and roles, and [TESTING.md](TESTING.md) for the dashboard tests.

## Where to start

- [Project brief](docs/PROJECT_BRIEF.md): the product idea, design choices, risks and feature breakdown.
- [Privacy](docs/PRIVACY.md): what a release build sends to Crashlytics.
- [Issues](../../issues): the work, grouped by milestone. The repository rule files and foundation come first, then driver and merchant features can run in parallel.
