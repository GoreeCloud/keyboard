"""Owner-interactive signing of an already reviewed Keyboard development APK.

Never create keys, obtain passwords, access a vault, call ADB or install.
"""
import argparse
import hashlib
import os
from pathlib import Path
import re
import stat
import subprocess
import sys
import tempfile
from zipfile import ZipFile, BadZipFile

from verify_update_preflight import HEX, inspect, sha256

SIGNATURE_ENTRY = re.compile(r"META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)", re.I)
COMMIT = re.compile(r"[0-9a-f]{40}")

def private_regular(path):
    s = path.lstat()
    if not stat.S_ISREG(s.st_mode) or s.st_uid != os.getuid() or s.st_mode & 0o077:
        raise ValueError("keystore must be an owner-only regular file")
    return path

def private_directory(path):
    s = path.lstat()
    if not stat.S_ISDIR(s.st_mode) or s.st_uid != os.getuid() or s.st_mode & 0o077:
        raise ValueError("output parent must be an owner-only real directory")
    return path

def payload(path):
    """Compare all non-signature ZIP members, including native libraries and manifest."""
    with ZipFile(path) as archive:
        members = archive.infolist()
        if len({m.filename for m in members}) != len(members):
            raise ValueError("duplicate APK entries")
        out = {}
        for member in members:
            if SIGNATURE_ENTRY.fullmatch(member.filename):
                continue
            with archive.open(member) as stream:
                out[member.filename] = (member.file_size,
                                        hashlib.file_digest(stream, "sha256").hexdigest())
        if "AndroidManifest.xml" not in out:
            raise ValueError("APK manifest missing")
        return out

def assert_payload_equal(source, signed):
    if payload(source) != payload(signed):
        raise ValueError("signing changed non-signature APK payload")

def require_interactive():
    if os.environ.get("CI") or not sys.stdin.isatty() or not sys.stderr.isatty():
        raise ValueError("owner-interactive local terminal required; no CI or piped passwords")

def run_checked(*args):
    try:
        subprocess.run(list(map(str, args)), check=True, timeout=180)
    except (OSError, subprocess.SubprocessError):
        raise ValueError("SDK signing or alignment command failed") from None

def sign(args):
    require_interactive()
    if not COMMIT.fullmatch(args.source_commit) or not HEX.fullmatch(args.owner_cert_sha256):
        raise ValueError("exact source commit and owner certificate pin required")
    if not 2 <= args.version_code <= 2100000000:
        raise ValueError("development versionCode must be at least 2")
    source = args.input.absolute()
    output = args.output.absolute()
    tools = args.sdk_build_tools.absolute()
    if output.suffix != ".apk" or os.path.lexists(output):
        raise ValueError("new nonexisting .apk output required")
    private_directory(output.parent)
    key = private_regular(args.keystore.absolute())
    if source == output or key == source:
        raise ValueError("source, keystore and output must be distinct")
    before = inspect(source, args.input_sha256, tools)
    if before.version != args.version_code:
        raise ValueError("reviewed versionCode does not match input APK")
    # A previously signed CI APK must already be aligned; never edit its source bytes.
    run_checked(tools / "zipalign", "-c", "-P", "16", "4", source)
    with tempfile.TemporaryDirectory(prefix=".keyboard-sign-", dir=output.parent) as directory:
        signed = Path(directory) / "candidate.apk"
        # apksigner itself prompts for the keystore/key password. No password
        # argument, environment injection, stdin redirection or password logging.
        run_checked(tools / "apksigner", "sign", "--ks", key, "--ks-key-alias",
                    args.alias, "--v4-signing-enabled", "false", "--out", signed, source)
        os.chmod(signed, 0o600)
        candidate = inspect(signed, sha256(signed), tools)
        if candidate.signer != args.owner_cert_sha256 or candidate.version != before.version:
            raise ValueError("signed candidate certificate or version differs from owner pin")
        assert_payload_equal(source, signed)
        run_checked(tools / "zipalign", "-c", "-P", "16", "4", signed)
        if sha256(source) != before.digest:
            raise ValueError("input changed while signing")
        # Same-filesystem hard link publishes only after all verification, refuses overwrite.
        os.link(signed, output)
        print("PASS signed development APK, exact non-signature payload preserved")
        print("Source revision (owner supplied):", args.source_commit)
        print("Input SHA-256:", before.digest)
        print("Output SHA-256:", candidate.digest)
        print("Public signer SHA-256:", candidate.signer)
        print("Version code:", candidate.version)
        print("No installation authorized; separate recovery, upgrade and runtime gates required.")

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--input", type=Path, required=True)
    p.add_argument("--input-sha256", required=True)
    p.add_argument("--output", type=Path, required=True)
    p.add_argument("--sdk-build-tools", type=Path, required=True)
    p.add_argument("--keystore", type=Path, required=True)
    p.add_argument("--alias", required=True)
    p.add_argument("--owner-cert-sha256", required=True)
    p.add_argument("--source-commit", required=True)
    p.add_argument("--version-code", type=int, required=True)
    try:
        sign(p.parse_args())
        return 0
    except (ValueError, OSError, BadZipFile) as exc:
        print("BLOCKED: " + str(exc), file=sys.stderr)
        return 1

if __name__ == "__main__":
    raise SystemExit(main())
