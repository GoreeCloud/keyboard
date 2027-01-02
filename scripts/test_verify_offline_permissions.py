import unittest
from verify_offline_permissions import verify

BASE = "package: com.goreecloud.keyboard\n"

class PermissionTests(unittest.TestCase):
    def test_empty_permissions(self):
        self.assertEqual(verify(BASE), 0)
    def test_internal_signature_permission(self):
        self.assertEqual(verify(BASE + "uses-permission: name='com.goreecloud.keyboard.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'\n"), 1)
    def test_network_denied(self):
        with self.assertRaises(ValueError):
            verify(BASE + "uses-permission: name='android.permission.READ_CONTACTS'\n")
    def test_microphone_denied(self):
        with self.assertRaises(ValueError):
            verify(BASE + "uses-permission-sdk-23: name='android.permission.RECORD_AUDIO'\n")
    def test_malformed_denied(self):
        with self.assertRaises(ValueError):
            verify(BASE + "uses-permission: unexpected\n")
    def test_wrong_package_denied(self):
        with self.assertRaises(ValueError):
            verify("package: com.example.other\n")

if __name__ == "__main__":
    unittest.main()
