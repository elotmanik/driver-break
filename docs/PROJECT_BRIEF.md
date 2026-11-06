# Break app for taxi and ride-hailing drivers: summary

> Copy of the [source document](https://claude.ai/artifact/TxquPPHRn1ruyj7JZRPFBm), taken on 2026-11-06.

## 1. The idea

An Android app for taxi and ride-hailing (VTC) drivers. When a driver is free and hungry, a short voice announcement suggests a nearby partner restaurant or café (200 to 500 meters away) where parking is easy and a small promotion is available by showing a QR code scanned by the merchant.

## 2. What is solid

- A real problem: drivers often eat in a hurry, pay too much and waste time looking for parking.
- An identifiable target audience, already equipped with smartphones.
- A benefit for merchants: filling off-peak hours without spending on advertising.
- A real differentiator: easy parking, probably more important than price.

## 3. Design choices

- **Driver-triggered activation**: an "I'm looking for food" button. The app tracks location only once the driver decides. This answers whether the driver is on a ride, reassures on privacy, saves battery and eases Play Store approval.
- **Few screens**: short voice announcement, yes or no answer, details shown only when the car is stopped.
- **Free-form offer for the restaurant**: one offer line per restaurant. It can be a quick fixed-price meal, a free coffee or drink, or simply "easy parking" with no promotion at all. In that case, the restaurant loses almost nothing.
- **Sample announcement**: "Chez Marco, 200 meters away, parking in front, sandwich and drink for 7 euros. Do you want to go there?"
- **Default dish**: each merchant offers a standard quick meal. The driver can also choose something else on arrival.
- **No pre-ordering at launch**: to avoid penalizing a driver who cancels for reasons beyond their control. It could come later, reserved for reliable drivers.

## 4. Main risks

1. **Cold start**: restaurants are needed before drivers, and vice versa. Solution: start with a single area and five to ten restaurants.
2. **The parking promise**: a restaurant does not control the street. Stay honest, for example "spot often available".
3. **Habit**: drivers open Google Maps by reflex. A simple trigger is needed, such as a home-screen widget.
4. **Legal and technical**: road safety, GDPR for location data, Android location rules, and manufacturers that kill background apps.
5. **Business model**: to be defined. A monthly merchant subscription is probably the simplest way to start.
6. **Service time**: if the quick meal takes fifteen minutes to come out, the promise no longer holds.

## 5. Convincing restaurants

The argument is simple: the promotion is optional and chosen by them. A free coffee costs a few cents, and with no promotion there is no loss, just visibility to customers on their way. The main risk is giving a discount to a customer who would have paid full price, hence limiting the offer to drivers and off-peak hours.

## 6. Other possible services during the break

The idea can broaden into "the driver's useful break":

- Express car wash, tire inflation, vacuum.
- Clean, accessible restrooms, a real gap in many cities.
- Express massage, stretching, water point.
- Dry cleaning, pharmacy, parcel pickup, phone or windshield repair.
- A quiet place to rest safely for twenty minutes.
- Charging for electric or hybrid vehicles. Phone charging was ruled out, since drivers already have their cables in the car.

Note: drivers in the target city mostly drive combustion vehicles, so car charging would be secondary at first. Restrooms and quick maintenance seem more relevant.

## 7. Suggested next steps

- Talk to six to eight drivers and a few merchants in the launch area, alongside the prototype. Three questions are enough: where do you eat, what bothers you most, would you use this?
- Build a minimal prototype: activation button, voice announcement, driver QR code, merchant-side scanning.
- Pick a first area and recruit five to ten restaurants.
- Define the business model and check legal and Play Store constraints.

## 8. Feature breakdown for development

A single Android app with two roles: driver and merchant. The foundation comes first, then AI agents work in parallel on driver and merchant features. First tests: an APK installed directly on a ride-hailing driver's phone, without going through the Play Store (estimated one to two weeks).

### Foundation, first

1. **Backend and database**: drivers, restaurants, offers and scans.
2. **Accounts**: sign-in with Google or email, two roles (driver, merchant), one unique QR code per driver.

### Driver side, in parallel

3. **"I'm looking for food" button**: location starts only after activation.
4. **Search** for the nearest validated partner (200 to 500 meters) with an active offer.
5. **Voice announcement** of the offer, yes or no answer by voice, tap on the bubble as a fallback.
6. **Floating bubble** displayed over Waze or Google Maps ("display over other apps" permission).
7. **Hand-off to navigation**: if the driver accepts, the route to the restaurant starts in the navigation app they chose.

### Merchant side, in parallel

8. **Merchant self sign-up**; the restaurant becomes visible to drivers only after admin validation.
9. **Dashboard**: turn today's offer on or off, edit the offer line, see the number of visits.
10. **Driver QR code scan**, which records the visit.

### Later

11. **Web dashboard** for the admin (account validation) and for restaurant owners.

## 9. Tech stack and instructions for the foundation agent

Chosen stack: native Android app in **Kotlin** (Jetpack Compose), backend and accounts on **Firebase** (Authentication, Firestore, Cloud Functions). These instructions are meant to be pasted into the coding agent for features 1 and 2.

### Goal

Create the Android project and the Firebase foundation: sign-in, roles, database, driver QR code. The other features will plug into it.

### Sign-in and roles

- Sign-in with Google or email and password (Firebase Authentication).
- On first launch, the user picks a role: driver or merchant.
- The admin role is assigned manually, never from the app.

### Firestore database

| Collection | Main fields |
| --- | --- |
| users | uid, role (driver, merchant, admin), name, email, qrToken, createdAt |
| restaurants | id, ownerUid, name, address, location (geopoint + geohash), parkingInfo, offerText, offerActive (yes/no), validated (yes/no), createdAt |
| visits | id, driverUid, restaurantId, scannedAt, scannedByUid |

### Driver QR code

- Each driver has a unique QR code shown in the app.
- The QR code holds a random token (qrToken), never the uid or email.
- The token can be regenerated if it leaks.
- Scan verification goes through a Cloud Function, which creates the visit.

### Security rules

- A user can only read and edit their own profile.
- A merchant can only edit their own restaurant and cannot change the validated field.
- Drivers only see validated restaurants with an active offer.
- Only the admin can validate a restaurant.
- Visits are created only by the scan Cloud Function.

### Expected tests

- Integration tests on the Firebase emulator: sign-in, role selection, security rules, visit creation by scan.
- One test per security rule, covering both allowed and denied cases.

### Repository rule files

Before any other feature, the foundation agent creates Markdown files at the repository root, shared by all agents (Claude Code, GitHub Copilot, Grok). Every pull request must follow these rules to be accepted.

- **AGENTS.md**: entry point for all agents, linking to the other files and summarizing the architecture.
- **CLAUDE.md**: short file for Claude Code that points to AGENTS.md.
- **.github/copilot-instructions.md**: short file for GitHub Copilot that points to AGENTS.md.
- **Grok**: check which instruction file it reads and add the same pointer.
- **ARCHITECTURE.md**: module layout, Firestore structure, collection and field names.
- **CODING_RULES.md**: Kotlin conventions, naming, screen structure, error handling. All code, comments and identifiers in English.
- **GIT_WORKFLOW.md**: one branch per issue, branch naming, commit format (Conventional Commits), push rules, never push directly to the main branch.
- **PULL_REQUESTS.md**: pull request template, acceptance criteria, required tests, review by the lead developer before merge.
- **SECURITY.md**: no keys or secrets in code, Firestore rules, location data (GDPR), minimal Android permissions.
- **TESTING.md**: integration tests on the Firebase emulator, expected coverage, automatic runs on every pull request.

### Deliverable

A test APK that installs directly, with sign-in, role selection, driver QR code display and restaurant profile creation (pending validation).
