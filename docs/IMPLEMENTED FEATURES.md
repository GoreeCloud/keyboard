# Implemented features

Development source, not a production release:

- Native Android IME with letters, symbols, number, phone and date layouts, one-shot Shift, Caps Lock by holding or rapidly double-tapping Shift, editor actions and an editor privacy policy.
- Swipe typing with our own offline word finder, a list of more than 100,000 US English words, and other words to choose from.
- A language engine of our own for next words, half-typed words, fixes and swipes; autocorrect that knows where the finger landed; joined words taken apart; hyphenated words; well-known names; the GoreeCloud Dictionary; and encrypted learning on the phone with a switch and a delete button.
- Suggestions, fixes with undo, automatic capitals, full stop on two spaces, cursor and word delete by sliding, held letters.
- Emoji with search and recents, saved items to paste, one-handed mode, number row, key height, letter size, six styles, four key shapes, twelve colors, floating keyboard, swipe trail and opening animation.
- First-use setup, and grouped settings with search, GoreeCloud Labs and Support.
- Encrypted saved items with titles, pins, expiry, a color by kind, filters, sorting and manual order. What is copied arrives by itself and leaves after 10 minutes unless pinned. No sync.
- Encrypted personal words that keep their capitals, topics, reviewed word packs and an optional, separately confirmed external dictionary lookup.
- Local counts of layout switches and Caps Lock, off by default. No typed text.
- Twenty tools, of which up to six are pinned above the keys; snippets; private typing.
- Optional internet, off at first: writing help and translation by the person's own AI server or OpenRouter key, word meanings, and word packs that are checked by SHA-256.
- Debug-only synthetic composition experiment. It is disabled in release builds.

The December 29 double-tap path passed 238 unit tests (three new); real-touch acceptance remains pending. Swipe typing and the new screens are tested with unit tests and an emulator. A phone test with a real hand is still open.

Exact candidate ef81c1c passed foundation and runtime in [49543220333](https://github.com/GoreeCloud/keyboard/actions/runs/49543220333). Expanded color-filtered reorder and reopen test passed on baeee034 in [49543421735](https://github.com/GoreeCloud/keyboard/actions/runs/49543421735). Older 370da8b physical evidence covered lowercase, space, symbols, digits, return and deletion only. Current release, full physical-device, TalkBack, visual, performance, picker/browser, signing and MIPS acceptance remain incomplete. See [runtime evidence](RUNTIME_QA.md). Historical unqualified checkpoints are retained in the detailed implementation records.

Development candidate of January 1, 2027: copied text that waits in the keyboard for 10 minutes or until it is unpinned; words, fixes and swipes ranked by the sentence; next words, phrases and sentence starts from counted English sentences; 17 kinds of grammar suggestions; an editing panel with cursor keys, select, cut, copy, paste and undo; a button that leads from the suggestions to the tools and back; everyday words are left alone; punctuation closes up after a tapped suggestion; slips are fixed before punctuation; and double-tap Shift for Caps Lock. See [runtime evidence](RUNTIME_QA.md) for what was tested. Not a release.
