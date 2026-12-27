# Changelogs

## 2026-12-27 — swipe typing, first part (not a release)
- Added our own offline word finder for swipe typing, with a 50,000-word US English list from the Android Open Source Project (Apache 2.0). It is unit tested and **not connected to the keyboard yet**; see `docs/SWIPE_TYPING.md`.

## 2026-12-23 — development candidate (not a release)
- Security: require fixed versions of build tools with published advisories. No shipped library had a known advisory. Kotlin moved from 2.3.10 to 2.4.21, with D8/R8 9.1.57, to clear the last one; see `docs/VALIDATION.md`.
- Unified the clipboard, dictionary, documentation and browser hand-off work into one candidate that passed foundation and emulator checks at `175f0d3`.
- Labelled the online dictionary controls for accessibility.
- Corrected `SECURITY.md`, which still said that the app had no clipboard or personalization.

## 2026-12-05 — development candidates (not a release)
- Prior 370da8b debug artifact: approved icon, offline manifest, physical basic typing and symbol transition passed; hosted runtime failed.
- New candidate: session-scoped one-shot shift and long-press Caps Lock, seven unit tests and extended real-touch assertions. Qualification pending.
- Added read-only owner update preflight and 15 regression cases; signing-key provisioning and migration remain blocked.
- Reserve development version 0.1.1-dev (versionCode 2); add owner-interactive signing helper, non-signature payload verification, and nine unit cases. Runtime and owner key qualification remain pending.
- Add explicit accessible Caps Lock switch in text toolbar, preserve long-press and extend real-touch assertions. Both paths remain runtime candidates.
