# Security

This development candidate has no Internet, recording, contacts or storage permissions, and it does not log or automatically save what is typed. It stores what the user explicitly saves (clipboard items, personal words and approved dictionary packs), the last 16 emoji used, and settings. Saved items, words and packs are encrypted on the device with an Android Keystore key and excluded from backups. Optional local counts of layout switches and Caps Lock are off by default. An optional dictionary lookup hands one confirmed word to an external browser; Android may open that browser immediately, without a chooser. Android binds the exported IME through BIND_INPUT_METHOD; the only other exported component is the setup launcher. In ordinary text boxes, typing help looks at a few characters beside the cursor for the current key press and keeps none of it; in password and no-learning boxes it reads nothing.

## Report a security problem

Send it privately to GoreeCloud Support through [this form](https://github.com/GoreeCloud/support/security/advisories/new). It needs a GitHub account. Name the product (Keyboard) and its version, and use made-up text only. Never include real passwords or private text.

Production use and release qualification are not claimed.
