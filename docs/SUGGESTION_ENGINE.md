# Local English suggestion engine — candidate

I am establishing a deterministic, bounded and offline suggestion engine before connecting it to the IME. The seed vocabulary is authored for this repository and uses hand-ordered priorities, not empirical word frequencies or third-party corpus material. It is intentionally small and is not a production language pack.

## Behavior
- At most three candidates; prefix completions first in stable seed order.
- Explicit correction candidates for unknown tokens of at least three letters, ranked by bounded optimal string alignment distance and seed priority. Adjacent transpositions are handled.
- Recognized words are not offered typo corrections. All-caps and title-case are preserved; mixed case, non-ASCII, punctuation, digits and oversized tokens are ignored.
- No suggestions unless explicitly allowed by the caller. No editor reads, context extraction, automatic replacements, persistent learning, clipboard, network, account or telemetry.
- Inputs are limited to 24 ASCII letters; lexicon validation bounds it at 5,000 entries. Seed ordering is not a claim of language quality.

## Verification and integration gate
Pure JVM tests cover privacy default, stable ranking, exact words, transpositions, edit operations, casing, malformed input, bounds, no learning and seed integrity. The candidate is intentionally not connected to real keyboard sessions until the foundation runtime is qualified. A later integration must gate private/no-learning/password fields, invalidate on editor/selection changes, never read sensitive surrounding text, and require explicit application of suggestions; actual editing behavior needs emulator/device verification. Do not advertise suggestions, autocorrection, multilingual typing or production-grade prediction as available yet.

The current candidate does not implement next-word prediction, an empirical dictionary, language packs, automatic correction, personalization, gesture typing, or Unicode grapheme editing.

## Session authorization boundary
A transient main-thread SuggestionSession now requires explicit opt-in, known prose editor metadata and non-incognito/non-private status. It denies structured fields, unknown variations and editor-owned/no-suggestions flags. Each request replaces any prior preview; editor begin/restart, mutation, selection changes, finish or privacy/settings changes must invalidate existing batches. Only the current batch instance can be consumed once, and consumption returns a candidate, not a text-edit command. No source token is retained by the gate. Live IME integration still requires editor transaction validation and on-device evidence.

## Owned-composition transaction planner
A separate pure Kotlin planner creates a single-use replacement proposal only from a verified IME-owned ASCII composing span, with explicit suggestion selection and matching editor generation, edit revision, range, collapsed cursor and token. Mismatched, stale, private, malformed or unknown snapshots cannot produce an edit; new previews and lifecycle invalidation revoke old ones. Only transient bounded composition is retained, and metadata string representations redact tokens. No surrounding-text reads, deletion of arbitrary editor content, network, or automatic application. A live InputConnection adapter must revalidate connection and composing identity and apply atomically; this remains unconnected and is not runtime-verified.

## Native commit adapter candidate
The main-thread-only SuggestionCommitAdapter binds an explicit preview to the current InputConnection identity and acknowledged IME-owned composition. It rechecks identity, range, revision and token immediately before one commitText operation, without arbitrary range selection, surrounding-text reads, deletion, fallback keys or retries. Failure or an exception is treated as rejected/unknown, not automatically retried. A successful IPC acknowledgement is not an atomic compare-and-swap against concurrent changes in a remote editor. The service must provide an actual verified composition tracker with lifecycle and selection invalidation; this adapter is not yet connected or qualified on-device. Fake InputConnection unit tests assert the exact allowed operation and fail-closed paths.

## Composition acknowledgement tracker candidate
The tracker exposes an InputConnection target only after an authorized, successful IME-owned composing write is acknowledged by a matching selection callback. It revokes targets on new writes, unknown selection/range changes, connection/session changes, stale revisions and finish. It never calls the editor or infers ownership from callbacks alone. The service must supply accurate write receipts and privacy authorization, invalidate on all external edits, and manage rapid typing while acknowledgements are pending. Callback metadata is not atomic proof of text content. No live IME wiring exists yet.

## Commit-attempt replay protection candidate
A commit attempt burns its monotonically ordered editor generation and edit revision before IPC, whether the editor accepts, rejects or throws. The adapter retains only a numeric high-water mark across preview invalidation, begin and finish; it refuses fresh previews and writes at or below that mark. The future service must provide monotonically increasing editor generations throughout an adapter instance's lifetime, and increasing revisions within each generation. This does not make remote editor operations atomic. Four new regression tests and expanded failure-path assertions cover replay denial, fresh revisions, old generations and invalid index behavior. Runtime integration and test execution remain separate gates.
