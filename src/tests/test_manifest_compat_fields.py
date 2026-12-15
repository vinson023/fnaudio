"""R652: manifest compatibility and update-note fields required by fnOS docs.

The 2026-12-14 developer documentation lists ``os_min_version`` (lowest fnOS
release the package is really tested on) and ``changelog`` (short, user-facing
update note shown by App Center).  Both were missing from ``src/manifest``.

The value of ``os_min_version`` is pinned to 1.2.1202 on purpose: that is the
fnOS version where the package was actually installed, upgraded, configured and
CGI-probed (R650, 192.168.5.141).  Lowering it requires repeating that run on an
older release first.
"""

import pathlib
import re
import unittest


def manifest_values(text):
    values = {}
    for line in text.split("\n"):
        if "=" not in line or line.lstrip().startswith("#"):
            continue
        name, _, value = line.partition("=")
        values.setdefault(name.strip(), value.strip())
    return values


class ManifestCompatFieldsTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        root = pathlib.Path(__file__).resolve().parents[2]
        cls.raw = (root / "src" / "manifest").read_bytes()
        cls.text = cls.raw.decode("utf-8")
        cls.values = manifest_values(cls.text)

    def test_manifest_declares_the_tested_minimum_fnos_version(self):
        self.assertIn("os_min_version", self.values, "os_min_version is undeclared")
        value = self.values["os_min_version"]
        self.assertRegex(value, r"^\d+\.\d+\.\d+$")
        self.assertEqual(value, "1.2.1202",
                         "only raise/lower this after an equivalent install/upgrade/config run")

    def test_manifest_carries_a_short_user_facing_changelog(self):
        self.assertIn("changelog", self.values, "changelog is undeclared")
        value = self.values["changelog"]
        self.assertTrue(value, "changelog must not be empty")
        self.assertLessEqual(len(value), 160, "changelog is meant to be a concise update note")
        self.assertNotIn("=", value)
        for char in value:
            self.assertGreaterEqual(ord(char), 0x20, "control characters are not allowed")

    def test_compat_fields_are_plain_active_lines_not_comments(self):
        active = {
            line.partition("=")[0].strip()
            for line in self.text.split("\n")
            if "=" in line and not line.lstrip().startswith("#")
        }
        self.assertIn("os_min_version", active)
        self.assertIn("changelog", active)
        # The manifest must stay LF-only without BOM as the packaging test requires.
        self.assertNotIn(b"\r", self.raw)
        self.assertFalse(self.raw.startswith(b"\xef\xbb\xbf"))


if __name__ == "__main__":
    unittest.main()
