# Swipe typing

**Status:** works in the keyboard. Unit tests and an emulator test cover it. A phone test with a real hand is still open.

## How it works

`SwipeDecoder` compares the finger's path with the path that each known word would make. It scores the place, the shape,
the letters passed in order, the length, both ends of the swipe and how common the word is. It is our own code, runs
offline, and uses no proprietary library.

- **Private:** it is a pure calculation. It keeps, logs and sends nothing. Learning happens elsewhere, from finished words only.
- **Never in private or number fields:** the keyboard must not collect a path there at all. Unit tests and the emulator test check this.
- **Bounded:** at most 200,000 words, 4,096 points and 24 results. An unusable path gives no result.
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

- **What it reads:** at most 128 characters beside the cursor, for the current key press only. The text is never stored or logged; what learning keeps is described below. In a private box it reads nothing.
- **Before it replaces anything,** it checks that the text is still what it wrote. If not, it changes nothing.
- **What it leaves alone:** words with a capital inside a sentence, codes, links, addresses, your own words, and boxes that ask for no suggestions.
- **Undo:** delete takes back the last swiped word, or brings back exactly what was typed before a fix.
- **Your words, topics and word packs** can be swiped and suggested, and are never changed.


## December 29 — suggestion and word-delete safety

Suggestion clicks bind the displayed strip and active editor generation. The native service rejects old editor/panel callbacks; the controller rechecks displayed choices, selection and cursor context before replacement. Compose touch targets are recreated when their displayed suggestion identity changes. Failed sliding-delete restoration keeps a pending fragment only when bounded editor surroundings are unchanged; ambiguous writes are not replayed. Android editor operations are not guaranteed atomic; device/editor acceptance remains required.

## January 1, 2027 — punctuation and everyday words

- **Our own space:** a tapped suggestion adds a space. `. , ? !` take its place, and one press of space is absorbed. The controller remembers the exact text it wrote and checks that it is still there. A space that the person typed is never taken.
- **Fixes before punctuation:** the same rules as before a space: nothing in private, number, address or no-suggestions boxes, no names inside a sentence, no codes or paths. Delete restores the exact text. A letter, digit or slash straight after the full stop or colon restores it too.
- **Everyday words:** `scripts/build_english_lexicon.py` adds them with estimated frequencies. Short forms such as "pls" are ranked below the level at which a word can replace another one.
- **What the measurement does not show:** Tatoeba's sentences are examples for language learners. Real messages differ, so the real rate on a phone is unknown.

## Editing panel

`EditPanel` draws the approved panel, and `KeyboardService.edit` does the work. Cursor keys are sent to the text box as key events, with Shift held while selecting. Cut, copy, paste and select all use Android's own editor actions. The keyboard never reads Android's clipboard itself; the text box does, when the person taps Paste. The panel does not exist in private, number and unknown boxes.

## The language engine (January 2, 2027)

| Part | What it does |
| --- | --- |
| `LanguageModel` | How likely a word is after the two before it. Read-only, one block of bytes. Built by `scripts/build_language_model.py`. |
| `PhraseBook` | Finishes names of more than one word, and stops where several names part. |
| `Patterns` | What this person often writes: counts of words, pairs and triples. `Habits` keeps it encrypted. |
| `Language` | Mixes the three for one place in a text. |
| `WordHelper` | Finishes words, fixes slips, and takes joined words apart. |
| `TypingController` | Decides what is written, offered, learned and undone. |

- **Same measure for all:** the natural logarithm of how likely a word is here, minus a cost for each slip. The costs are in `HelpWeights` and were chosen on places in sentences that the model never saw.
- **Touches:** the place where a letter was hit is kept until the word ends. A finger between R and T makes both cheap. No place is stored or logged.
- **What it reads:** at most 96 characters before the cursor, for the current key press.
- **What it never does by itself:** change a word it knows, write a rare word, an insult or a little-known name, or touch a capital inside a sentence. Those are offered at most.
- **After words for groups of people nothing is offered,** and unwelcome words can be typed but are never offered from nothing.

### Learning

Only in ordinary text boxes that ask for suggestions, and never in password or private boxes, addresses, or during private typing. A word counts when the next one comes, so that taking it back also takes back the counting. At most 3,000 words, 7,000 pairs and 7,000 triples. When it is full, all counts are halved, and what was written once is forgotten. A word that the lists do not know must be written three times before it counts as one. The switch and the delete button are under Suggestions and next words.

### Measured

Places in sentences of Tatoeba that were kept apart, with simulated fingers:

| What | Result |
| --- | --- |
| The next word is among the three offered | 39% (the counted list before: 33%) |
| The right word is among the two offered after 1, 2 and 3 letters | 56%, 68%, 81% (before: 45%, 43%, 44% on a similar sample) |
| A word typed with a careless thumb, made wrong by it: fixed by itself | 78%, and the right word is offered for another 10% |
| The same, changed into another word | 2.4% |
| A spelling slip in a word of four letters or more: fixed by itself | 82%, offered 14%, changed wrongly 2.7% |
| Two joined words: taken apart by themselves | 76%, offered 10%, changed wrongly 2.1% |
| Right words that were changed | 0.3%, mostly rare first names |
| Normal swipes right at once, without and with the sentence | 91%, 95% |
| Sloppy swipes right at once, without and with the sentence | 78%, 90% |

The sentences are examples for language learners, so real messages differ. The everyday messages in `scripts/words/messages.txt` pull the model towards them.
