"""Read-only preflight for owner-local Keyboard APK upgrades. No ADB or signing."""
import argparse
import hashlib
from pathlib import Path
import re
import subprocess
import sys
from dataclasses import dataclass
from verify_offline_permissions import verify

PACKAGE = "com.goreecloud.keyboard"
HEX = re.compile(r"[0-9a-f]{64}")
SIGNER = re.compile(r"Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})")
BADGING = re.compile(r"package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']*)'(?: .*)?")

@dataclass(frozen=True)
class Identity:
    package: str
    version: int
    signer: str
    digest: str

def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def checked_digest(path, expected):
    if not HEX.fullmatch(expected):
        raise ValueError("expected lowercase SHA-256 pin")
    if not path.is_file() or path.is_symlink():
        raise ValueError("APK must be a regular non-symlink file")
    if sha256(path) != expected:
        raise ValueError("APK SHA-256 mismatch")
    return expected

def run(tool, *args):
    try:
        result = subprocess.run([str(tool), *map(str, args)], check=True,
                                capture_output=True, text=True, timeout=60)
    except (OSError, subprocess.SubprocessError):
        raise ValueError("SDK inspection failed") from None
    return result.stdout

def parse_identity(cert, badging, digest):
    signers = [SIGNER.fullmatch(line.strip()) for line in cert.splitlines()
               if "certificate SHA-256 digest:" in line and line.strip().startswith("Signer #")]
    if len(signers) != 1 or signers[0] is None:
        raise ValueError("exactly one verified signer required")
    packages = [BADGING.fullmatch(line) for line in badging.splitlines()
                if line.startswith("package:")]
    if len(packages) != 1 or packages[0] is None:
        raise ValueError("unparseable or ambiguous package identity")
    p, v, _ = packages[0].groups()
    if p != PACKAGE or not 0 < int(v) <= 2100000000:
        raise ValueError("unexpected package or version code")
    return Identity(p, int(v), signers[0].group(1), digest)

def inspect(path, expected, tools):
    # Caller supplies trusted SDK build-tools directory, never an executable from the APK.
    digest = checked_digest(path, expected)
    identity = parse_identity(run(tools / "apksigner", "verify", "--print-certs", path),
                              run(tools / "aapt", "dump", "badging", path), digest)
    verify(run(tools / "aapt", "dump", "permissions", path))
    # Detect ordinary concurrent replacement during inspection. Stage in an owner-only directory.
    checked_digest(path, expected)
    return identity

def blockers(baseline, candidate, owner_cert):
    if not HEX.fullmatch(owner_cert):
        raise ValueError("expected owner certificate SHA-256 pin")
    issues = []
    if baseline.package != PACKAGE or candidate.package != PACKAGE:
        issues.append("package mismatch")
    if baseline.signer != owner_cert:
        issues.append("installed baseline is not signed by the pinned owner key")
    if candidate.signer != owner_cert:
        issues.append("candidate is not signed by the pinned owner key")
    if baseline.signer != candidate.signer:
        issues.append("signing certificate mismatch")
    if candidate.version <= baseline.version:
        issues.append("candidate versionCode must strictly increase")
    if candidate.digest == baseline.digest:
        issues.append("candidate is identical to baseline")
    return issues

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--installed-apk", type=Path, required=True,
                   help="trusted baseline APK whose bytes were independently matched to installed app")
    p.add_argument("--installed-sha256", required=True)
    p.add_argument("--candidate-apk", type=Path, required=True)
    p.add_argument("--candidate-sha256", required=True)
    p.add_argument("--owner-cert-sha256", required=True,
                   help="independently pinned public certificate fingerprint, not a password")
    p.add_argument("--sdk-build-tools", type=Path, required=True)
    a = p.parse_args()
    try:
        baseline = inspect(a.installed_apk.absolute(), a.installed_sha256, a.sdk_build_tools.absolute())
        candidate = inspect(a.candidate_apk.absolute(), a.candidate_sha256, a.sdk_build_tools.absolute())
        issues = blockers(baseline, candidate, a.owner_cert_sha256)
        if issues:
            for issue in issues:
                print("BLOCKED: " + issue, file=sys.stderr)
            return 1
        print("PASS offline upgrade preflight; separate device identity, rollback and runtime gates required")
        return 0
    except (ValueError, OSError) as exc:
        print("BLOCKED: " + str(exc), file=sys.stderr)
        return 1

if __name__ == "__main__":
    raise SystemExit(main())
