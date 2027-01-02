# GoreeCloud Keyboard

Native Android-only, offline-first system keyboard for the GoreeCloud personal and family ecosystem. Development candidate, not a production release.

## Current candidate scope

- **Typing:** swipe typing, word suggestions, fixes with undo, capitals where the text box asks for them, held letters for accents and symbols, double-tap or hold Shift for Caps Lock, cursor and word delete by sliding. US English. See [typing help](docs/SWIPE_TYPING.md).
- **Keyboard:** letters, symbols, number, phone and date layouts, emoji with search, saved items to paste, one-handed mode, number row, light and dark, four colors.
- **App:** first-use setup and settings. Saved items ([Clipboard Studio](docs/CLIPBOARD_STUDIO.md)), your own words, topics and reviewed word packs ([Dictionary Studio](docs/DICTIONARY_STUDIO.md)). An optional lookup hands one confirmed word to an external browser.
- **Private boxes:** in password, PIN and no-learning boxes, all of this help is off and the text around the cursor is never read.
- **Offline at first:** typing, swiping, fixes and suggestions never need the internet. AI writing help, translation, word meanings and word packs do; they are off until you turn internet on, and work only when you tap. Optional counts of layout switches and Caps Lock are off by default and stay on the phone.

## Build and qualification

Use JDK 17, Android SDK 36 and the checked-in Gradle wrapper:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The unified candidate [ef81c1c](https://github.com/GoreeCloud/keyboard/commit/ef81c1c563ba71931c724729a454b54ee40ff7a3) passed foundation and hosted Android storage/editor instrumentation ([run 49543220333](https://github.com/GoreeCloud/keyboard/actions/runs/49543220333)). Expanded filtered clipboard coverage passed on [baeee034](https://github.com/GoreeCloud/keyboard/commit/baeee034a310c895709d861f8622b710552a75b2) ([run 49543421735](https://github.com/GoreeCloud/keyboard/actions/runs/49543421735)). These are exact historical development checkpoints, not test results for subsequent revisions. The earlier debug build 370da8b passed limited basic physical-device input; current physical-device, visual, accessibility, performance, installation, recovery and applicable MIPS gates remain open. See [runtime QA](docs/RUNTIME_QA.md), [feature scope](docs/FEATURES.md) and [roadmap](docs/ROADMAP.md).

Multilingual typing, voice, handwriting, AI, sync, widgets and ecosystem connections are not built. Nothing here is released or qualified for production. No user data belongs in public CI.

## Owner-local updates

Development version 0.1.3-dev (versionCode 4) is not a release. Hosted debug certificates are not durable signing identities. Use a separately provisioned, recovered owner development key and the [read-only upgrade preflight and signing procedure](docs/DEVELOPMENT_SIGNING.md); do not bypass Android update-signature enforcement or remove existing user data. No device update is implied.

## License

GoreeCloud-owned material is licensed under [MIT](LICENSE). Third-party materials retain their licenses and notices; see [NOTICE](NOTICE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
