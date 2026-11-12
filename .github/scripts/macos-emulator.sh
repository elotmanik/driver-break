#!/usr/bin/env bash
# Starts or stops the Android emulator of an instrumented-test job on the
# self-hosted Mac runner. GitHub-hosted runners use
# reactivecircus/android-emulator-runner instead: on the Mac that action would
# accept every SDK licence and update the runner's SDK, which stays managed by
# ci-runner-platform.
#
#   macos-emulator.sh start <api-level> <target> <arch>
#   macos-emulator.sh stop
#
# Needs the variables written by prepare-self-hosted-runner.sh.
set -euo pipefail

port="${CI_EMULATOR_PORT:?run prepare-self-hosted-runner.sh first}"
serial="emulator-$port"
pid_file="$RUNNER_TEMP/emulator.pid"
log_file="$RUNNER_TEMP/emulator.log"
boot_timeout_seconds=600

start() {
  local api_level="$1" target="$2" arch="$3"
  local package="system-images;android-$api_level;$target;$arch"
  local avd="ci-api$api_level"

  if [ ! -d "$ANDROID_HOME/system-images/android-$api_level/$target/$arch" ]; then
    echo "::error::$package is not installed in $ANDROID_HOME. Install it with ci-runner-platform."
    exit 1
  fi

  mkdir -p "$ANDROID_AVD_HOME"
  # Same defaults as android-emulator-runner: no device profile, no custom image.
  echo no | avdmanager create avd --force -n "$avd" --package "$package"

  nohup "$ANDROID_HOME/emulator/emulator" -avd "$avd" -port "$port" \
    -no-window -gpu swiftshader_indirect -noaudio -no-boot-anim -camera-back none \
    -no-snapshot -no-metrics >"$log_file" 2>&1 &
  echo $! >"$pid_file"
  echo "Emulator $serial started (pid $(cat "$pid_file")), log in $log_file"

  local waited=0
  until [ "$(adb -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; do
    if ! kill -0 "$(cat "$pid_file")" 2>/dev/null; then
      echo "::error::The emulator exited before it finished booting."
      tail -50 "$log_file"
      exit 1
    fi
    if [ "$waited" -ge "$boot_timeout_seconds" ]; then
      echo "::error::The emulator did not boot within $boot_timeout_seconds seconds."
      tail -50 "$log_file"
      exit 1
    fi
    sleep 2
    waited=$((waited + 2))
  done
  echo "Emulator booted after about $waited seconds."

  # What android-emulator-runner does with disable-animations: true.
  adb -s "$serial" shell input keyevent 82
  adb -s "$serial" shell settings put global window_animation_scale 0.0
  adb -s "$serial" shell settings put global transition_animation_scale 0.0
  adb -s "$serial" shell settings put global animator_duration_scale 0.0
}

stop() {
  if [ -f "$pid_file" ]; then
    local pid
    pid="$(cat "$pid_file")"
    adb -s "$serial" emu kill >/dev/null 2>&1 || true
    for _ in $(seq 1 30); do
      kill -0 "$pid" 2>/dev/null || break
      sleep 1
    done
    if kill -0 "$pid" 2>/dev/null; then
      echo "The emulator did not stop after emu kill, killing pid $pid."
      kill -9 "$pid" 2>/dev/null || true
    fi
    rm -f "$pid_file"
  fi
  # Only this job's adb server, on ANDROID_ADB_SERVER_PORT.
  adb kill-server >/dev/null 2>&1 || true
  rm -rf "$ANDROID_AVD_HOME"
}

case "${1:-}" in
  start) shift; start "$@" ;;
  stop) stop ;;
  *) echo "usage: $0 start <api-level> <target> <arch> | stop" >&2; exit 2 ;;
esac
