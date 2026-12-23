# Features

Current development scope and qualification boundaries are summarized in the [repository README](../README.md). See [implemented features](IMPLEMENTED%20FEATURES.md), [planned features](PLANNED%20FEATURES.md), [runtime QA](RUNTIME_QA.md), [Clipboard Studio](CLIPBOARD_STUDIO.md), and [Dictionary Studio](DICTIONARY_STUDIO.md).

Native Android IME, Compose settings, English QWERTY/symbols/numeric/phone/date layouts, Shift and Caps Lock, editor actions and private-field policy are implemented in candidate source. Explicitly managed encrypted clipboard and personal vocabulary, offline practice and approved starter packs, confirmed optional external dictionary lookup and opt-in local feature counters are also implemented. General live suggestions remain disconnected; the synthetic debug experiment is not a release feature. No automatic clipboard capture, raw typing telemetry, microphone or app network permission.

Exact unified candidate ef81c1c passed hosted foundation and runtime (49543220333). Clipboard regression candidate baeee034 passed both jobs (49543421735), including filtered movement and persisted reopen. Historical physical evidence covers basic input only. Do not extend these results to newer revisions or claim Stable, Anchor, complete accessibility, sync or deployment. 
