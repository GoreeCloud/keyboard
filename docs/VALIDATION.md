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

## Dependency vulnerability review — December 23, 2026
Source `175f0d3`. I resolved the actual Gradle dependency graphs and checked every exact version against OSV and the GitHub Advisory Database. A known-vulnerable `log4j-core` 2.14.1 was found by both, so an empty result was not a failed query.

| Scope | Artifacts | Known advisories before | After |
| --- | --- | --- | --- |
| Shipped in the release app | 87 | 0 | 0 |
| Fixture and instrumentation | 19 | 0 | 0 |
| Build tools (root plugin classpath) | 149 | 50 in 13 packages | 0 |
| Pinned GitHub Actions | 6 | 0 | 0 |

The build-tool findings came from versions requested by the Android Gradle plugin: Netty, Bouncy Castle, Guava, Commons Compress, jose4j and JDOM. None of them ship in the app. The root build now requires fixed releases of the same libraries. The debug app was built from the same source with the old and the new build tools: all 108 files in the two packages are identical, signatures aside. All 201 unit tests and lint pass.

**Closed the same day:** `GHSA-r937-wjx7-w2jp` (CVE-2026-53914, medium), unsafe deserialization in the Kotlin build cache. The project now uses Kotlin 2.4.21, which has the fix. Kotlin 2.5.0 was not chosen because it needs Gradle 8.14 or later. Google lists D8/R8 9.1.29 as the minimum for Kotlin 2.4, and Android plugin 8.13.2 bundles 8.13.19, so `settings.gradle.kts` loads D8/R8 9.1.57 from Google's Maven repository ahead of the bundled copy. The markers in the built debug and release packages show that D8 9.1.57 compiled them. After the change, neither database lists an advisory for the 151 build artifacts or the 87 shipped ones. The only shipped libraries that changed are the Kotlin standard library artifacts, from 2.3.10 to 2.4.21. All 201 unit tests, lint, the release assembly and the offline permission check pass.

**Not covered:** tools that the Android plugin resolves separately, such as lint; the Gradle distribution, JDK and Android SDK; undisclosed problems; and the app's own code. This is not a release clearance. Repeat it on the exact release revision.
