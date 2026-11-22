# Sample data for the local emulators

> **TEST ONLY – NEVER USE IN PRODUCTION.**
> Everything here is fictional. The accounts have a dummy shared password that is written in this repository. Never load this data into a real Firebase project and never reuse these emails or this password anywhere else. The seed script refuses to run against anything but the local emulators.

This folder holds three sets of fixtures, simulated drives over the Île-de-France set, two generators and one seed script. No dependency: Node.js 22 or newer.

| Path | Content |
| --- | --- |
| `nearby-merchants/merchants.json` | 45 fictional merchants around the reference point |
| `nearby-merchants/merchants.csv` | The same merchants, one row each |
| `nearby-merchants/avatars/*.svg` | One generated avatar per merchant: initials on a color per category |
| `ile-de-france-merchants/merchants.json` | 111 fictional merchants in Arcueil (21), Gentilly (20), Cachan (20) and Paris (50), at fixed positions |
| `ile-de-france-merchants/merchants.csv` | The same merchants, one row each |
| `ile-de-france-merchants/merchants-map.html` | A static index of those 111 merchants by city, each with a Google Maps link to its exact position |
| `ile-de-france-merchants/avatars/*.svg` | One generated avatar per merchant |
| `test-accounts/accounts.json` | 8 drivers, 2 merchants and 1 admin |
| `test-accounts/avatars/*.svg` | One generated avatar per account |
| `ile-de-france-routes/routes.json` | 7 simulated drives over the Île-de-France merchants, with the partner expected at each point (#71) |
| `ile-de-france-routes/*.gpx` | The same drives as GPX tracks |
| `generate.mjs` | Regenerates the merchants and accounts above, from a fixed seed |
| `generate-routes.mjs` | Regenerates the routes from `ile-de-france-merchants/merchants.json` |
| `geo.mjs` | Geohash, distance, query bounds and partner choice, ported from the app's `core/geo/Geo.kt` and `driver/search/PartnerSelection.kt` |
| `seed-emulators.mjs` | Loads the accounts and merchants into the Auth and Firestore emulators |
| `test/fixtures.test.mjs` | Integration tests of the generators and the seed, run in CI |

## Reference point

The merchants are placed from about 100 m to 4.9 km around **37.422, -122.084** (altitude 5 m, Mountain View, California, the emulator's default "Googleplex" point). That is the position the Android emulator `Medium_Phone_API_37.0` reports.

How it was established, on 2026-11-18:

1. **Saved setting.** The AVD keeps its location in `~/.android/avd/Medium_Phone.avd/AVD.conf`, section `[perAvd]`: `loc\latitude=37.422`, `loc\longitude=-122.084`, `loc\altitude=5`. (`user-settings.ini`, named in issue #65, holds no location.)
2. **Read on the running emulator.** Started as usual, with its window (here `emulator -avd Medium_Phone_API_37.0 -qt-hide-window -no-snapshot-save`), it reports `Location[gps 37.421998,-122.084000 ... alt=5.0]` in `adb shell dumpsys location`, a fresh fix every 10 seconds. The small difference is float rounding.

One caveat: started **without a window** (`-no-window`), the same AVD reported another point, **39.237255, -123.150032**, kept in its `default_boot` snapshot. The extended controls' Location page, which sends the `AVD.conf` point at start, only runs with the window. If you run the emulator headless, send the point yourself (below).

If you moved the emulator with the Location panel or `adb emu geo fix`, check where it is now (`adb shell dumpsys location | grep 'last location'`) and pass that point to the generator.

The coordinates are exact offsets from the point, so the distances are right. The addresses are plausible street names of the area with random numbers. They were not geocoded, so a number may not exist on the street.

Six merchants are within 500 m (the driver search looks 200 to 500 m away), several are beyond 3 km, so the sort by distance has something to sort.

### Another center

```sh
node fixtures/generate.mjs --lat 45.7640 --lng 4.8357            # any point, Mountain View street names
node fixtures/generate.mjs --preset paris                         # Place de la République, Paris street names
node fixtures/generate.mjs --preset paris --lat 48.8566 --lng 2.3522
```

`--lat` and `--lng` move the center. `--preset` only chooses the street names and the address format (`mountain-view`, the default, or `paris`). Run the seed again afterwards. These options only move the 45 nearby merchants: the Île-de-France set below never moves.

### Put the emulator on the same point

```sh
adb -s emulator-5554 emu geo fix -122.084 37.422     # longitude first, then latitude
```

Or open the emulator's **Extended controls** (`...`) > **Location**, enter the latitude and longitude, and press **Set location**. Replace the numbers with your own center if you changed it.

## Merchant fields

Each entry of `merchants.json` has two parts.

- `restaurant` is exactly a document of the `restaurants` collection, as defined in [ARCHITECTURE.md](../ARCHITECTURE.md): `id`, `ownerUid`, `name`, `address`, `location` (`geopoint` and `geohash`, precision 10 like the app), `parkingInfo`, `offerText`, `offerActive`, `validated`, `createdAt`. This is what the seed writes.
- `extras` is **not part of the schema**, and the rules reject unknown fields, so it is never written to Firestore. It holds the category, the distance from the center, the opening hours, the rating, 2 to 4 short reviews in French by fictional first names, and the avatar file.

Opening hours are per weekday (`mon` to `sun`), as a list of `open` and `close` times. An empty list means closed. A `close` earlier than `open` means the next day (open past midnight). Some merchants are closed on Monday, some open late.

Statuses are mixed on purpose: 38 validated, 7 waiting for validation (`validated` false, drivers cannot see them) and 5 with the offer off (`offerActive` false).

Categories: restaurant 12, café 8, bakery 7, grocery 6, fast food 6, pizzeria 4, tea room 2.

Two merchant accounts own some of them: `merchant1` six (one pending) and `merchant2` five (one with the offer off). The others belong to extra owner profiles (`fixture-owner-NN`, with a profile and no sign-in), so the admin page can show an owner.

## Île-de-France merchants

> **TEST ONLY – NEVER USE IN PRODUCTION.** Fictional names, offers and owners, for the local emulators only.

A second, fixed set (#69) for checking the driver search on a real phone around Arcueil, Gentilly, Cachan and Paris (#31). It is **added** to the 45 nearby merchants, not a replacement, and it is not the `--preset paris` option, which only recenters the nearby set. The seed writes both sets.

- **Ids:** `fixture-idf-arcueil-01` … `-21`, `fixture-idf-gentilly-01` … `-20`, the same for `cachan`, and `fixture-idf-paris-01` … `-50`. `createdAt` is fixed, from 2026-11-02T09:00:00Z, one hour apart. `arcueil-21` is the pinned test shop (#74), not a grid point.
- **Fields:** the same two parts as above. `restaurant` is exactly a `restaurants` document. `extras` adds `city`, `area` (the commune, or the Paris cluster), the category, hours, rating, reviews and avatar, and is never written to Firestore.
- **Categories:** cafés and restaurants in every city (café 43, restaurant 44), plus a few bakeries (10), pizzerias (5), fast food (5) and tea rooms (4).
- **Names and offers** are invented: a shop word, an animal and a color, for example "Bistrot de la Loutre Cerise", and one French offer line with a condition. The pinned Arcueil shop (#74) is named "Boutique test Arcueil" so it is easy to spot in tests. All 111 names and offers are unique and differ from the nearby set.
- **Statuses:** 99 visible, 6 pending (`arcueil-06`, `gentilly-10`, `cachan-15`, `paris-04`, `paris-21`, `paris-42`) and 6 with the offer off (`arcueil-13`, `gentilly-17`, `cachan-08`, `paris-11`, `paris-34`, `paris-48`).
- **Owners:** `merchant1` owns `arcueil-01`, `paris-01` and `paris-04` (pending), `merchant2` owns `gentilly-01`, `cachan-01` and `paris-11` (offer off). The other 105 belong to owner profiles `fixture-idf-owner-<city>-NN` (a `users` profile, no sign-in).
- **Addresses** use the French format (`12 avenue Paul Doumer, 94110 Arcueil`) with the commune's postcode, or the arrondissement's for Paris. The street names are plausible streets of the area with random numbers. They were not geocoded: the position comes from the coordinates, not from the address.

### Where the points are

The bounding boxes of the communes, from OpenStreetMap / Nominatim on 2026-11-21 (south–north, west–east):

| City | OSM bounding box | Inner box used for the points |
| --- | --- | --- |
| Arcueil | 48.7968847–48.8137846, 2.3178747–2.3477147 | 48.8020–48.8075, 2.3290–2.3400 |
| Gentilly | 48.8053916–48.8185339, 2.3290690–2.3566126 | 48.8110–48.8152, 2.3415–2.3495 |
| Cachan | 48.7812240–48.8015527, 2.3186757–2.3449625 | 48.7890–48.7970, 2.3240–2.3400 |
| Paris | 48.8155755–48.9021560, 2.2241220–2.4697602 | 8 clusters, below |

Those rectangles overlap near the borders, so a point in one is not always in that commune. Each small commune therefore places its 20 points on a jittered 4 x 5 grid in its **inner box**: a rectangle inside the OSM box, disjoint from the other inner boxes, whose whole area was checked against the commune's OSM boundary polygon on 2026-11-21. All grid points were also checked one by one against those polygons, and the Paris points against their arrondissement's polygon. On top of that grid, Arcueil has one pinned test shop (#74), `fixture-idf-arcueil-21` / « Boutique test Arcueil », at 48.802322, 2.338603, still inside the inner box. The generator appends it after the grids, so the original 110 points stay where they are.

Paris has 50 points in 8 clusters, each from 60 to 380 m of its center. Each center is more than 380 m from its arrondissement's boundary, so the postcode matches, and none is in the Bois de Boulogne or the Bois de Vincennes. The closest to the city limit is the Maison-Blanche cluster, next to Gentilly and Le Kremlin-Bicêtre: its center is 579 m from the Paris boundary, and its southernmost point (`paris-20`, 48.818943) is still 321 m inside Paris, measured on the OSM polygon on 2026-11-21.

| Cluster | Center | Merchants |
| --- | --- | --- |
| 14e, Alésia | 48.8282, 2.3265 | 7 |
| 13e, Place d'Italie | 48.8305, 2.3560 | 7 |
| 13e, Maison-Blanche (next to Gentilly) | 48.8215, 2.3590 | 6 |
| 5e, Mouffetard | 48.8425, 2.3500 | 6 |
| 11e, Oberkampf | 48.8645, 2.3770 | 6 |
| 15e, Commerce | 48.8445, 2.2960 | 6 |
| 9e, Martyrs | 48.8780, 2.3395 | 6 |
| 18e, Marx-Dormoy | 48.8905, 2.3600 | 6 |

`searchPoints` in `merchants.json` lists the points the tests search from: the center of each inner box (Arcueil 48.80475, 2.3345; Gentilly 48.8131, 2.3455; Cachan 48.793, 2.332) and each Paris cluster center. From each one, the driver search finds a partner of that city 200 to 500 m away.

### Check the points on a map

Open `ile-de-france-merchants/merchants-map.html` in a browser. It is a static file, with no script and no external resource. It lists the 111 merchants by city (id, name, category, area, address, offer, status, coordinates). Each coordinate is a link, `https://www.google.com/maps/search/?api=1&query=<latitude>,<longitude>`, that opens that exact position in Google Maps in a new tab. The generator writes it, and `--check` compares it.

To put a phone or the emulator on a search point: `adb emu geo fix 2.3345 48.80475` (longitude first) for Arcueil, for example.

## Simulated drives over the Île-de-France merchants

> **TEST ONLY – NEVER USE IN PRODUCTION.** Fictional drives over fictional merchants (#71).

`generate-routes.mjs` reads `ile-de-france-merchants/merchants.json` and writes `ile-de-france-routes/`. No randomness and no clock: the same merchants give the same files.

```sh
node fixtures/generate-routes.mjs           # rewrites routes.json and the GPX tracks
node fixtures/generate-routes.mjs --check   # fails if they differ from the generator or the merchants changed
```

Run it again after changing the Île-de-France merchants: the expected partners follow them.

`routes.json` lists the drives. Each point is a fix in delivery order: `atMillis` (when it is delivered, from the start of the drive), `fixedAtMillis` when it is a late or cached fix fixed earlier, the position, `speedMetersPerSecond`, an optional `label` the tests refer to, and `expectedPartner`: the nearest validated merchant with an active offer 200 to 500 m away, both bounds included, the smaller id on a tie, or `null`. That is computed from the fixtures with `geo.mjs`, a port of the app's search. `appConstants` holds the app values the drives were built around, `facts` the merchants the generator picked.

| Route | What it drives through |
| --- | --- |
| `south-to-north` | Cachan, Arcueil, Gentilly, then Paris at Maison-Blanche and Place d'Italie, through the search points: 100 m every 10 s, across the commune borders |
| `band-in-out` | Toward `arcueil-02` on a side where no other eligible merchant is within 500 m: into the band, out, and in again |
| `bounds` | Exactly 200.0 and 500.0 m from `arcueil-02`, then 199.9 and 500.1 m. Not rounded: each point is on its distance to 1e-7 m, on the side named, with the app's haversine |
| `alesia-stop-and-jitter` | The Alésia cluster: arrive, stop (0 and 0.99 m/s), GPS jitter under 50 m, back to 1 m/s, a fix delivered out of order, then a 60 m and a 400 m jump |
| `fast-italie-to-mouffetard` | Place d'Italie to Mouffetard at 25 m/s, a fix every 1.5 s. The first fix arrives 30 s after it was fixed |
| `tunnel-maison-blanche` | Arrive at Maison-Blanche, 60 s without a fix, back at the same place, then no fix at all |
| `ineligible-merchants` | Where the nearest in the band has its offer off (`paris-11`) or is pending (`paris-04`), where one of them is alone in the band, and where only an eligible merchant under 200 m is near (`paris-37`) |

Positions are rounded to 1e-7 degree (about 1 cm), except the bound points. The commune names are waypoints only: the app knows nothing of cities.

Each GPX track has the same points with their time (from 2026-11-23T11:30:00Z), speed and expected partner, except a late fix, which a track played by time cannot express. To drive one by hand, import it with the GPX/KML import of the emulator's **Extended controls** > **Location** page, or on a phone with a mock-location app.

The tests that replay these drives are described in [TESTING.md](../TESTING.md#route-tests).

## Photos and avatars

No photo of a real person and no external service. Every avatar is a small SVG generated locally by `generate.mjs`: a colored disc with initials (merchants, one color per category) or with the first letter and the name of an animal (drivers). The file name is in `extras.avatar` and in `accounts.json`. The `users` and `restaurants` schemas have no photo field, so avatars are not in Firestore.

## Test accounts

Shared password for every account: **`driverbreak-test`**. It is a dummy value for the emulators only. To use another one, set `TEST_ACCOUNTS_PASSWORD` (6 characters or more) when you run the seed.

| Email | Role | Name | Avatar |
| --- | --- | --- | --- |
| `driver1@driverbreak.test` | driver | Alice Renard | R, fox |
| `driver2@driverbreak.test` | driver | Bruno Panda | P, panda |
| `driver3@driverbreak.test` | driver | Chloé Hibou | H, owl |
| `driver4@driverbreak.test` | driver | David Koala | K, koala |
| `driver5@driverbreak.test` | driver | Emma Loutre | L, otter |
| `driver6@driverbreak.test` | driver | Farid Zèbre | Z, zebra |
| `driver7@driverbreak.test` | driver | Gaëlle Toucan | T, toucan |
| `driver8@driverbreak.test` | driver | Hugo Girafe | G, giraffe |
| `merchant1@driverbreak.test` | merchant | Manon Boulanger | M1 |
| `merchant2@driverbreak.test` | merchant | Nicolas Marchand | M2 |
| `admin@driverbreak.test` | admin | Admin Test | A |

Emails use the reserved `.test` domain, so they can never be real. Each profile has only the fields the app writes: `uid`, `role`, `name`, `email`, `createdAt`. A driver has no `qrToken`: `issueQrToken` creates it the first time the QR code screen opens (the Functions emulator must be running). The admin is a normal `users` document with `role` set to `admin`, which is what the rules read, so no custom claim is needed. It can only be created here, in the emulator. The app never creates an admin.

## Load the data into the emulators

Start the emulators, for example `firestore-tests/node_modules/.bin/firebase emulators:start --only auth,firestore,functions --project demo-driver-break` from the repository root (see [TESTING.md](../TESTING.md)), then:

```sh
FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099 \
FIRESTORE_EMULATOR_HOST=127.0.0.1:8080 \
node fixtures/seed-emulators.mjs --verify
```

Or in one command, which starts the emulators, seeds, checks and stops them (the data is gone afterwards, so this is a check, not a session):

```sh
firestore-tests/node_modules/.bin/firebase emulators:exec --only auth,firestore --project demo-driver-break "node fixtures/seed-emulators.mjs --verify"
```

Safety checks, before anything is written. The seed stops with exit code 2 when:

- `FIREBASE_AUTH_EMULATOR_HOST` or `FIRESTORE_EMULATOR_HOST` is not set, has no port, or does not point to `localhost`, `127.0.0.1` or `::1` (written with brackets, `[::1]:9099`);
- the project (`--project`, `GCLOUD_PROJECT`, default `demo-driver-break`) does not start with `demo-`.

It talks to the emulators' REST APIs with the emulators' admin token, so it needs no credential and cannot reach a real project.

Options: `--only accounts` or `--only restaurants`, `--project demo-xxx`, `--verify`. Running it again gives the same result: accounts are deleted and created again (an account signed up by hand with the same email too), documents are replaced. Emulator data is lost when the emulators stop (unless you export it), so run it after each start.

`--verify` signs in with every account through the Auth emulator REST API and reads each profile under the security rules (exactly the five fields). It then replays the driver search as `driver1`, the way the app runs it: one query per geohash range of a 500 m circle, each with `validated == true` and `offerActive == true`, then the nearest partner 200 to 500 m away (`fixture-restaurant-03`, 240 m), with no Île-de-France merchant in the result. It also checks a 5 km search returns the 33 visible nearby merchants, that a driver cannot read a pending restaurant, that the search from each Île-de-France search point finds a partner of that city, that each merchant sees all their own restaurants and that the admin sees all 156.

## Tests

`test/fixtures.test.mjs` runs in CI, in the *Firestore security rules* job, and locally with:

```sh
cd firestore-tests && npm ci && npm run test:fixtures
```

It starts the Auth and Firestore emulators, clears them, and checks: the files match the generator, two runs give identical files, `--lat`/`--lng` and the `paris` preset, which leave the Île-de-France files unchanged, and `--check` fails when an Île-de-France file is edited; the Île-de-France set: 21 / 20 / 20 / 50, schema, rule lengths and geohashes, every point in its city's box and inner box (or Paris cluster, away from the woods), the pinned Arcueil shop at 48.802322, 2.338603, unique names and offers, cafés and restaurants in each city, CSV equal to the JSON, the map index with its 111 Google Maps links matching the JSON; the seed refuses a missing, remote or disguised host and a project that is not `demo-*`, and writes nothing then; two seed runs give 11 accounts, the expected profiles and 156 restaurants (45 + 111), no duplicate, and `--only restaurants` writes the 156; each account signs in through the Auth emulator REST API and reads back exactly `uid`, `role`, `name`, `email`, `createdAt`; the driver search, with the app's geohash ranges and filters, finds the expected partner around the Mountain View point (and no Île-de-France merchant), and a partner of the right city from Arcueil, Gentilly, Cachan and each Paris cluster; `--verify` passes; `TEST_ACCOUNTS_PASSWORD` replaces the password; the routes match `generate-routes.mjs`, two runs give identical files, `--check` fails on an edited, an extra file or changed merchants, every expected partner is the nearest eligible merchant in the band, the bound points are on their bound and each GPX track has the route's points.

## Regenerate and check

```sh
node fixtures/generate.mjs           # rewrites every file, always the same output for the same center
node fixtures/generate.mjs --check   # fails if the files differ from the generator or are inconsistent
```

`--check` also checks the schema fields, the geohashes, the distances, the ratings and reviews, that the CSV matches the JSON, and that every avatar and owner exists. For the Île-de-France set it checks the counts, the boxes, the Paris clusters, the unique names and offers, a partner from each search point, the CSV and the links of the map index. Pass the same `--lat`, `--lng` and `--preset` as when you generated.

## Passwords and SECURITY.md

[SECURITY.md](../SECURITY.md) forbids passwords in the code. The shared password here is a dummy for the local emulators, like the `password123` already used by `web/e2e/support/seed.ts`. It protects nothing: the emulators hold no real data and the seed cannot run elsewhere. The lead developer confirms this reading in the pull request. If you prefer no password in git, set `TEST_ACCOUNTS_PASSWORD` and drop the default from `seed-emulators.mjs`.
