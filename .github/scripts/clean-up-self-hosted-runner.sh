#!/usr/bin/env bash
# Stops what a job started on the self-hosted Mac runner, after success,
# failure, timeout or cancellation. It acts only on what
# prepare-self-hosted-runner.sh set up for this job:
#   - the Android emulator, its adb server and its AVD (CI_EMULATOR_PORT);
#   - the Firebase emulators still listening on their ports (CI_FIREBASE_PORTS),
#     which were free when the job started;
#   - with the "gradle" argument, the Gradle daemons of the job's Gradle home
#     (GRADLE_USER_HOME).
# The developer's adb server on 5037 and ~/.gradle are never touched.
set -uo pipefail

if [ -n "${CI_EMULATOR_PORT:-}" ]; then
  "$(dirname "$0")/macos-emulator.sh" stop
fi

for port in ${CI_FIREBASE_PORTS:-}; do
  pids="$(lsof -nP -t -iTCP:"$port" -sTCP:LISTEN 2>/dev/null || true)"
  for pid in $pids; do
    echo "Stopping pid $pid, still listening on port $port."
    kill "$pid" 2>/dev/null || true
  done
done
if [ -n "${CI_FIREBASE_PORTS:-}" ]; then
  sleep 3
  for port in $CI_FIREBASE_PORTS; do
    for pid in $(lsof -nP -t -iTCP:"$port" -sTCP:LISTEN 2>/dev/null || true); do
      echo "Killing pid $pid, still listening on port $port."
      kill -9 "$pid" 2>/dev/null || true
    done
  done
fi

if [ "${1:-}" = gradle ] && [ -n "${GRADLE_USER_HOME:-}" ] && [ -x ./gradlew ]; then
  ./gradlew --stop || true
fi
