# GoreeCloud Keyboard

Native Android-only, offline-first system keyboard for the GoreeCloud personal and family ecosystem. Development candidate, not a production release.

## Current candidate scope

- Native Android IME and Compose settings: English QWERTY, symbols, numeric/phone/date layouts, one-shot Shift, Caps Lock, space, deletion, editor actions, IME switcher and hide controls. Private, no-learning and unsupported-editor policies restrict eligible behavior.
- [Clipboard Studio](docs/CLIPBOARD_STUDIO.md): explicitly saved encrypted plain-text items, editable titles, pins, expiry, search, sorting, color filters and manual ordering, including filtered reordering. No automatic capture, background history, direct IME clipboard toolbar or sync.
- [Dictionary Studio](docs/DICTIONARY_STUDIO.md): offline practice suggestions, curated vocabulary, explicitly managed personal words and reviewed starter packs. Optional online lookup requires a bounded user-entered term and separate confirmation before handing off to an external browser/reference app. The browser may use its own network and retain the query. Keyboard itself has no INTERNET permission.
- Optional on-device analytics, off by default: only layout switches and explicit Caps Lock counts, no raw typing, app identifiers, tracking or network transfer. Disabling clears counts.
- A debug-only synthetic Rhythm experiment exercises composition and acknowledged word admission in the QA fixture. Ordinary IME live suggestions are not enabled; the release implementation disables the experiment.

## Build and qualification

Use JDK 17, Android SDK 36 and the checked-in Gradle wrapper:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The unified candidate [ef81c1c](https://github.com/GoreeCloud/keyboard/commit/ef81c1c563ba71931c724729a454b54ee40ff7a3) passed foundation and hosted Android storage/editor instrumentation ([run 49543220333](https://github.com/GoreeCloud/keyboard/actions/runs/49543220333)). Expanded filtered clipboard coverage passed on [baeee034](https://github.com/GoreeCloud/keyboard/commit/baeee034a310c895709d861f8622b710552a75b2) ([run 49543421735](https://github.com/GoreeCloud/keyboard/actions/runs/49543421735)). These are exact historical development checkpoints, not test results for subsequent revisions. The earlier debug build 370da8b passed limited basic physical-device input; current physical-device, visual, accessibility, performance, installation, recovery and applicable MIPS gates remain open. See [runtime QA](docs/RUNTIME_QA.md), [feature scope](docs/FEATURES.md) and [roadmap](docs/ROADMAP.md).

No general live prediction, gesture typing, multilingual delivery, microphone, handwriting, AI, cloud sync, CLI or ecosystem connector is represented as released or qualified. No user data belongs in public CI.

## Owner-local updates

Development version 0.1.1-dev (versionCode 2) is not a release. Hosted debug certificates are not durable signing identities. Use a separately provisioned, recovered owner development key and the [read-only upgrade preflight and signing procedure](docs/DEVELOPMENT_SIGNING.md); do not bypass Android update-signature enforcement or remove existing user data. No device update is implied.

## License

GoreeCloud-owned material is licensed under [MIT](LICENSE). Third-party materials retain their licenses and notices; see [NOTICE](NOTICE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
