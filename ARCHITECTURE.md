# Architecture

The Android project and Firebase setup are created in issue #2. Update this file in the same pull request whenever the structure changes.

## Module layout

```
app/                  Android app (Kotlin, Jetpack Compose)
functions/            Cloud Functions (TypeScript)
firestore-tests/      Security rule tests (Jest)
firestore.rules       Firestore security rules
firestore.indexes.json
firebase.json         Firebase and emulator configuration
docs/                 Product documentation
```

Android package: `com.elotmanik.driverbreak`, organized by feature:

```
com.elotmanik.driverbreak
  core/        Shared code: Firebase access, models, navigation
  account/     Sign-in, role selection, driver QR code
  driver/      Activation, search, voice, bubble, navigation hand-off
  merchant/    Sign-up, dashboard, QR code scan
```

Driver and merchant code must not depend on each other. Anything both need goes in `core/`.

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

## Key flows

- **Search:** the driver activates the search, the app gets the location, then queries validated restaurants with an active offer using the geohash, 200 to 500 meters away.
- **Scan:** the merchant scans the driver's QR code, the app sends the token to the scan Cloud Function, and the function verifies it and creates the visit.

## Open decisions

- **Reading visits:** the brief does not say who can read `visits`, but the merchant dashboard (#10) needs a visit count. Decide this when writing the security rules in #2.
