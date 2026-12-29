"""Tests for the rules of check-test-kinds.py.

Run: python3 -m unittest discover -s scripts
"""

import importlib.util
import os
import unittest

_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "check-test-kinds.py")
_spec = importlib.util.spec_from_file_location("check_test_kinds", _PATH)
kinds = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(kinds)

ROBOLECTRIC = "@RunWith(RobolectricTestRunner::class)\n"


def test_class(kind, name="XTest", runner="", body=""):
    category = f"@Category(TestKind.{kind}::class)\n" if kind else ""
    return f"{runner}{category}class {name} {{\n    {body}\n    @Test\n    fun x() = Unit\n}}\n"


def problems(*parts):
    return kinds.check([("X.kt", "\n".join(parts))])


class TestKinds(unittest.TestCase):
    def assert_kind(self, kind, **test):
        self.assertEqual([], problems(test_class(kind, **test)))
        for other in {"Logic", "ViewModel", "Android", "Database", "Screen"} - {kind}:
            with self.subTest(other):
                self.assertEqual(1, len(problems(test_class(other, **test))))

    def test_a_test_without_a_kind_is_refused(self):
        self.assertEqual(1, len(problems(test_class(None))))

    def test_a_test_with_two_kinds_is_refused(self):
        self.assertEqual(1, len(problems("@Category(TestKind.Logic::class, TestKind.Simulation::class)", test_class(None))))

    def test_a_file_without_tests_needs_no_kind(self):
        self.assertEqual([], problems("class FakeClock {\n}\n"))

    def test_every_class_in_a_file_needs_its_own_kind(self):
        self.assertEqual(1, len(problems(test_class("Logic"), test_class(None, name="YTest"))))

    def test_a_class_with_modifiers_needs_a_kind_too(self):
        for modifiers in ("open ", "abstract ", "private ", "internal open ", "@Ignore "):
            with self.subTest(modifiers):
                self.assertEqual(1, len(problems(modifiers + test_class(None))))

    def test_a_plain_test_is_logic(self):
        self.assert_kind("Logic")

    def test_a_plain_test_of_a_view_model_is_view_model(self):
        self.assert_kind("ViewModel", name="MapViewModelCameraTest")

    def test_a_robolectric_test_is_android(self):
        self.assert_kind("Android", runner=ROBOLECTRIC)

    def test_a_robolectric_test_with_room_is_database(self):
        self.assert_kind("Database", runner=ROBOLECTRIC, body="val db = Room.inMemoryDatabaseBuilder()")

    def test_a_robolectric_test_that_shows_a_composable_is_screen(self):
        self.assert_kind("Screen", runner=ROBOLECTRIC, body="val host = ComposeHost()")

    def test_a_plain_test_may_be_a_simulation(self):
        self.assertEqual([], problems(test_class("Simulation")))
        self.assertEqual(1, len(problems(test_class("Simulation", runner=ROBOLECTRIC))))


if __name__ == "__main__":
    unittest.main()
