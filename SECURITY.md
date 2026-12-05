# Security

This development baseline deliberately has no Internet, recording, contacts or storage permissions, no typed-text persistence or logs, and no clipboard or personalization. Android binds the exported IME through BIND_INPUT_METHOD; the only other exported component is the setup launcher. Never send real passwords or typed private text in reports. Report reproducible issues using synthetic input through GitHub's private vulnerability reporting if enabled; otherwise request a private reporting channel. Production use and release qualification are not yet claimed.
