#!/usr/bin/env bash
# Prepares a job on the self-hosted Mac runner (see TESTING.md, "CI runners").
#
#   prepare-self-hosted-runner.sh [firebase] [emulator]
#
# The Mac is also the lead developer's computer, so the job keeps its caches
# and Android state under ~/.ci-runner instead of the personal ~/.gradle,
# ~/.npm, ~/.cache/firebase and ~/.android. With "firebase", the job fails
# early when a Firebase emulator port is taken. With "emulator", it also gets
# its own adb server and emulator port, checked the same way.
set -euo pipefail

ci_home="$HOME/.ci-runner"
# A console port in the range adb scans (5554-5584). The last slot keeps clear
# of emulators started by hand, which take the first free port from 5554.
emulator_port=5584
adb_server_port=5137
firebase_ports="9099 8080 5001 4400 4500"

with_firebase=false
with_emulator=false
for arg in "$@"; do
  case "$arg" in
    firebase) with_firebase=true ;;
    emulator) with_emulator=true ;;
    *) echo "usage: $0 [firebase] [emulator]" >&2; exit 2 ;;
  esac
done

# The runner's JAVA_HOME is JDK 21, but its PATH has only /usr/bin/java.
# firebase-tools runs "java" from PATH, so put JDK 21 first for every step.
java_bin="${JAVA_HOME:?JAVA_HOME is not set in the runner environment}/bin"
export PATH="$java_bin:$PATH"
echo "$java_bin" >> "$GITHUB_PATH"
java_version="$("$java_bin/java" -version 2>&1 | head -1)"
echo "$java_version"
case "$java_version" in
  *'"21.'*) ;;
  *) echo "::error::$java_bin/java is not JDK 21."; exit 1 ;;
esac

{
  echo "GRADLE_USER_HOME=$ci_home/gradle"
  echo "npm_config_cache=$ci_home/npm-cache"
  echo "FIREBASE_EMULATORS_PATH=$ci_home/firebase-emulators"
  echo "ANDROID_USER_HOME=$ci_home/android-user"
} >> "$GITHUB_ENV"

ports=""
$with_firebase && ports="$firebase_ports"
$with_emulator && ports="$ports $adb_server_port $emulator_port $((emulator_port + 1))"

busy=""
for port in $ports; do
  if lsof -nP -iTCP:"$port" -sTCP:LISTEN >/dev/null 2>&1; then
    busy="$busy $port"
    lsof -nP -iTCP:"$port" -sTCP:LISTEN || true
  fi
done
if [ -n "$busy" ]; then
  echo "::error::Ports already in use on the runner:$busy. Stop the Firebase emulators or Android emulator using them, then re-run the job."
  exit 1
fi

# Written only once the ports are known to be free: the clean-up script then
# stops whatever listens on them, which can only be this job's processes.
if $with_firebase; then
  echo "CI_FIREBASE_PORTS=$firebase_ports" >> "$GITHUB_ENV"
fi
if $with_emulator; then
  {
    # A fresh AVD for every job, removed with the job's temp directory.
    echo "ANDROID_AVD_HOME=$RUNNER_TEMP/avd"
    echo "ANDROID_ADB_SERVER_PORT=$adb_server_port"
    echo "ANDROID_SERIAL=emulator-$emulator_port"
    echo "CI_EMULATOR_PORT=$emulator_port"
  } >> "$GITHUB_ENV"
fi

echo "node $(node --version), npm $(npm --version)"
echo "ANDROID_HOME=${ANDROID_HOME:-unset}"
