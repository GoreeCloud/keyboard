# Swipe typing

**Status:** works in the keyboard. Unit tests and an emulator test cover it. A phone test with a real hand is still open.

## How it works

`SwipeDecoder` compares the finger's path with the path that each known word would make. It scores the place, the shape,
the letters passed in order, the length, both ends of the swipe and how common the word is. It is our own code, runs
offline, and uses no proprietary library.

- **Private:** it is a pure calculation. It keeps, logs and sends nothing, and it never learns.
- **Never in private or number fields:** the keyboard must not collect a path there at all. Unit tests and the emulator test check this.
- **Bounded:** at most 80,000 words, 4,096 points and 8 results. An unusable path gives no result.
- **Same path, different words:** "to" and "too", or "swiping" and "sweeping", look identical to a swipe. The more common word is written and the other is offered.

## Word list

50,000 US English words with frequencies, from the Android Open Source Project under the Apache License 2.0.
`scripts/build_english_lexicon.py` rebuilds the file from a source pinned by checksum. Words that the source marks as offensive, and a few that it misses, are left out.
The source is from 2014, so the script adds a short list of newer everyday words, with estimated frequencies.

## Measured

`SwipeDecoderTest` simulates 1,500 swipes for each level of care, with aim errors, rounded corners and drift. The minimum
values in that test fail the build when the word finder gets worse. **These are simulations. They do not show how well it works
for a real hand; that needs a test on a phone.**

## Suggestions and fixes

`TypingController` decides what a key, a swipe or a suggestion writes. `WordHelper` finishes and corrects words.

- **What it reads:** at most 128 characters beside the cursor, for the current key press only. Nothing is stored or logged. In a private box it reads nothing.
- **Before it replaces anything,** it checks that the text is still what it wrote. If not, it changes nothing.
- **What it leaves alone:** words with a capital inside a sentence, codes, links, addresses, your own words, and boxes that ask for no suggestions.
- **Undo:** delete takes back the last swiped word, or brings back exactly what was typed before a fix.
- **Your words, topics and word packs** can be swiped and suggested, and are never changed.


## December 29 — suggestion and word-delete safety

Suggestion clicks bind the displayed strip and active editor generation. The native service rejects old editor/panel callbacks; the controller rechecks displayed choices, selection and cursor context before replacement. Compose touch targets are recreated when their displayed suggestion identity changes. Failed sliding-delete restoration keeps a pending fragment only when bounded editor surroundings are unchanged; ambiguous writes are not replayed. Android editor operations are not guaranteed atomic; device/editor acceptance remains required.

## Headless next-word baseline

`NextWordEngine` is an original, deterministic 40-context English phrase table. It prefers two-word context over one, offers at most three words, abstains on unsupported or unknown context and uses no training corpus or user learning. The controller's headless preview admits only ordinary prose with suggestions enabled, no active selection, no unresolved correction/swipe, and a confirmed end-of-editor cursor. It reads at most 48 preceding characters and one following character, without persistence or network. This is a unit-tested engineering baseline, not a full language model or a live keyboard feature; rendering, committing predictions, corpus qualification and actual accuracy testing require further work and approved design.


## Live contextual language candidate

The original bounded phrase table is now displayed after whitespace in eligible English prose. Explicit acceptance inserts the suggested word and a space. The existing swipe decoder admits geometric candidates first; a maximum 0.35 context-score bonus only re-ranks those candidates. Grammar suggestions are limited to eight subject/verb patterns in short initial context, are never automatic, and use existing correction undo after explicit acceptance. Private and no-suggestions fields do not receive prediction/grammar; no context is persisted or transmitted. Prediction and grammar have separate settings. This is a heuristic baseline, not measured parity with Gboard or Samsung.

The suggestion strip now exposes a toolbar switch. Toolbar controls reuse existing settings and dictionary pages, and native Android editor actions for select-all/copy/cut/paste. Cursor moves and last-correction undo use the existing typing controller. Explicit platform clipboard actions do not create GoreeCloud saved-item history. Expanded toolbar ordering, a full text-editing panel and generalized undo/redo remain open. Physical device and visual acceptance pending.
