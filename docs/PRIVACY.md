# Privacy

Driver Break sends crash and error reports only from release builds, to Google Firebase Crashlytics. Debug builds do not upload them.

The lead developer approved this collection on 2026-11-10. [SECURITY.md](../SECURITY.md) is the checklist for what the code may attach.

## What leaves the device

A release build sends:

- Uncaught crashes, including the stack trace. The exception message is replaced before it is sent. The replacement is the exception type, the Firebase error code when there is one, and the cause type. Stack frames are the original ones.
- On API 30 and above, Application Not Responding traces. Crashlytics records those as stack traces. Phones on an older Android version do not send them.
- Non-fatal records for unexpected Firebase failures (`AppError.UNKNOWN`) from `firebaseCall`, with the same text and the same stack frames. Expected failures, such as a wrong password, a network outage or a rejected QR code, are not sent.
- When the cause is an `IOException`, its message. That message only describes the connection.
- The device context Crashlytics attaches on its own: app version, operating system, device model and an installation id.

The app does not set a user id, custom keys or logs. Google Analytics is not part of the app, so reports have no breadcrumb log.

Reports are stored by Google as Crashlytics data for the Firebase project configured outside this repository. They are used to diagnose crashes and unexpected Firebase failures.

Mapping files that would turn obfuscated stack frames and app class names back into source names are not uploaded unless the release build is run with `-Pdriverbreak.uploadCrashlyticsMapping=true`. The report type name `ReportedFailure` is kept. Platform and Firebase exception names are not obfuscated.

## What must not be included

- Location, speed or any position.
- Email addresses, names or account ids.
- Passwords, tokens or QR codes.
- Offer text, restaurant addresses or other data the user typed.
- The original exception message, except an `IOException` cause that describes the connection.

A change to what is collected, stored or shared needs the lead developer's approval and an update to this file and to [SECURITY.md](../SECURITY.md).
