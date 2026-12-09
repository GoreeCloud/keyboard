# Local feature-use analytics — development pilot

This candidate applies the founder-directed requirement for independent, built-in, optional, default-off analytics. It is a stacked development change, not a verified release.

## Scope and data contract

- Only explicit switches between letters and symbols and explicit Caps Lock toggles (held Shift or the dedicated switch) are counted. These are aggregate, lifetime-since-enable-or-clear counts, not individual records or daily history.
- Fresh or absent consent means no counters are written. An explicit Settings switch creates the version-1 opt-in record. Disable removes the entire record; Clear retains valid consent and resets counts. Invalid records fail closed and require explicit Clear before re-enabling.
- Dedicated app-private SharedPreferences contain only schema (Int), layout_switches (Long) and caps_lock_changes (Long). Counts saturate. No strings from the editor, app identities, timestamps, network events, personal identifiers, logs, ad or tracking SDKs.
- Activity and IME use a single synchronized ledger in the existing single app process. The existing no-INTERNET manifest and backup exclusions are unchanged. No new dependencies or permissions.
- Live callbacks require an active matching editor generation, an input connection and ordinary non-private text metadata. All other editor layouts/variations and the no-personalized-learning flag are denied. Metadata cannot identify every sensitive context; no content inspection is introduced.
- Autocorrect, AI, word suggestions and swipe typing counters are intentionally not connected until the relevant feature and its consent/sensitive-editor checks are integrated and verified. No fictitious usage is shown.

## Validation and release limitations

Unit tests cover absent consent, no writes on denied events, storage schema, exact counter separation, clearing/revocation, fresh controller readback, saturation and simulated write failure. Editor policy tests cover private and specialized field denial. Android instrumentation still needs to exercise the real UI and persisted file across process death/restart, malformed preferences, privacy transitions, disabled mode and successful deletion; verify no backup/transfer and offline traffic with the exact candidate APK. Inspect UI accessibility and measure any latency from synchronous commits on infrequent mode actions. Add a robust recovery/restore test for failed persistence: the ledger blocks in-process and shows an error, but durable deletion after a write failure or process restart cannot be claimed. Do not ship until these conditions are qualified.

The December 9 integration candidate reconciles the signing/update preflight, analytics and disconnected suggestion stacks. Both explicit Caps Lock controls share the same pure transition and usage-event decision; automatic resets and no-op actions are not counted. Prior emulator and signing qualification blockers still apply. No production deployment or phone update is authorized by this pilot alone.
