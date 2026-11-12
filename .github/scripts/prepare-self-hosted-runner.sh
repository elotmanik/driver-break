#!/usr/bin/env bash
# Prepares a job on the self-hosted Mac runner (see TESTING.md, "CI runners").
#
# The Mac is also the lead developer's computer, so the job keeps its caches
# and Android state under ~/.ci-runner instead of the personal ~/.gradle,
# ~/.npm, ~/.cache/firebase and ~/.android, talks to its own adb server, and
# fails early when a port it needs is already taken.
set -euo pipefail

ci_home="$HOME/.ci-runner"
# A console port in the range adb scans (5554-5584). The last slot keeps clear
# of emulators started by hand, which take the first free port from 5554.
emulator_port=5584
adb_server_port=5137

{
  echo "GRADLE_USER_HOME=$ci_home/gradle"
  echo "npm_config_cache=$ci_home/npm-cache"
  echo "FIREBASE_EMULATORS_PATH=$ci_home/firebase-emulators"
  echo "ANDROID_USER_HOME=$ci_home/android-user"
  # A fresh AVD for every job, removed with the job's temp directory.
  echo "ANDROID_AVD_HOME=$RUNNER_TEMP/avd"
  echo "ANDROID_ADB_SERVER_PORT=$adb_server_port"
  echo "ANDROID_SERIAL=emulator-$emulator_port"
  echo "CI_EMULATOR_PORT=$emulator_port"
} >> "$GITHUB_ENV"

# Firebase emulators (firebase.json), adb server, emulator console and adb ports.
busy=""
for port in 9099 8080 5001 4400 4500 "$adb_server_port" "$emulator_port" "$((emulator_port + 1))"; do
  if lsof -nP -iTCP:"$port" -sTCP:LISTEN >/dev/null 2>&1; then
    busy="$busy $port"
    lsof -nP -iTCP:"$port" -sTCP:LISTEN || true
  fi
done
if [ -n "$busy" ]; then
  echo "::error::Ports already in use on the runner:$busy. Stop the Firebase emulators or Android emulator using them, then re-run the job."
  exit 1
fi

echo "JAVA_HOME=${JAVA_HOME:-unset}"
java -version 2>&1 | head -1
echo "node $(node --version), npm $(npm --version)"
echo "ANDROID_HOME=${ANDROID_HOME:-unset}"
