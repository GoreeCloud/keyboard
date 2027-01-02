import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch
from verify_update_preflight import (Identity, PACKAGE, blockers, checked_digest,
                                     inspect, parse_identity, sha256)

A, B, X, Y = ("a"*64, "b"*64, "c"*64, "d"*64)
CERT = "Signer #1 certificate SHA-256 digest: " + A + "\n"
BADGE = "package: name='com.goreecloud.keyboard' versionCode='2' versionName='dev'\n"
PERMS = "package: com.goreecloud.keyboard\n"

class UpdatePreflightTests(unittest.TestCase):
    def test_same_owner_upgrade(self):
        self.assertEqual([], blockers(Identity(PACKAGE,1,A,X), Identity(PACKAGE,2,A,Y), A))
    def test_wrong_signer(self):
        issues = blockers(Identity(PACKAGE,1,A,X), Identity(PACKAGE,2,B,Y), A)
        self.assertIn("signing certificate mismatch", issues)
    def test_owner_pin_mismatch(self):
        self.assertIn("installed baseline is not signed by the pinned owner key",
                      blockers(Identity(PACKAGE,1,A,X), Identity(PACKAGE,2,A,Y), B))
    def test_same_version_refused(self):
        self.assertIn("candidate versionCode must strictly increase",
                      blockers(Identity(PACKAGE,1,A,X), Identity(PACKAGE,1,A,Y), A))
    def test_downgrade_refused(self):
        self.assertTrue(blockers(Identity(PACKAGE,3,A,X), Identity(PACKAGE,2,A,Y), A))
    def test_identical_refused(self):
        self.assertIn("candidate is identical to baseline",
                      blockers(Identity(PACKAGE,1,A,X), Identity(PACKAGE,2,A,X), A))
    def test_bad_owner_pin(self):
        with self.assertRaises(ValueError):
            blockers(Identity(PACKAGE,1,A,X), Identity(PACKAGE,2,A,Y), "bad")
    def test_parses_single_signer(self):
        self.assertEqual(Identity(PACKAGE,2,A,X), parse_identity(CERT, BADGE, X))
    def test_multiple_signers_refused(self):
        with self.assertRaises(ValueError):
            parse_identity(CERT + "Signer #2 certificate SHA-256 digest: " + B, BADGE, X)
    def test_missing_signer_refused(self):
        with self.assertRaises(ValueError):
            parse_identity("", BADGE, X)
    def test_wrong_package_refused(self):
        with self.assertRaises(ValueError):
            parse_identity(CERT, BADGE.replace(PACKAGE, "com.other"), X)
    def test_ambiguous_badging_refused(self):
        with self.assertRaises(ValueError):
            parse_identity(CERT, BADGE + BADGE, X)
    def test_hash_mismatch_and_symlink(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d)/"candidate.apk"
            p.write_bytes(b"fixture")
            self.assertEqual(sha256(p), checked_digest(p, sha256(p)))
            with self.assertRaises(ValueError):
                checked_digest(p, X)
            link = Path(d)/"link.apk"; link.symlink_to(p)
            with self.assertRaises(ValueError):
                checked_digest(link, sha256(p))
    def test_permission_check_reused(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d)/"candidate.apk"; p.write_bytes(b"fixture")
            with patch("verify_update_preflight.run", side_effect=[CERT, BADGE, PERMS]):
                self.assertEqual(A, inspect(p, sha256(p), Path(d)).signer)
            with patch("verify_update_preflight.run", side_effect=[
                CERT, BADGE, PERMS+"uses-permission: name='android.permission.READ_CONTACTS'\n"]):
                with self.assertRaises(ValueError):
                    inspect(p, sha256(p), Path(d))
    def test_tool_failure_refused(self):
        with tempfile.TemporaryDirectory() as d:
            p = Path(d)/"candidate.apk"; p.write_bytes(b"fixture")
            with self.assertRaises(ValueError):
                inspect(p, sha256(p), Path(d))

if __name__ == "__main__":
    unittest.main()
