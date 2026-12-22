"""Tests for the version-code formula and the decrease detection of version-table.py.

Run: python3 -m unittest discover scripts   (or `cd scripts && python3 -m unittest`)
"""

import importlib.util
import os
import unittest

_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "version-table.py")
_spec = importlib.util.spec_from_file_location("version_table", _PATH)
vt = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(vt)


class VersionCodeFormula(unittest.TestCase):
    def test_epoch_is_zero(self):
        self.assertEqual(0, vt.version_code(1735689600))  # 2025-01-01T00:00Z

    def test_whole_minutes_are_floored(self):
        self.assertEqual(1, vt.version_code(1735689600 + 119))
        self.assertEqual(2, vt.version_code(1735689600 + 120))

    def test_later_commit_has_higher_code(self):
        self.assertLess(vt.version_code(1797868546), vt.version_code(1797869213))


class LiteralVersionCode(unittest.TestCase):
    def test_reads_a_literal(self):
        self.assertEqual(1, vt.literal_version_code("        versionCode = 1\n"))

    def test_none_when_computed(self):
        self.assertIsNone(vt.literal_version_code("versionCode = gitVersionCode\n"))


class DatabaseVersion(unittest.TestCase):
    def test_inline_annotation_version(self):
        self.assertEqual(2, vt.database_version("@Database(entities = [A::class], version = 2)"))

    def test_constant_version(self):
        src = "@Database(entities = [A::class], version = VERSION)\nconst val VERSION = 3\n"
        self.assertEqual(3, vt.database_version(src))

    def test_missing_file(self):
        self.assertIsNone(vt.database_version(None))


class DecreaseDetection(unittest.TestCase):
    # Rows are newest first; (code, literal) pairs.
    def test_increasing_codes_are_fine(self):
        self.assertEqual([False, False, False], vt.flag_decreases([(30, False), (20, False), (10, False)]))

    def test_equal_or_lower_than_older_is_flagged(self):
        self.assertEqual([True, True, False, False], vt.flag_decreases([(10, False), (20, False), (20, False), (5, False)]))

    def test_older_literal_one_is_exempt(self):
        self.assertEqual([False, False], vt.flag_decreases([(0, False), (1, True)]))

    def test_oldest_commit_is_never_flagged(self):
        self.assertEqual([False], vt.flag_decreases([(1, True)]))


if __name__ == "__main__":
    unittest.main()
