"""Host-only QA runner regression tests. All ADB commands hit a private fake."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

RUNNER = Path(__file__).resolve().with_name("run-emulator-qa.sh")
FAKE_ADB = r"""#!/bin/bash
set -eu
printf '%s\n' "$*" >> "$MOCK_LOG"
[[ "$1" == -s && "$2" == emulator-5554 ]] || exit 99
shift 2
case "$*" in
    'shell getprop ro.kernel.qemu'|'shell getprop ro.boot.qemu')
        if [[ "$MOCK_CASE" == not_qemu ]]; then echo 0; else echo 1; fi ;;
    'shell getprop sys.boot_completed') echo 1 ;;
    'shell settings get global device_provisioned')
        if [[ "$MOCK_CASE" == unprovisioned ]]; then echo 0; else echo 1; fi ;;
    'shell settings get secure user_setup_complete') echo 1 ;;
    'shell dumpsys window')
        count=0
        if [[ -f "$MOCK_COUNT" ]]; then read -r count < "$MOCK_COUNT"; fi
        count=$((count + 1))
        echo "$count" > "$MOCK_COUNT"
        if [[ "$MOCK_CASE" == anr || ( "$MOCK_CASE" == after_install && -f "$MOCK_INSTALLED" ) ]]; then
            echo 'mCurrentFocus=Window{ Application Not Responding: com.android.systemui}'
        elif [[ "$MOCK_CASE" == alternating && $((count % 2)) == 0 ]]; then
            echo 'mCurrentFocus=null'
        else
            echo 'mCurrentFocus=Window{ u0 com.android.launcher3/.Launcher}'
        fi ;;
    install*)
        touch "$MOCK_INSTALLED"
        if [[ "$MOCK_CASE" == install_failure ]]; then exit 1; fi
        echo Success ;;
    'shell am instrument '*EncryptedStorageRuntimeTest*)
        if [[ "$MOCK_CASE" == storage_failure ]]; then echo 'FAILURES!!!'; else echo 'OK (1 test)'; fi ;;
    'shell am instrument '*)
        case "$MOCK_CASE" in
            failed_test|trace_failure|trace_unavailable|trace_overflow) echo 'FAILURES!!!' ;;
            false_success) printf 'OK (1 test)\nProcess crashed\n' ;;
            bad_exit) echo 'OK (1 test)'; exit 1 ;;
            *) echo 'OK (1 test)' ;;
        esac ;;
    "logcat -d -v raw -s GCKeyboardModeQA:D *:S")
        if [[ "$MOCK_CASE" == trace_unavailable ]]; then echo "untrusted synthetic stderr" >&2; exit 1; fi
        if [[ "$MOCK_CASE" == trace_overflow ]]; then
            for i in {1..80}; do echo "event=APPLIED generation=$i symbols=false case=LOWER"; done
        else
            printf '%s\n' 'event=CAPS_REQUEST generation=7 symbols=false case=LOWER' 'event=APPLIED generation=7 symbols=false case=CAPS_LOCK' 'event=RENDER generation=7 symbols=false case=CAPS_LOCK' 'event=USAGE_DONE generation=7 symbols=false case=CAPS_LOCK' 'unrelated synthetic message' 'event=APPLIED generation=7 symbols=false case=CAPS_LOCK extra=synthetic' 'event=UNKNOWN generation=7 symbols=false case=LOWER'
        fi ;;
    'shell input keyevent KEYCODE_WAKEUP'|'shell wm dismiss-keyguard'|'shell svc power stayon true'|'logcat -d -b crash -t 100'|'shell dumpsys activity activities') : ;;
    *) echo "Unexpected fake ADB command" >&2; exit 99 ;;
esac
"""

class EmulatorRunnerTests(unittest.TestCase):
    def exercise(self, case, expected, installs, instrumentation, serial="emulator-5554", missing=False, output=False):
        with tempfile.TemporaryDirectory(prefix="keyboard-qa-test-") as directory:
            root = Path(directory)
            for name, body in (("adb", FAKE_ADB), ("sleep", "#!/bin/sh\nexit 0\n")):
                path = root / name
                path.write_text(body, encoding="utf-8")
                path.chmod(0o700)
            log = root / "log"
            log.touch()
            for name in ("app.apk", "fixture.apk", "test.apk", "storage.apk"):
                if not (missing and name == "storage.apk"):
                    (root / name).touch()
            # No inherited ADB_SERVER_SOCKET or shell startup environment.
            # Fake ADB is always first, and any unexpected command fails closed.
            env = {
                "PATH": str(root) + ":/usr/bin:/bin",
                "HOME": str(root),
                "TMPDIR": str(root),
                "ANDROID_SERIAL": serial,
                "MOCK_CASE": case,
                "MOCK_LOG": str(log),
                "MOCK_INSTALLED": str(root / "installed"),
                "MOCK_COUNT": str(root / "count"),
                "LC_ALL": "C",
            }
            result = subprocess.run(
                ["/bin/bash", str(RUNNER), "app.apk", "fixture.apk", "test.apk", "storage.apk"],
                cwd=root, env=env, capture_output=True, text=True, timeout=30,
            )
            commands = log.read_text(encoding="utf-8").splitlines()
            self.assertEqual(expected, result.returncode, result.stdout + result.stderr)
            self.assertEqual(installs, sum(" install -t " in c for c in commands))
            self.assertEqual(instrumentation, sum(" shell am instrument " in c for c in commands))
            if serial != "emulator-5554":
                self.assertEqual([], commands)
            return (commands, result.stdout + result.stderr) if output else commands

    def test_healthy(self):
        commands = self.exercise("healthy", 0, 4, 2)
        self.assertFalse(any(" logcat " in c for c in commands))

    def test_preinstall_anr(self):
        self.exercise("anr", 1, 0, 0)

    def test_postinstall_anr(self):
        self.exercise("after_install", 1, 4, 0)

    def test_unprovisioned(self):
        self.exercise("unprovisioned", 1, 0, 0)

    def test_intermittent_focus_never_qualifies(self):
        self.exercise("alternating", 1, 0, 0)

    def test_physical_serial_rejected_without_adb(self):
        self.exercise("healthy", 1, 0, 0, serial="physical-device")

    def test_emulator_serial_without_qemu_rejected(self):
        self.exercise("not_qemu", 1, 0, 0)

    def test_missing_apk(self):
        self.exercise("healthy", 1, 0, 0, missing=True)

    def test_install_failure(self):
        self.exercise("install_failure", 1, 1, 0)

    def test_storage_failure_prevents_ui_test(self):
        self.exercise("storage_failure", 1, 4, 1)

    def test_instrumentation_failure(self):
        self.exercise("failed_test", 1, 4, 2)

    def test_success_marker_with_crash_fails(self):
        self.exercise("false_success", 1, 4, 2)

    def test_success_marker_with_nonzero_exit_fails(self):
        self.exercise("bad_exit", 1, 4, 2)

    def test_mode_trace_is_strictly_filtered_on_failure(self):
        commands, output = self.exercise("trace_failure", 1, 4, 2, output=True)
        trace = [c for c in commands if "logcat -d -v raw -s GCKeyboardModeQA:D" in c]
        self.assertEqual(1, len(trace))
        self.assertNotIn(" -t ", trace[0])
        self.assertIn("event=CAPS_REQUEST generation=7 symbols=false case=LOWER", output)
        self.assertIn("event=APPLIED generation=7 symbols=false case=CAPS_LOCK", output)
        self.assertIn("event=RENDER generation=7 symbols=false case=CAPS_LOCK", output)
        self.assertIn("event=USAGE_DONE generation=7 symbols=false case=CAPS_LOCK", output)
        self.assertNotIn("unrelated synthetic message", output)
        self.assertNotIn("extra=synthetic", output)
        self.assertNotIn("event=UNKNOWN", output)

    def test_missing_mode_trace_does_not_mask_test_failure(self):
        commands, output = self.exercise("trace_unavailable", 1, 4, 2, output=True)
        self.assertTrue(any("GCKeyboardModeQA:D" in c for c in commands))
        self.assertIn("Runtime test failed", output)
        self.assertNotIn("untrusted synthetic stderr", output)

    def test_mode_trace_output_is_bounded(self):
        _, output = self.exercise("trace_overflow", 1, 4, 2, output=True)
        events = [line for line in output.splitlines() if line.startswith("event=")]
        self.assertEqual(64, len(events))
        self.assertTrue(events[0].startswith("event=APPLIED generation=17 "))
        self.assertTrue(events[-1].startswith("event=APPLIED generation=80 "))


if __name__ == "__main__":
    unittest.main()
