# Swipe typing

**Status:** works in the keyboard. Unit tests and an emulator test cover it. A phone test with a real hand is still open.

## How it works

`SwipeDecoder` compares the finger's path with the path that each known word would make. It scores the place, the shape,
the letters passed in order, the length, both ends of the swipe and how common the word is. It is our own code, runs
offline, and uses no proprietary library.

- **Private:** it is a pure calculation. It keeps, logs and sends nothing, and it never learns.
- **Never in private or number fields:** the keyboard must not collect a path there at all. Unit tests and the emulator test check this.
- **Bounded:** at most 200,000 words, 4,096 points and 8 results. An unusable path gives no result.
- **Same path, different words:** "to" and "too", or "swiping" and "sweeping", look identical to a swipe. The more common word is written and the other is offered.

## Word list

114,000 US English words with frequencies, from the Android Open Source Project under the Apache License 2.0.
`scripts/build_english_lexicon.py` rebuilds the file from a source pinned by checksum. Words that the source marks as offensive, and others that it misses, are left out.
The source is from 2014, so the script adds everyday, family and newer words, with estimated frequencies.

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

When the person turns next words on, the original bounded phrase table is displayed after whitespace in eligible English prose. Explicit acceptance inserts the suggested word and a space. The existing swipe decoder admits geometric candidates first; the sentence only re-ranks those candidates. Grammar suggestions are never automatic and use existing correction undo after explicit acceptance. Private and no-suggestions fields do not receive prediction/grammar; no context is persisted or transmitted. Prediction and grammar have separate settings. This is a heuristic baseline, not measured parity with Gboard or Samsung.

The editing toolbar that was part of this candidate was taken out. The approved editing panel replaces it.

## January 1, 2027 — punctuation and everyday words

- **Our own space:** a tapped suggestion adds a space. `. , ? !` take its place, and one press of space is absorbed. The controller remembers the exact text it wrote and checks that it is still there. A space that the person typed is never taken.
- **Fixes before punctuation:** the same rules as before a space: nothing in private, number, address or no-suggestions boxes, no names inside a sentence, no codes or paths. Delete restores the exact text. A letter, digit or slash straight after the full stop or colon restores it too.
- **Everyday words:** `scripts/build_english_lexicon.py` adds them with estimated frequencies. Short forms such as "pls" are ranked below the level at which a word can replace another one.
- **Next words:** `NextWordList` holds counted words for one or two words before the cursor, as one sorted block of bytes. `NextWordEngine` looks only at plain words right before the cursor, never at a word that the 48-character window cut off, and gives nothing after a mark, a link or a number. Without next words, swipe results are not re-ranked by context either.
- **What the measurement does not show:** Tatoeba's sentences are examples for language learners. Real messages differ, so the real rate on a phone is unknown.

## Editing panel

`EditPanel` draws the approved panel, and `KeyboardService.edit` does the work. Cursor keys are sent to the text box as key events, with Shift held while selecting. Cut, copy, paste and select all use Android's own editor actions. The keyboard never reads Android's clipboard itself; the text box does, when the person taps Paste. The panel does not exist in private, number and unknown boxes.

## The sentence helps with every word

`NextWordEngine.fits` turns the counted lists into a weight for each word that often follows. One list serves four uses: next words, half-typed words, fixes and swipes. It can only change the order of words that already fit the letters or the finger's path.

Each weight was chosen on about 6,000 words in sentences that were kept apart. Before and after:

| Use | Without the sentence | With it |
| --- | --- | --- |
| Right word among two, after 1, 2 and 3 letters | 14%, 17%, 32% | 45%, 43%, 44% |
| Simulated typing mistake fixed correctly | 84% | 88% |
| Simulated normal swipe right at once | 92.4% | 93.7% |
| Simulated sloppy swipe right at once | 81.7% | 84.9% |

Larger weights measured slightly better still. They were not used, because real messages differ from these sentences. Everything here is simulated; a real hand can do better or worse.
