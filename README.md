# GoreeCloud Keyboard

Native Android-only, offline-first system keyboard. Development foundation, not a production release.

## Current candidate scope

User-enabled Android IME and Compose onboarding; English QWERTY, symbols, numeric/phone/date input, one-shot shift, candidate long-press and explicit-switch Caps Lock, space, deletion, editor action, switcher and hide controls. Privacy-safe baseline: no network permission, no learning, microphone, clipboard history, text analytics or storage of typed text. Password and no-personalized-learning metadata mark private input; unknown editor type fails closed. The previous exact debug artifact (370da8b, run 47517746887) passed physical lowercase/space, symbol and return transitions, digit input and deletion on one Android 17 phone. The new Caps Lock candidate still requires its own build and device validation. [Physical QA evidence](docs/RUNTIME_QA.md).

Build with JDK 17, Android SDK 36 and the checked-in Gradle wrapper:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

This is a development branch candidate. No prediction, gesture typing, themes, AI, handwriting, sync, CLI or ecosystem connector is represented as implemented. See [roadmap](docs/ROADMAP.md), [features](docs/FEATURES.md) and [objectives](docs/OBJECTIVES.md).

## Owner-local updates

Development candidate 0.1.1-dev uses versionCode 2; this is not a release. Hosted debug certificates are not durable signing identities. The local interactive signing helper requires a separately provisioned, recovered owner development key. Use the [read-only upgrade preflight and signing procedure](docs/DEVELOPMENT_SIGNING.md); no device update is implied.

## License

GoreeCloud-owned material is licensed under [MIT](LICENSE). Third-party materials retain their licenses and notices; see [NOTICE](NOTICE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
