import sys
import unittest

sys.path.insert(0, "app/server")

from library_unreadable_policy import (
    MAX_UNREADABLE_PATH_TEXT,
    MAX_UNREADABLE_SAMPLES,
    append_unreadable_sample,
    snapshot_unreadable_samples,
    unreadable_path_text,
)


class LibraryUnreadablePolicyTests(unittest.TestCase):
    def test_samples_are_capped_and_paths_are_bounded(self):
        samples = []
        for index in range(MAX_UNREADABLE_SAMPLES + 4):
            append_unreadable_sample(samples, "/music/%d.mp3" % index + ("x" * (MAX_UNREADABLE_PATH_TEXT + 1)))
        self.assertEqual(len(samples), MAX_UNREADABLE_SAMPLES)
        self.assertIn("/music/0.mp3", samples[0])
        self.assertEqual(len(samples[0]), MAX_UNREADABLE_PATH_TEXT)

    def test_non_text_values_do_not_invoke_string_conversion(self):
        class ExplodingString:
            def __str__(self):
                raise AssertionError("must not stringify")

        self.assertEqual(unreadable_path_text(ExplodingString()), "")
        samples = append_unreadable_sample([], ExplodingString())
        self.assertEqual(samples, [""])

    def test_append_tolerates_a_non_list_target(self):
        self.assertEqual(append_unreadable_sample(None, "/music/a.mp3"), ["/music/a.mp3"])

    def test_snapshot_is_bounded_and_isolates_broken_iterables(self):
        class Broken(list):
            def __iter__(self):
                yield "/music/ok.mp3"
                raise RuntimeError("broken")

        self.assertEqual(snapshot_unreadable_samples(["/m/%d" % i for i in range(MAX_UNREADABLE_SAMPLES + 5)]), ["/m/%d" % i for i in range(MAX_UNREADABLE_SAMPLES)])
        self.assertEqual(snapshot_unreadable_samples(Broken()), ["/music/ok.mp3"])
        self.assertEqual(snapshot_unreadable_samples(object()), [])


if __name__ == "__main__":
    unittest.main()
