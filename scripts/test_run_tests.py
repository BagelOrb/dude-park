"""Tests for how run-tests.py reads a selection of tests.

Run: python3 -m unittest discover -s scripts
"""

import importlib.util
import os
import unittest

_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "run-tests.py")
_spec = importlib.util.spec_from_file_location("run_tests", _PATH)
run_tests = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(run_tests)

ALL = ["testDebugUnitTest"]


def tasks(text):
    return run_tests.gradle_arguments(run_tests.parse(text))


class Selection(unittest.TestCase):
    def test_all_runs_everything(self):
        self.assertEqual(ALL, tasks("all"))

    def test_none_only_compiles_the_tests(self):
        self.assertEqual(["compileDebugUnitTestKotlin"], tasks("none"))

    def test_kinds_are_passed_to_gradle(self):
        self.assertEqual(["testDebugUnitTest", "-Pkinds=logic,database"], tasks("logic, database"))

    def test_an_area_is_a_package_with_everything_below_it(self):
        self.assertEqual(["testDebugUnitTest", "--tests", "com.bagelorb.dudepark.feature.map.*"], tasks("all in feature.map"))

    def test_a_name_with_a_capital_is_a_class(self):
        self.assertEqual(["testDebugUnitTest", "--tests", "*.TripsTest"], tasks("all in TripsTest"))

    def test_kinds_and_areas_combine(self):
        expected = ["testDebugUnitTest", "-Pkinds=logic", "--tests", "com.bagelorb.dudepark.core.pins.*", "--tests", "*.TripsTest"]
        self.assertEqual(expected, tasks("logic in core.pins, TripsTest"))

    def test_what_is_not_a_selection_is_refused(self):
        for text in (
            "",
            "fast",
            "none in core.pins",
            "none, logic",
            "all, logic",
            "logic in",
            "in core.pins",
            "all in $(x)",
            "all in --rerun",
        ):
            with self.subTest(text), self.assertRaises(ValueError):
                run_tests.parse(text)


class PullRequestBody(unittest.TestCase):
    def test_the_tests_line_is_the_selection(self):
        self.assertEqual(
            "logic in core.pins", run_tests.selection_in("## Evidence\r\n\r\n- **Tests:** logic in core.pins\r\n- **After:** x")
        )

    def test_a_reason_after_a_dash_and_a_comment_are_left_out(self):
        self.assertEqual("none", run_tests.selection_in("Tests: `none` — only a comment changed <!-- or: all -->"))

    def test_a_line_in_a_code_block_is_only_an_example(self):
        self.assertEqual("logic", run_tests.selection_in("```\nTests: none\n```\nTests: logic"))

    def test_without_a_filled_in_line_everything_runs(self):
        for body in ("", "## Summary", "- **Tests:** <!-- none, all,\nor kinds -->\n- **Before:** x"):
            with self.subTest(body):
                self.assertEqual("all", run_tests.selection_in(body))


class Areas(unittest.TestCase):
    def test_existing_packages_and_classes_are_found(self):
        self.assertEqual([], run_tests.unknown_areas(["core.pins", "feature", "TripsTest", "DetectTrackCancellationTest"]))

    def test_one_mistyped_area_among_others_is_reported(self):
        self.assertEqual(["core.pin", "TripTest"], run_tests.unknown_areas(["core.pins", "core.pin", "TripTest"]))


class RealTracks(unittest.TestCase):
    def test_they_are_scored_when_the_selection_includes_their_test(self):
        for text in ("all", "simulation", "logic, simulation", "all in scenario", "simulation in RealTracksTest"):
            with self.subTest(text):
                self.assertTrue(run_tests.includes_real_tracks(run_tests.parse(text)))

    def test_they_are_not_scored_otherwise(self):
        for text in ("none", "logic", "all in core.pins", "logic in scenario"):
            with self.subTest(text):
                self.assertFalse(run_tests.includes_real_tracks(run_tests.parse(text)))


if __name__ == "__main__":
    unittest.main()
