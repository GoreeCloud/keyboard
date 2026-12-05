# Isolated Android runtime QA

The runtime job installs the product and instrumentation APKs in a disposable hosted Android 36 emulator only. The test APK contains a separate synthetic editor activity; it is not part of the product APK. Instrumentation refuses physical devices, uses accessibility metadata and real injected touch events only in the test, and restores the emulator's previous IME configuration. No production accessibility service or user-data capture is introduced.

The test covers real selection of the IME, text insertion, shift, space, backspace, symbol mode, selected-text deletion, Next editor action, password and no-learning status, numeric layout and keyboard dismissal. All input is synthetic. This is one end-to-end smoke test, not proof of cross-app, accessibility, visual fidelity, latency or all privacy behaviors.

Run the hosted job with a fresh emulator. Never run the harness against a personal phone; it changes the default IME inside the disposable QA environment. The hosted workflow uses a pinned Apache-2.0 emulator runner action, separate from the product. Test APK and dependency qualification are distinct from release packaging. See the GitHub check for actual execution outcome.

## CI resilience
Run 47509098684 failed during Gradle dependency resolution because Maven Central returned HTTP 429; the runtime job was skipped, so there is no runtime result. The build wrapper retries at most twice, only on explicit HTTP 429, and returns failures without masking them. Foundation uploads the exact tested APK pair with SHA-256 manifest; runtime downloads that same-run artifact and verifies both hashes before installing. No second Gradle dependency resolution or untrusted mirror is needed. The temporary CI artifacts expire after three days.
