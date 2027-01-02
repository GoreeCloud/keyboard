#!/usr/bin/env bash
set -euo pipefail
: "${ANDROID_SERIAL:=emulator-5554}"
export ANDROID_SERIAL
[[ "$ANDROID_SERIAL" =~ ^emulator-[0-9]+$ ]] || { echo 'Refusing non-emulator serial'; exit 1; }
[[ "$(adb -s "$ANDROID_SERIAL" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 || "$(adb -s "$ANDROID_SERIAL" shell getprop ro.boot.qemu | tr -d '\r')" == 1 ]] || { echo 'Not an Android emulator'; exit 1; }
product_apk="${1:-app/build/outputs/apk/debug/app-debug.apk}"
fixture_apk="${2:-qa-fixture/build/outputs/apk/debug/qa-fixture-debug.apk}"
test_apk="${3:-qa-fixture/build/outputs/apk/androidTest/debug/qa-fixture-debug-androidTest.apk}"
storage_apk="${4:-app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk}"
[[ -f "$product_apk" && -f "$fixture_apk" && -f "$test_apk" && -f "$storage_apk" ]] || { echo 'Missing QA APKs'; exit 1; }
# Boot-complete alone is not evidence that the foreground is usable.
# Read-only checks are bounded; do not dismiss ANRs or retry failed input.
shell() { timeout 10s adb -s "$ANDROID_SERIAL" shell "$@"; }
readiness() {
    local boot provisioned setup focus
    boot="$(shell getprop sys.boot_completed | tr -d '\r')" || return 1
    provisioned="$(shell settings get global device_provisioned | tr -d '\r')" || return 1
    setup="$(shell settings get secure user_setup_complete | tr -d '\r')" || return 1
    focus="$(shell dumpsys window | grep 'mCurrentFocus=' | head -1)" || return 1
    [[ "$boot" == 1 && "$provisioned" == 1 && "$setup" == 1 ]] || return 1
    [[ "$focus" == *com.android.launcher3/* ]] || return 1
    [[ "$focus" != *'Not Responding'* && "$focus" != *'Application Error'* ]] || return 1
}
wait_foreground() {
    local stable=0 attempt
    for ((attempt=1; attempt<=30; attempt++)); do
        if readiness; then
            stable=$((stable + 1))
            if (( stable >= 3 )); then
                echo 'Emulator readiness: three consecutive provisioned launcher focus samples'
                return 0
            fi
        else
            stable=0
        fi
        sleep 2
    done
    echo 'ENVIRONMENT FAILURE: disposable emulator did not establish stable launcher focus' >&2
    shell dumpsys window | grep -E 'mCurrentFocus=|mFocusedApp=' | head -12 || true
    return 1
}
shell input keyevent KEYCODE_WAKEUP
shell wm dismiss-keyguard
shell svc power stayon true
wait_foreground
adb -s "$ANDROID_SERIAL" install -t "$product_apk"
adb -s "$ANDROID_SERIAL" install -t "$fixture_apk"
adb -s "$ANDROID_SERIAL" install -t "$test_apk"
adb -s "$ANDROID_SERIAL" install -t "$storage_apk"
# Installation can cause resource pressure; verify foreground again before instrumentation.
wait_foreground
out="$(mktemp)"
trap 'rm -f "$out"' EXIT
# Storage qualification is independent and mandatory before the UI test.
set +e
timeout 120s adb -s "$ANDROID_SERIAL" shell am instrument -w -r -e class com.goreecloud.keyboard.storage.EncryptedStorageRuntimeTest com.goreecloud.keyboard.test/androidx.test.runner.AndroidJUnitRunner | tee "$out"
rc=${PIPESTATUS[0]}
set -e
if (( rc != 0 )) || ! grep -Fxq 'OK (1 test)' "$out" || grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=|Process crashed' "$out"; then
    echo 'Encrypted storage runtime test failed' >&2
    exit 1
fi
wait_foreground
set +e
adb -s "$ANDROID_SERIAL" shell am instrument -w -r -e class com.goreecloud.keyboard.qa.KeyboardRuntimeTest com.goreecloud.keyboard.qa.test/androidx.test.runner.AndroidJUnitRunner | tee "$out"
rc=${PIPESTATUS[0]}
set -e
if (( rc != 0 )) || ! grep -Fq 'OK (1 test)' "$out" || grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=|Process crashed' "$out"; then
    echo 'Runtime test failed; bounded synthetic mode trace from debug APK:' >&2
    # Accept only the exact closed-vocabulary trace format. Logcat output is
    # untrusted; never forward arbitrary messages or multiline payloads.
    # Do not select only the final 200 global log records: unrelated teardown
    # messages can displace earlier mode events before the tag filter runs.
    timeout 10s adb -s "$ANDROID_SERIAL" logcat -d -v raw -s GCKeyboardModeQA:D '*:S' 2>/dev/null |
        LC_ALL=C grep -Ex 'event=(BEGIN|END|SHIFT_REQUEST|CAPS_REQUEST|SYMBOLS_REQUEST|APPLIED|REJECT|RENDER|USAGE_DONE) generation=[0-9]{1,19} symbols=(true|false) case=(LOWER|SHIFT|CAPS_LOCK)' |
        tail -64 || true
    echo 'Crash buffer from disposable synthetic emulator:' >&2
    adb -s "$ANDROID_SERIAL" logcat -d -b crash -t 100 || true
    adb -s "$ANDROID_SERIAL" shell dumpsys window | grep -E 'mCurrentFocus=|mFocusedApp=|mShowingLockscreen=' | head -12 || true
    adb -s "$ANDROID_SERIAL" shell dumpsys activity activities | grep -E 'topResumedActivity=|mResumedActivity=|mLastPausedActivity=' | head -12 || true
    exit 1
fi
