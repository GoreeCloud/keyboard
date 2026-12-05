# Native foundation validation — 2026-12-05

## Local evidence
- Greenfield source based on current protected main c5bcfaa3a48890eebe5023dfb5be79a722c05ab9; no retired branch imported.
- AGP 8.13.2, Kotlin 2.3.10, Gradle 8.13 with distribution checksum; compile/target SDK 36, min SDK 29, JVM target 17. Built with existing Temurin 21 compiler; CI configured for JDK 17.
- assembleDebug, testDebugUnitTest, lintDebug: passed on final hardened source. Kotlin policy tests: 6 passed, zero failures. Python permission gate: 6 passed, zero failures.
- Final lint: 0 errors, 9 warnings (SDK/dependency freshness), 2 hints. No claim of dependency security audit or latest-SDK acceptance.
- APK requested only the app-specific DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION; no Android platform permissions requested. Manifest verifies BIND_INPUT_METHOD, disabled backups and cleartext traffic, data extraction exclusions.
- No device install, emulator, visual acceptance, runtime/editor compatibility, MIPS, performance qualification, or production release. Source is a development candidate only.
- GitHub CI is separate from local evidence; do not merge or qualify a release until required review and checks are complete.

## Next acceptance
Exercise setup and keyboard selection, actual text commit, deletion/selection, editor action, sensitive-field transitions, light/dark, landscape and TalkBack on dedicated synthetic-data QA devices. Validate GC UI visual references, dependency licensing/SBOM/security, target SDK and integration applicability. Retain truthful unsupported feature status.

## Hosted CI provisioning correction
First GitHub run 47508284203 failed before application compilation: sdkmanager was not available. The workflow now uses pinned MIT-licensed android-actions/setup-android v4.0.4 (be39fa834029ff78f1a44aa3bb0819b8fc2bd8fd), reviewed action metadata and installer source, before installing SDK packages. The local APK and runtime source are unchanged; remote rerun outcome remains separate.
