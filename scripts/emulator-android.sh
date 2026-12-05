#!/usr/bin/env bash
set -euo pipefail

ANDROID_SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$ANDROID_SDK" ]; then
    echo "Set ANDROID_HOME or ANDROID_SDK_ROOT before launching the Android emulator." >&2
    exit 2
fi
AVD_NAME="${VIPI_AVD:-${1:-}}"
if [ -z "$AVD_NAME" ]; then
    echo "Usage: VIPI_AVD=<avd-name> $0 [avd-name]" >&2
    exit 2
fi
PORT="${VIPI_EMULATOR_PORT:-5620}"

exec "$ANDROID_SDK/emulator/emulator" \
    -avd "$AVD_NAME" \
    -port "$PORT" \
    -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics \
    -skip-adb-auth -accel on -cores 2 -memory 3072 \
    -gpu swiftshader_indirect -camera-back none -camera-front none \
    -netdelay none -netspeed full
