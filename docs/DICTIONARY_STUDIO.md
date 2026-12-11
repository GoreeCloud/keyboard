# Dictionary Studio — offline vocabulary candidate

## Founder requirements

Offer an easy Add word action from the keyboard suggestion toolbar and built-in specialized dictionaries, including Wikipedia topics, homelabbing, technology and additional domains.

## Implemented practice workflow

Rhythm Lab uses an independently selectable catalog of original curated seed terms: Wikipedia topics (encyclopedic starter vocabulary, not extracted from Wikipedia), homelabbing, technology, software development, science and everyday/family. First three selected initially; topic switches are session-local, not persistent preferences. English seed engine retains its bounded behavior. Personal words may be explicitly added from the practice suggestion toolbar after confirmation, removed individually or cleared with key deletion. Personal data uses a separate Android Keystore AES-GCM key, AAD and backup-excluded snapshot from clipboard. The personal dictionary is explicitly opened, no automatic learning; it is cleared from the visible activity state on loss of focus or pause. Exact personal words suppress fuzzy correction, and personal words are eligible for prefix completion but not fuzzy correction targets. No live external editor access, network, or sync. Existing seed engine currently accepts only ASCII alphabetic words 1–24 letters and normalizes to lowercase, with bounded 500 personal words. Mixed-case, hyphens, digits, Unicode, larger catalogs and ranking need further work.

## Subsequent integration

General IME toolbar must bind Add word to an explicitly opted-in, current eligible session and acknowledged owned word; reject private/no-learning/structured editors, stale candidates and scope loss. Preserve text, never silently learn, permit confirmation, removal and reset, and test actual editor privacy transitions. Current action is in Rhythm Lab practice toolbar only, not the ordinary keyboard. Larger Wikipedia-derived datasets require reviewed source/license, attribution, version, size, normalization, quality and safe bounded data-only pack validation. Curated seed terms are not a comprehensive dictionary or third-party dataset. Open Sync integration only for separately consented personal vocabulary after security qualification.

## Validation

Parent Clipboard Studio PR #22 exact head 5ce90dcf3364963b62e2c761d2d1d043650bd89e passed hosted foundation and runtime (48357417514). Candidate Gradle unit task passed 163/163 (six added clipboard title/pin/sort/legacy codec tests, four dictionary catalog/codec/protection tests; zero failures/errors/skips), Python 45/45, four retry scenarios, debug APK assembly, existing instrumentation APK assembly, release Kotlin compilation, signature and offline permission check. Product SHA-256 b916f8a5b676344ee2563b6e4eef799162bccbce1b05fec33258d083010bec94. Initial compile caught a method-name typo in shared snapshot extraction; corrected and full build passed. Actual new UI interactions, masonry accessibility and encrypted migration/tamper qualification remain required. Existing clipboard runtime scenario retained; no new runtime pass claimed. No production deployment or physical device changes.
