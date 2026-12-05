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
    'shell am instrument '*)
        case "$MOCK_CASE" in
            failed_test) echo 'FAILURES!!!' ;;
            false_success) printf 'OK (1 test)\nProcess crashed\n' ;;
            bad_exit) echo 'OK (1 test)'; exit 1 ;;
            *) echo 'OK (1 test)' ;;
        esac ;;
    'shell input keyevent KEYCODE_WAKEUP'|'shell wm dismiss-keyguard'|'shell svc power stayon true'|'logcat -d -b crash -t 100'|'shell dumpsys activity activities') : ;;
    *) echo "Unexpected fake ADB command" >&2; exit 99 ;;
esac
"""

class EmulatorRunnerTests(unittest.TestCase):
    def exercise(self, case, expected, installs, instrumentation, serial="emulator-5554", missing=False):
        with tempfile.TemporaryDirectory(prefix="keyboard-qa-test-") as directory:
            root = Path(directory)
            for name, body in (("adb", FAKE_ADB), ("sleep", "#!/bin/sh\nexit 0\n")):
                path = root / name
                path.write_text(body, encoding="utf-8")
                path.chmod(0o700)
            log = root / "log"
            log.touch()
            for name in ("app.apk", "fixture.apk", "test.apk"):
                if not (missing and name == "test.apk"):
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
                ["/bin/bash", str(RUNNER), "app.apk", "fixture.apk", "test.apk"],
                cwd=root, env=env, capture_output=True, text=True, timeout=30,
            )
            commands = log.read_text(encoding="utf-8").splitlines()
            self.assertEqual(expected, result.returncode, result.stdout + result.stderr)
            self.assertEqual(installs, sum(" install -t " in c for c in commands))
            self.assertEqual(instrumentation, sum(" shell am instrument " in c for c in commands))
            if serial != "emulator-5554":
                self.assertEqual([], commands)
            return commands

    def test_healthy(self):
        self.exercise("healthy", 0, 3, 1)

    def test_preinstall_anr(self):
        self.exercise("anr", 1, 0, 0)

    def test_postinstall_anr(self):
        self.exercise("after_install", 1, 3, 0)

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

    def test_instrumentation_failure(self):
        self.exercise("failed_test", 1, 3, 1)

    def test_success_marker_with_crash_fails(self):
        self.exercise("false_success", 1, 3, 1)

    def test_success_marker_with_nonzero_exit_fails(self):
        self.exercise("bad_exit", 1, 3, 1)

if __name__ == "__main__":
    unittest.main()
