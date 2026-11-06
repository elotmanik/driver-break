# Security

## Keys and secrets

- No keys, tokens, passwords or service account files in the code or in git history.
- `google-services.json`, service account files and `.env` files stay out of git.
- If a secret is committed, treat it as leaked: revoke it and tell the lead developer. Deleting the file is not enough.

## Firestore rules

Access is denied by default. Each rule below has tests for both allowed and denied cases.

- A user can only read and edit their own profile.
- A user chooses `driver` or `merchant` when creating their profile. The client can never set `admin` or change `role` afterwards.
- The client can never write `qrToken`. Only Cloud Functions do.
- A merchant can only edit their own restaurant and cannot change `validated`. A new restaurant always starts with `validated` set to false.
- Drivers only see validated restaurants with an active offer.
- Only the admin can validate a restaurant.
- Visits are created only by the scan Cloud Function.

The admin role is assigned manually, never from the app.

Security rules are not the only check: Cloud Functions verify the caller's identity and role themselves.

## Driver QR code

- The QR code holds a random token, never the uid or email.
- The token is generated with a cryptographically secure random source.
- The token can be regenerated if it leaks, which invalidates the previous one.
- Scan verification happens only in the Cloud Function.

## Location data (GDPR)

- Location is collected only after the driver activates the search, and stops when the search ends.
- Driver location is used to find nearby restaurants and is not stored. No Firestore collection holds it.
- Never log location or send it to analytics or third parties.
- Any change to what is collected, stored or shared needs the lead developer's approval and an updated privacy policy.

## Android permissions

- Request only what a feature needs, when the driver uses that feature, and explain why.
- Prefer foreground location. Do not request background location unless the lead developer has approved it.
- The expected permissions are location, microphone, camera for merchant scanning, and display over other apps.
- Justify any new permission in the pull request.

## Reporting

Report a security problem privately to the lead developer, not in a public issue.
