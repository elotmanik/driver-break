# Architecture

Update this file in the same pull request whenever the structure changes.

## Module layout

```
app/                  Android app (Kotlin, Jetpack Compose)
functions/            Cloud Functions (TypeScript)
firestore-tests/      Security rule tests (Jest)
firestore.rules       Firestore security rules
firestore.indexes.json
firebase.json         Firebase and emulator configuration
.firebaserc           Firebase project alias, demo-driver-break by default
gradle/               Gradle wrapper and version catalog (libs.versions.toml)
.github/workflows/    CI, run on every pull request
docs/                 Product documentation
```

The default Firebase project is `demo-driver-break`. A `demo-` project only ever reaches the local emulators, so nothing in the repository points at a real project. The real project and its `app/google-services.json` are set up outside git.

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
| `createdAt` | timestamp | |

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

- **Search:** the driver activates the search, the app gets the location, then queries validated restaurants with an active offer using the geohash, 200 to 500 meters away.
- **Scan:** the merchant scans the driver's QR code, the app sends the token to the scan Cloud Function, and the function verifies it and creates the visit.

## Security rule details

On top of the rules in [SECURITY.md](SECURITY.md), `firestore.rules` enforces:

- Roles are read from the caller's `users` document. A signed-in user without a profile has no role and cannot read restaurants.
- `users`: the client writes only `uid`, `role`, `name`, `email` and `createdAt` on create, then only `name` and `email`. `createdAt` must be the server timestamp.
- `restaurants`: a merchant creates a restaurant with every field listed above, `id` equal to the document ID, `ownerUid` equal to their uid and `validated` false. They can then change only `name`, `address`, `location`, `parkingInfo`, `offerText` and `offerActive`, so they can never add other fields. The admin can change only `validated`.
- A merchant sees all their own restaurants, validated or not. The admin sees every restaurant.
- Driver queries must filter on `validated == true` and `offerActive == true`, or Firestore rejects them.
- No client can delete users, restaurants or visits.
