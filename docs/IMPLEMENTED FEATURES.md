# Implemented features

Development source, not a production release:

- Native Android IME and Compose settings, English QWERTY, symbols, numeric/phone/date modes, one-shot Shift and Caps Lock, deletion, space, editor actions, switcher, hide and editor privacy policy.
- Activity-only encrypted saved clipboard with explicit save/copy, titles, pins, expiry, color, filtering, sorting and manual reordering. No automatic history or sync.
- Offline practice suggestions and domain vocabulary, explicitly managed personal dictionary, bounded verified starter pack admission and optional separately confirmed external dictionary lookup.
- Default-off local aggregate layout-switch and Caps Lock counts; no raw typing or network telemetry.
- Debug-only synthetic composition and word admission experiment; release experiment disabled, general live suggestions not connected.

Exact candidate ef81c1c passed foundation and runtime in [49543220333](https://github.com/GoreeCloud/keyboard/actions/runs/49543220333). Expanded color-filtered reorder and reopen test passed on baeee034 in [49543421735](https://github.com/GoreeCloud/keyboard/actions/runs/49543421735). Older 370da8b physical evidence covered lowercase, space, symbols, digits, return and deletion only. Current release, full physical-device, TalkBack, visual, performance, picker/browser, signing and MIPS acceptance remain incomplete. See [runtime evidence](RUNTIME_QA.md). Historical unqualified checkpoints are retained in the detailed implementation records.
