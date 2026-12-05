#!/usr/bin/env bash
set -euo pipefail
# No physical phone or existing local AVD may be modified by this workflow.
: "${ANDROID_SERIAL:=emulator-5554}"
export ANDROID_SERIAL
[[ "$ANDROID_SERIAL" =~ ^emulator-[0-9]+$ ]] || { echo 'Refusing non-emulator serial'; exit 1; }
[[ "$(adb -s "$ANDROID_SERIAL" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 || "$(adb -s "$ANDROID_SERIAL" shell getprop ro.boot.qemu | tr -d '\r')" == 1 ]] || { echo 'Not an Android emulator'; exit 1; }
# Install only the two CI-built APKs, not any APK on a personal device.
product_apk="${1:-app/build/outputs/apk/debug/app-debug.apk}"
test_apk="${2:-app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk}"
[[ -f "$product_apk" && -f "$test_apk" ]] || { echo "Missing QA APKs"; exit 1; }
adb -s "$ANDROID_SERIAL" install -t "$product_apk"
adb -s "$ANDROID_SERIAL" install -t "$test_apk"
out="$(mktemp)"
trap 'rm -f "$out"' EXIT
adb -s "$ANDROID_SERIAL" shell am instrument -w -r -e class com.goreecloud.keyboard.qa.KeyboardRuntimeTest com.goreecloud.keyboard.test/androidx.test.runner.AndroidJUnitRunner | tee "$out"
grep -Fq 'OK (1 test)' "$out"
! grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=|Process crashed' "$out"
