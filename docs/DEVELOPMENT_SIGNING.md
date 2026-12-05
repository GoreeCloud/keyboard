# Owner-controlled development signing and safe updates

Status: preflight implementation candidate; no owner development key provisioned, no phone migration approved or performed.

Run 47517746887 installed the 370da8b debug APK; run 47519673691 built 76f553e but the hosted emulator failed before installation. APK signatures both verify but the certificates differ, and both use versionCode 1. Android update signature enforcement must not be bypassed. The installed artifact and original keyboard settings remain intact.

## Signing boundary

Hosted disposable-runner debug APKs are emulator-only, unless individually owner-authorized for a first physical install. Never assume CI debug certificates survive a run. Establish a dedicated owner-controlled **development** signing key, separate from official release and other products. Founder creates/retains private keys and passwords in Vaultwarden; verify recovery and pin the public certificate fingerprint independently. Do not generate or import a durable key in unattended CI, commit credentials, print secrets, or use a public test key for physical distribution. The existing hosted key cannot be recreated from its public certificate; no assumed signing lineage.

Sign only a reviewed, source-bound artifact locally with trusted SDK tools, after verifying its SHA-256, manifest/permissions, approved icon and applicable checks. Android SDK documents zipalign before apksigner, interactive password prompting or scoped secure injection, and certificate verification. Re-signing changes APK bytes; retain the original artifact and record both hashes, source revision, build run, public signer pin and new artifact provenance. Use an owner-approved development certificate and strictly increasing versionCode. Never mistake a re-signed debug APK for Stable. See https://developer.android.com/tools/apksigner and https://developer.android.com/studio/publish/app-signing.

## Read-only upgrade preflight

`python3 scripts/verify_update_preflight.py --installed-apk BASELINE.apk --installed-sha256 BASELINE_SHA --candidate-apk CANDIDATE.apk --candidate-sha256 CANDIDATE_SHA --owner-cert-sha256 OWNER_PUBLIC_CERT_SHA --sdk-build-tools SDK/build-tools/35.0.0`

Independently match baseline bytes to the actual installed APK and obtain expected hashes and certificate pin from trusted records, not candidate-supplied metadata. Use private owner-only staging. The verifier requires valid signatures, single signer, correct package, both hashes, offline permissions, matching owner cert and strictly increasing versionCode. It never calls ADB, signs, modifies, uninstalls or installs an APK; a pass is necessary but not sufficient. Device identity, official icon, explicit migration consent if required, safe rollback, and scoped physical QA remain mandatory.

Current blocker: the previously installed hosted debug key is not owner-controlled. A one-time removal/migration would lose app-private data and requires explicit owner approval and independently verified backup/recovery; no removal or data clearing authorized by this document. Prefer a separate reviewed development application identity only if project governance authorizes it. Do not force or downgrade installation.

## Owner-interactive local signing candidate
Version 0.1.1-dev / versionCode 2 is reserved in source for the next candidate, not a release. Use a dedicated owner-only PKCS12 or JKS keystore restored from Vaultwarden under an owner-only directory. Independently verify the public certificate fingerprint and recovery before use. Do not paste secrets into chat or automation. The owner runs the helper in their own local terminal; the Android SDK prompts for passwords. No key is generated, imported or persisted by this script.

```sh
python3 scripts/sign_owner_candidate.py --input REVIEWED.apk --input-sha256 REVIEWED_SHA --output PRIVATE_DIR/keyboard-0.1.1-dev.apk --sdk-build-tools SDK/build-tools/35.0.0 --keystore PRIVATE_KEYSTORE --alias OWNER_ALIAS --owner-cert-sha256 OWNER_CERT_SHA --source-commit EXACT_SOURCE_SHA --version-code 2
```

The helper rejects CI/noninteractive input, refuses non-owner-only keystore/output paths or overwrite, checks alignment before/after signing, checks expected version and signer, verifies the permission boundary and compares every non-signature ZIP member byte digest. It preserves original input bytes and publishes only after verification. Source revision and pins must come from independently reviewed provenance; the helper does not prove that source produced the APK. After signing, run the separate update preflight. The old incompatible hosted-debug installation still needs explicit migration approval and qualified recovery. No install, key provisioning or Stable signing here.
