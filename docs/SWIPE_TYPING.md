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
