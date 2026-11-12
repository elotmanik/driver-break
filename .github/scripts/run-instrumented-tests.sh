#!/usr/bin/env bash
# Runs the instrumented tests against the Firebase emulators on the booted
# Android emulator, on both runner kinds. On the self-hosted Mac, ANDROID_SERIAL
# keeps adb and Gradle on the job's own emulator.
set -u

# hide_error_dialogs: an app that stops responding on the loaded emulator,
# often System UI right after boot, is not left behind a dialog that hides the
# bubble overlay from UI Automator.
adb shell settings put global hide_error_dialogs 1 || exit 1
adb logcat -c || exit 1
firestore-tests/node_modules/.bin/firebase emulators:exec --only auth,firestore,functions --project demo-driver-break \
  "./gradlew connectedDebugAndroidTest -Pdriverbreak.useFirebaseEmulator=true"
status=$?
adb logcat -d > logcat.txt
grep -E "FirebaseCall|FirebaseFunctions|AndroidRuntime|ANR" logcat.txt | tail -120
exit $status
