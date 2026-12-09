# Third-party notices and dependency admission

The initial candidate references Kotlin, AndroidX Compose, Activity, Lifecycle, SavedState and JUnit via Gradle. License and transitive dependency inventory must be qualified before release; dependency declarations are not an assertion of completed rights or security audit. Android platform SDK is used through public APIs. No external keyboard engine, language model, dictionary, assets or executable packs are vendored. The GC UI token source is first-party MIT material referenced in NOTICE. Preserve upstream licenses and notices in distributions.

The generated Gradle 8.13 wrapper scripts and wrapper JAR retain their Apache-2.0 terms; see [wrapper license](LICENSES/Gradle-Wrapper-Apache-2.0.txt). The distribution SHA-256 is pinned in gradle-wrapper.properties.

Runtime QA candidates: AndroidX Test runner 1.7.0 and AndroidX Test JUnit 1.3.0 are test-only dependencies. ReactiveCircus/android-emulator-runner v2.38.0 (a421e43855164a8197daf9d8d40fe71c6996bb0d) is Apache-2.0 licensed CI tooling, not included in the APK. Review transitive dependencies before release.

CI artifact transfer uses pinned actions/upload-artifact v4.6.2 (ea165f8d65b6e75b540449e92b4886f43607fa02) and actions/download-artifact v4.3.0 (d3f86a106a0bac45b974a628896c90dbdf5c8093), CI tooling only.
