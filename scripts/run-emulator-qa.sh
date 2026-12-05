#!/usr/bin/env bash
set -euo pipefail
: "${ANDROID_SERIAL:=emulator-5554}"
export ANDROID_SERIAL
[[ "$ANDROID_SERIAL" =~ ^emulator-[0-9]+$ ]] || { echo 'Refusing non-emulator serial'; exit 1; }
[[ "$(adb -s "$ANDROID_SERIAL" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 || "$(adb -s "$ANDROID_SERIAL" shell getprop ro.boot.qemu | tr -d '\r')" == 1 ]] || { echo 'Not an Android emulator'; exit 1; }
product_apk="${1:-app/build/outputs/apk/debug/app-debug.apk}"
fixture_apk="${2:-qa-fixture/build/outputs/apk/debug/qa-fixture-debug.apk}"
test_apk="${3:-qa-fixture/build/outputs/apk/androidTest/debug/qa-fixture-debug-androidTest.apk}"
[[ -f "$product_apk" && -f "$fixture_apk" && -f "$test_apk" ]] || { echo 'Missing QA APKs'; exit 1; }
# CI-only emulator readiness: boot completed is not the same as an unlocked foreground.
adb -s "$ANDROID_SERIAL" shell input keyevent KEYCODE_WAKEUP
adb -s "$ANDROID_SERIAL" shell wm dismiss-keyguard
adb -s "$ANDROID_SERIAL" shell svc power stayon true
for setting in 'global device_provisioned' 'secure user_setup_complete'; do
    read -r namespace key <<< "$setting"
    value="$(adb -s "$ANDROID_SERIAL" shell settings get "$namespace" "$key" | tr -d '\r')"
    echo "Emulator readiness: $key=$value"
done
adb -s "$ANDROID_SERIAL" shell dumpsys window | grep -E 'mCurrentFocus=|mFocusedApp=|mShowingLockscreen=' | head -12 || true
adb -s "$ANDROID_SERIAL" install -t "$product_apk"
adb -s "$ANDROID_SERIAL" install -t "$fixture_apk"
adb -s "$ANDROID_SERIAL" install -t "$test_apk"
out="$(mktemp)"
trap 'rm -f "$out"' EXIT
set +e
adb -s "$ANDROID_SERIAL" shell am instrument -w -r -e class com.goreecloud.keyboard.qa.KeyboardRuntimeTest com.goreecloud.keyboard.qa.test/androidx.test.runner.AndroidJUnitRunner | tee "$out"
rc=${PIPESTATUS[0]}
set -e
if (( rc != 0 )) || ! grep -Fq 'OK (1 test)' "$out" || grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=|Process crashed' "$out"; then
    echo 'Runtime test failed; crash buffer from disposable synthetic emulator:' >&2
    adb -s "$ANDROID_SERIAL" logcat -d -b crash -t 100 || true
    adb -s "$ANDROID_SERIAL" shell dumpsys window | grep -E 'mCurrentFocus=|mFocusedApp=|mShowingLockscreen=' | head -12 || true
    adb -s "$ANDROID_SERIAL" shell dumpsys activity activities | grep -E 'topResumedActivity=|mResumedActivity=|mLastPausedActivity=' | head -12 || true
    exit 1
fi
