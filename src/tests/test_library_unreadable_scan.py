import os
import sys
import tempfile
import unittest
from unittest.mock import patch

sys.path.insert(0, "app/server")

import library
from library_unreadable_policy import MAX_UNREADABLE_SAMPLES


class LibraryUnreadableScanTests(unittest.TestCase):
    def setUp(self):
        self._saved_scan_state = library.SCAN_STATE.copy()
        self._saved_items = library.MUSIC_CACHE["items"]
        self._saved_signature = library.FS_CACHE["signature"]
        library.SCAN_STATE.update({
            "errors": [],
            "unreadable_count": 0,
            "unreadable_paths": [],
            "scanned": 0,
            "found": 0,
        })

    def tearDown(self):
        library.SCAN_STATE.clear()
        library.SCAN_STATE.update(self._saved_scan_state)
        library.MUSIC_CACHE["items"] = self._saved_items
        library.FS_CACHE["signature"] = self._saved_signature

    def _make_library(self, root, names):
        music = os.path.join(root, "music")
        os.makedirs(music)
        for name in names:
            with open(os.path.join(music, name), "wb") as handle:
                handle.write(b"not-a-real-audio-file")
        return music

    def _scan(self, root, music, unreadable_names):
        baseline = {os.path.abspath(os.path.join(music, name)) for name in unreadable_names}

        def fake_access(path, mode):
            return os.path.abspath(path) not in baseline

        config = {"cache_dir": root, "library_path": music, "library_paths": [music]}
        with patch.object(library, "read_probe_metadata", return_value=({}, {})), \
             patch.object(library, "read_metadata", side_effect=lambda path, *a, **k: {"title": os.path.basename(path)}), \
             patch.object(library.os, "access", side_effect=fake_access):
            items, _signature = library.scan_library(music, config=config)
            status = library.library_status(config)
        return items, status

    def test_all_readable_files_report_zero_unreadable(self):
        with tempfile.TemporaryDirectory() as root:
            music = self._make_library(root, ["a.mp3", "b.flac"])
            items, status = self._scan(root, music, [])
            self.assertEqual(len(items), 2)
            self.assertEqual(status["unreadable_count"], 0)
            self.assertEqual(status["unreadable_paths"], [])

    def test_partially_unreadable_files_are_counted_and_sampled(self):
        with tempfile.TemporaryDirectory() as root:
            music = self._make_library(root, ["a.mp3", "b.flac", "c.mp3"])
            items, status = self._scan(root, music, ["b.flac"])
            self.assertEqual(len(items), 3, "unreadable files stay in the index as before")
            self.assertEqual(status["unreadable_count"], 1)
            self.assertEqual(status["unreadable_paths"], [os.path.join(music, "b.flac")])

    def test_all_unreadable_files_are_counted(self):
        with tempfile.TemporaryDirectory() as root:
            music = self._make_library(root, ["a.mp3", "b.flac"])
            _items, status = self._scan(root, music, ["a.mp3", "b.flac"])
            self.assertEqual(status["unreadable_count"], 2)
            self.assertEqual(sorted(status["unreadable_paths"]), sorted([
                os.path.join(music, "a.mp3"),
                os.path.join(music, "b.flac"),
            ]))

    def test_sample_paths_are_capped_while_count_keeps_growing(self):
        names = ["track-%02d.mp3" % index for index in range(MAX_UNREADABLE_SAMPLES + 2)]
        with tempfile.TemporaryDirectory() as root:
            music = self._make_library(root, names)
            _items, status = self._scan(root, music, names)
            self.assertEqual(status["unreadable_count"], len(names))
            self.assertEqual(len(status["unreadable_paths"]), MAX_UNREADABLE_SAMPLES)

    def test_refresh_resets_unreadable_state_before_scanning(self):
        with tempfile.TemporaryDirectory() as root:
            music = self._make_library(root, ["a.mp3"])
            config = {"cache_dir": root, "library_path": music, "library_paths": [music]}
            observed = {}

            def fake_scan(*args, **kwargs):
                observed["count"] = library.SCAN_STATE["unreadable_count"]
                observed["paths"] = list(library.SCAN_STATE["unreadable_paths"])
                return [], "signature"

            library.SCAN_STATE.update({"unreadable_count": 3, "unreadable_paths": ["/stale.mp3"]})
            with patch.object(library, "scan_libraries", side_effect=fake_scan), \
                 patch.object(library, "save_library_cache", return_value=True):
                library.refresh_library_if_changed(config, force=True)

            self.assertEqual(observed, {"count": 0, "paths": []})
            self.assertEqual(library.SCAN_STATE["unreadable_count"], 0)
            self.assertEqual(library.SCAN_STATE["unreadable_paths"], [])


if __name__ == "__main__":
    unittest.main()
