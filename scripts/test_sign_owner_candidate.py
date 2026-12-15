import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile
from sign_owner_candidate import (payload, assert_payload_equal, private_regular,
                                  private_directory, require_interactive, run_checked)

def apk(path, entries):
    with ZipFile(path, "w") as out:
        for name, data in entries:
            out.writestr(name, data)

class OwnerSigningTests(unittest.TestCase):
    def test_signature_metadata_changes_allowed(self):
        with tempfile.TemporaryDirectory() as d:
            a,b=Path(d)/"a.apk",Path(d)/"b.apk"
            common=[("AndroidManifest.xml",b"manifest"),("classes.dex",b"code"),
                    ("META-INF/LICENSE",b"notice")]
            apk(a,common+[("META-INF/OLD.RSA",b"old"),("META-INF/MANIFEST.MF",b"sig")])
            apk(b,common+[("META-INF/NEW.RSA",b"new"),("META-INF/NEW.SF",b"sig")])
            assert_payload_equal(a,b)
    def test_payload_modification_refused(self):
        with tempfile.TemporaryDirectory() as d:
            a,b=Path(d)/"a.apk",Path(d)/"b.apk"
            apk(a,[("AndroidManifest.xml",b"manifest"),("classes.dex",b"code")])
            apk(b,[("AndroidManifest.xml",b"manifest"),("classes.dex",b"other")])
            with self.assertRaises(ValueError): assert_payload_equal(a,b)
    def test_license_not_signature_metadata(self):
        with tempfile.TemporaryDirectory() as d:
            a,b=Path(d)/"a.apk",Path(d)/"b.apk"
            apk(a,[("AndroidManifest.xml",b"m"),("META-INF/LICENSE",b"a")])
            apk(b,[("AndroidManifest.xml",b"m"),("META-INF/LICENSE",b"b")])
            with self.assertRaises(ValueError): assert_payload_equal(a,b)
    def test_missing_manifest_refused(self):
        with tempfile.TemporaryDirectory() as d:
            a=Path(d)/"a.apk"; apk(a,[("classes.dex",b"code")])
            with self.assertRaises(ValueError): payload(a)
    def test_duplicate_zip_member_refused(self):
        import warnings
        with tempfile.TemporaryDirectory() as d:
            a=Path(d)/"a.apk"
            with warnings.catch_warnings():
                warnings.simplefilter("ignore", UserWarning)
                apk(a,[("AndroidManifest.xml",b"m"),("classes.dex",b"a"),("classes.dex",b"b")])
            with self.assertRaises(ValueError): payload(a)
    def test_private_keystore_and_symlink_refusal(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"key.p12"; p.write_bytes(b"test-only"); p.chmod(0o600)
            self.assertEqual(p,private_regular(p))
            p.chmod(0o644)
            with self.assertRaises(ValueError): private_regular(p)
            p.chmod(0o600); link=Path(d)/"link"; link.symlink_to(p)
            with self.assertRaises(ValueError): private_regular(link)
    def test_private_output_directory(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d); p.chmod(0o700); self.assertEqual(p,private_directory(p))
            p.chmod(0o755)
            with self.assertRaises(ValueError): private_directory(p)
    def test_no_ci_or_noninteractive_signing(self):
        with patch.dict(os.environ,{"CI":"true"}):
            with self.assertRaises(ValueError): require_interactive()
        with patch.dict(os.environ,{},clear=True), patch("sys.stdin.isatty",return_value=False):
            with self.assertRaises(ValueError): require_interactive()
    def test_tool_failure_refused(self):
        with self.assertRaises(ValueError): run_checked("/nonexistent/gc-sdk-tool")

if __name__ == "__main__":
    unittest.main()
