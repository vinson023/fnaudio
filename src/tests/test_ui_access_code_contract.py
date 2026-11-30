import unittest

try:
    from android_sources import java_file
except ImportError:
    from tests.android_sources import java_file
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


class AndroidAccessCodeContractTests(unittest.TestCase):
    def test_android_login_exposes_and_persists_access_code(self):
        layout = (ROOT / ".." / "android-client" / "app" / "src" / "main" / "res" / "layout" / "activity_login.xml").read_text(encoding="utf-8")
        profile = java_file("data/ConnectionProfile.java").read_text(encoding="utf-8")
        login = java_file("ui/LoginActivity.java").read_text(encoding="utf-8")
        factory = java_file("network/HttpClientFactory.java").read_text(encoding="utf-8")
        auth = java_file("network/FnOsAuthClient.java").read_text(encoding="utf-8")
        self.assertIn('android:id="@+id/accessCode"', layout)
        self.assertIn('accessCode', profile)
        self.assertIn('withAccessCode', profile)
        self.assertIn('accessCode', login)
        self.assertIn('X-Access-Code', factory)
        self.assertIn('X-Access-Code', auth)

    def test_fn_connect_login_carries_access_code_into_resolved_profile(self):
        login = java_file("ui/LoginActivity.java").read_text(encoding="utf-8")
        fn_connect_block = login[login.index('ConnectionProfile profile = ConnectionProfile.create('):login.index('authenticate(profile, passwordValue', login.index('ConnectionProfile profile = ConnectionProfile.create('))]
        self.assertIn('.withAccessCode(accessCode.getText().toString())', fn_connect_block)
