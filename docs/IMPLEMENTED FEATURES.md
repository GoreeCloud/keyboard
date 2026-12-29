# Implemented features

Development source, not a production release:

- Native Android IME with letters, symbols, number, phone and date layouts, one-shot Shift, Caps Lock by holding or rapidly double-tapping Shift, editor actions and an editor privacy policy.
- Swipe typing with our own offline word finder, a 50,000-word US English list, and other words to choose from.
- Suggestions, fixes with undo, automatic capitals, full stop on two spaces, cursor and word delete by sliding, held letters.
- Emoji with search and recents, saved items to paste, one-handed mode, number row, key height, letter size, light and dark, four colors, swipe trail and opening animation.
- First-use setup, and settings for typing, look, saved items, words, privacy, AI (off), GoreeCloud Labs and Support.
- Encrypted saved items with titles, pins, expiry, color, filters, sorting and manual order. No automatic history or sync.
- Encrypted personal words, topics, reviewed word packs and an optional, separately confirmed external dictionary lookup.
- Local counts of layout switches and Caps Lock, off by default. No typed text and no network.
- Debug-only synthetic composition experiment. It is disabled in release builds.

The December 29 double-tap path passed 238 unit tests (three new); real-touch acceptance remains pending. Swipe typing and the new screens are tested with unit tests and an emulator. A phone test with a real hand is still open.

Exact candidate ef81c1c passed foundation and runtime in [49543220333](https://github.com/GoreeCloud/keyboard/actions/runs/49543220333). Expanded color-filtered reorder and reopen test passed on baeee034 in [49543421735](https://github.com/GoreeCloud/keyboard/actions/runs/49543421735). Older 370da8b physical evidence covered lowercase, space, symbols, digits, return and deletion only. Current release, full physical-device, TalkBack, visual, performance, picker/browser, signing and MIPS acceptance remain incomplete. See [runtime evidence](RUNTIME_QA.md). Historical unqualified checkpoints are retained in the detailed implementation records.

December 29 live candidate: next-word suggestions (40 English contexts), bounded contextual swipe ranking, eight explicit grammar patterns with undo, prediction/grammar settings, expandable scrollable toolbar, dictionary shortcut and editor actions. 251 local unit tests passed; Android test compilation and lint passed. Actual new runtime, physical and visual acceptance pending; not a release.
