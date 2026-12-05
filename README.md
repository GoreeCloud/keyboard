# GoreeCloud Keyboard

Native Android-only, offline-first system keyboard. Development foundation, not a production release.

## Current candidate scope

User-enabled Android IME and Compose onboarding; English QWERTY, symbols, numeric/phone/date input, one-shot shift, space, deletion, editor action, switcher and hide controls. Privacy-safe baseline: no network permission, no learning, microphone, clipboard history, text analytics or storage of typed text. Password and no-personalized-learning metadata mark private input; unknown editor type fails closed. System and editor behavior require device validation.

Build with JDK 17, Android SDK 36 and the checked-in Gradle wrapper:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

This is a development branch candidate. No prediction, gesture typing, themes, AI, handwriting, sync, CLI or ecosystem connector is represented as implemented. See [roadmap](docs/ROADMAP.md), [features](docs/FEATURES.md) and [objectives](docs/OBJECTIVES.md).

## License

GoreeCloud-owned material is licensed under [MIT](LICENSE). Third-party materials retain their licenses and notices; see [NOTICE](NOTICE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
