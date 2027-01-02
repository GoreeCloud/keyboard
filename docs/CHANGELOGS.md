# Changelogs

## 2027-01-02 — the best word in the middle (development candidate, 0.3.2-dev, version code 8)
- The most likely next word stands in the lit place in the middle. Long suggestions get more room.

## 2027-01-02 — the bundled lists reach the phone (development candidate, 0.3.1-dev, version code 7)
- **Fixed:** hyphenated words, well-known names, misspellings and the GoreeCloud Dictionary were missing on phones in 0.3.0-dev. Android's packaging unpacks files that end in `.gz` and drops the ending, so the app did not find its list. Unit tests read the file directly and could not see this; the runtime test now types "uptodate". A missing list is also noted in the system log.
- When only a capital was added, as in "I", the next words are shown in place of the fix. Delete still takes it back.
- A word whose fix was taken back once counts as the person's own when it is used again, not at once. Counts from 0.3.0-dev start anew.

## 2027-01-02 — a new language engine (development candidate, 0.3.0-dev, version code 6)
- **One engine for everything.** Next words, half-typed words, fixes and swipes are all weighed in the same way: how likely is this word here, and how far is it from what the fingers did. It replaces the counted next-word list.
- **A language model of our own** (5.5 MB, offline) looks at the two words before, the one before, and the kinds of words before. The 64 kinds are learned, and come out as verbs, pronouns, adjectives, family members, places and so on.
- **Autocorrect** knows where the finger landed on each key, common spelling slips, doubled and missing letters, and about 400 misspellings that always mean one word. Delete brings back what was typed, and that word is then left alone.
- **Joined words** are taken apart: "todetect" becomes "to detect", also when the finger hit a letter above the space bar.
- **Hyphenated words** are words: about 1,100 are known, "uptodate" becomes "up-to-date", and "open source" offers "open-source".
- **Well-known names** are on from the start: teams, leagues, artists, games, films, shows, people, brands, books and characters. "Taylor" leads to "Swift". A slip never becomes a little-known name by itself.
- **GoreeCloud Dictionary:** the public names and terms of GoreeCloud. Nothing private is in it.
- **Learning how you write,** on at first and with its own switch: words, pairs and triples with a count, never a sentence. Encrypted on the phone with its own key, outside every backup, never in password or private boxes or during private typing, and deleted with one button.
- **My words** takes a pasted list, words with a hyphen, and up to 2,000 words.
- A grammar suggestion shows only what changes, so that it fits.
- Measured on places in sentences that were kept apart; see [swipe typing](SWIPE_TYPING.md). **These are simulations. A real hand can do better or worse.**

## 2027-01-02 — the new look, tools, snippets, and optional internet (development candidate, 0.2.0-dev, version code 5)
- **The approved new look:** rounded board, the ribbon on the space bar, an emoji key, a lit middle suggestion, and the grammar fix shown as from and to with "Keep". The comma is the first choice of a held full stop; a comma key can take the place of the emoji key in settings.
- **Themes:** six styles (White, Mist, Tinted, Full color, Night, Black), four key shapes and twelve colors, each checked for contrast by a unit test. Night can follow the phone.
- **Twenty tools** open from the grid button. Up to six are pinned above the keys, chosen in the keyboard or in settings. New: redo, snippets, voice typing by the phone's own voice keyboard, a floating keyboard, private typing, web search of marked words, Ask AI and Translate.
- **Copied items** are colored cards with the minutes that are left. One tap pastes. Holding an item or its three dots opens pin, edit, copy, share, open, add to, snippet, delete and five colors.
- **Snippets:** up to 100 short forms, encrypted on the phone. Delete undoes one.
- **Settings** are grouped as in the drawing, with sound, hold time, comma key, two-space full stop and the order of the tools.
- **Internet, off at first.** Keyboard now has the internet permission. `OnlineClient` is the only code that uses it: encrypted addresses only, no redirects, limited answers, no logs, and only after a tap. It serves AI writing help and translation by the person's own GoreeCloud AI server or OpenRouter key, word meanings from Wiktionary, and word packs. Only the text shown in the panel is sent. Half an answer is never offered, and nothing is replaced when the text has changed meanwhile. Private typing closes all of it.
- **Eight word packs** in `word-packs/`: Spanish, French, first names, health, cooking, sports, places and technology. The app fixes their size, SHA-256 and commit, so a changed file is refused. Words with accents are found by plain letters: "manana" becomes "mañana".
- **Limits:** no real AI answer has been tried yet. Back up of settings is not built.

## 2027-01-02 — white, more words, and copied text that saves itself (development candidate, 0.1.3-dev, version code 4)
- **White at first,** with neutral grays in place of the brownish ones, in the keyboard and in the app. Dark is neutral too. "Follow the phone" stays a choice; whoever chose light or dark keeps it.
- **114,000 US English words** in place of 50,000, more than 100,000 of them without counting forms such as "week's". Measured on the same simulated typing and swipes, from before to after: swipes right at once 93.7% to 93.6%, sloppy ones 84.9% to 84.6%, mistakes fixed by themselves 87.9% to 86.8%. The last one is the price: a slip such as "tink" is now a known word, so the right word is offered in place of being written. A rare word is never replaced, but the everyday word it may be a slip for is offered. Insults among the added words are left out.
- **Your own words keep their capitals.** "GoreeCloud" is written exactly so, also when it is typed "goreecloud" or begins a sentence. "Hope" and "hope" can both be saved. A name that is also an ordinary word is offered and never forced. Words with an apostrophe can be saved. Words saved by earlier versions stay as they are, in small letters.
- **Copied text gets a color by what it is:** blue for a link, green for a phone number or e-mail address, amber for other numbers, purple for words. The person can change it.
- **Smaller marks in the row above the keys.** What lights up is 34 high in place of 44, so that it no longer seems to touch the number keys. The place that can be touched stays 44.

## 2027-01-01 — smarter typing and copied text (the same version)
- **Copied text goes to the keyboard by itself.** It is encrypted, stays on the phone and leaves after 10 minutes unless it is pinned. Copying the same text again starts its time anew. Up to 50 items of up to 20,000 characters; the oldest one that is not pinned makes way. Text that an app marks as secret, pictures, files and app links are never kept. Nothing is shown while the phone is locked. A switch under Emoji and saved items turns it off. This replaces the rule of December 9 that nothing is captured by itself, and the 24 hours of before.
- **The sentence helps with every word.** Half-typed words, fixes and swipes are ranked by how well they fit after the words before them. Measured on words in sentences that were kept apart, from before to after: the right word is among the two offered after one letter 14% to 45%, after two letters 17% to 43%, after three letters 32% to 44%; simulated typing mistakes fixed correctly 84% to 88%; simulated sloppy swipes right at once 82% to 85%, normal ones 92% to 94%.
- **Phrases:** "as soon" also offers "as possible". A whole phrase is offered at 5% of all places and is right 17% of the time. After a finished sentence, words that often begin one are offered.
- **Grammar:** from 8 to 17 kinds of slips, such as "could of been", "he don't", "I have went", "your welcome", "better then", "a apple" and a word written twice. Still only a suggestion that the person taps, and Delete undoes it. On 463,838 words of mostly correct sentences the rules spoke up 63 times; the two kinds behind most of those are now left out.

## 2027-01-01 — editing panel and real next words (development candidate, 0.1.2-dev, version code 3)
- The editing panel stays open when an app starts the same text box again, as some do after Undo. Found on a phone; the on-screen test now covers it. Another text box always begins with the keys.
- Editing panel, as in the approved drawing: arrows, word jumps, start and end of the line, select, select all, cut, copy, paste, undo, space and delete in place of the keys. Holding an arrow or delete repeats it. The text box moves its own cursor; an arrow is not sent when the cursor is already at the edge.
- A round button beside the suggestions leads to the tools and back, so next words no longer hide the emoji button. Typing brings the words back.
- Next words come from 41,748 contexts counted in Tatoeba's English sentences (CC BY 2.0 FR, credited in `NOTICE`), in place of 40 phrases. On 575,748 places in sentences that were kept apart, the word that came next was among the three offered 36.1% of the time; the 40 phrases reached 1.2%. They are on again at first, and the switch stays in settings.
- Nothing is offered after words for groups of people, and 156 words about violence, death, sex, drugs or insults are never offered as a next word.
- `scripts/build_next_words.py` rebuilds and measures the list from a source pinned by checksum. Tatoeba replaces its export every week, so the same file must be kept to rebuild it exactly.

## 2027-01-01 — everyday typing (development candidate)
- Everyday words are no longer replaced. The 2014 word list changed 41 of the 153 words in our new test, so "yup" became "up", "thx" became "the", "pics" became "pick" and "mommy" became "mummy". The build script now adds spoken, family, short and newer words; `EverydayWordsTest` keeps them safe. The list still holds 50,000 words.
- Punctuation closes up after a tapped suggestion: "tomorrow " and a full stop give "tomorrow.". Only the space that the keyboard added is taken. A colon keeps the space, so that "hello :)" stays as it is.
- Pressing space right after a tapped suggestion no longer writes a second space. Two quick spaces still make a full stop.
- A slip is also fixed when `. , ? ! ; :` ends the word, not only a space. Delete brings back what was typed. When text follows the full stop or colon directly, as in a web address, the fix is taken back.
- The word lists are built once at start instead of twice when the person has no words of their own.
- Next-word suggestions start switched off. They replaced the row with the emoji button after many words, and the way back to the tools has no approved drawing yet. The switch is under Swiping and typing.
- The editing toolbar of December 29 is taken out. The approved panel above replaces it.

## 2026-12-29 — live language and editing tools (development candidate)
- Show and accept native next-word predictions in the existing suggestion strip. The original 40-context English heuristic is not a trained language model.
- Re-rank existing swipe candidates using a small bounded context bonus; geometry still dominates.
- Offer eight conservative subject/verb grammar patterns for explicit acceptance, with existing correction undo. No automatic grammar rewrite.
- Add toolbar/suggestion switch, dictionary shortcut, cursor left/right, select-all, explicit Android copy/cut/paste, and last-correction undo; retain existing emoji, encrypted saved items, layout and settings controls. No clipboard history capture.
- Add independent prediction/grammar settings; preserve sensitive-field denials, no network permission or new dependencies.
- 251 local unit tests passed, Android test compilation and debug lint passed. Hosted runtime and real-device verification pending. Prior #43 runtime failed with stretched emulator touches; updated fixture uses real monotonic asynchronously enqueued events and retains strict interval and output assertions.

## 2026-12-29 — suggestion safety and headless prediction (development only)
- Bind suggestion actions to the displayed strip and editor generation; reject stale or changed context and selections.
- Preserve refused word-delete restore fragments only on unchanged bounded editor context; avoid replay after ambiguous writes.
- Add a 40-context first-party, offline English next-word baseline and a gated headless controller preview. No new prediction UI or live commit.
- Local 246/246 unit tests, debug Kotlin, Android fixture compilation and lint passed (0 errors, 16 warnings); Android runtime pending.

## 2026-12-29 — native Shift gesture and competitor audit (development only)
- Add a second Caps Lock entry gesture: two consecutive physical Shift releases within 300 ms. One-shot Shift and held Shift remain. Non-Shift input, cancellation, layout/panel or editor changes disarm the pair. No persistent timing or new permission.
- 238 unit tests passed, including three new cases. Android fixture compilation and debug lint passed (0 errors, 16 warnings); physical-touch execution pending.
- Document public Gboard and Samsung behavior and native gaps in `docs/COMPETITIVE-OBJECTIVES.md`. No parity or release claim.

## 2026-12-27 — swipe typing, first part (not a release)
- Added our own offline word finder for swipe typing, with a 50,000-word US English list from the Android Open Source Project (Apache 2.0). It is unit tested and connected in the change below; see `docs/SWIPE_TYPING.md`.
- Swipe typing, suggestions and fixes with undo now work in ordinary text boxes. Password, PIN, no-learning, number and phone boxes get none of it.
- Built the approved keyboard, emoji, saved items, one-handed mode, number row, colors, setup and settings.
- To suggest, fix and undo, the keyboard now looks at a few characters beside the cursor in ordinary text boxes. It keeps and logs none of it.
- Removed the separate Caps key (hold Shift instead) and the practice preview of the old word engine.
- Only settings pages that show saved text block screenshots now. Before, the whole app did.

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
