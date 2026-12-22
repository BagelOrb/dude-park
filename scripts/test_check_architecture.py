"""Tests for the package rules of check-architecture.py.

Run: python3 -m unittest discover -s scripts
"""

import importlib.util
import os
import unittest

_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "check-architecture.py")
_spec = importlib.util.spec_from_file_location("check_architecture", _PATH)
arch = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(arch)


def problems(package, *imports):
    return arch.check([("X.kt", package, "\n".join(f"import {name}" for name in imports))])


class PackageRules(unittest.TestCase):
    def assert_refused(self, package, imported):
        self.assertEqual(1, len(problems(package, imported)))

    def test_feature_may_use_core_and_domain(self):
        self.assertEqual([], problems("feature.map", arch.BASE + "core.data.X", arch.BASE + "domain.labels.X"))

    def test_app_may_use_everything(self):
        self.assertEqual([], problems("app", arch.BASE + "feature.map.X", arch.BASE + "core.database.X"))

    def test_feature_may_not_use_another_feature(self):
        self.assert_refused("feature.map", arch.BASE + "feature.timeline.X")

    def test_feature_may_not_use_the_database(self):
        self.assert_refused("feature.map", arch.BASE + "core.database.X")

    def test_core_may_not_use_a_feature(self):
        self.assert_refused("core.data", arch.BASE + "feature.map.X")

    def test_subpackage_counts_as_its_area(self):
        self.assertEqual([], problems("core.labels.ui", arch.BASE + "core.labels.X"))

    def test_core_model_depends_on_nothing(self):
        self.assert_refused("core.model", arch.BASE + "core.settings.X")

    def test_domain_is_pure_kotlin(self):
        self.assert_refused("domain.labels", "android.net.Uri")

    def test_domain_may_not_use_the_repositories(self):
        self.assert_refused("domain.detection", arch.BASE + "core.data.X")

    def test_only_listed_core_packages_use_domain(self):
        self.assertEqual([], problems("core.labels", arch.BASE + "domain.labels.X"))
        self.assert_refused("core.data", arch.BASE + "domain.labels.X")

    def test_the_label_classes_of_core_do_not_use_detection(self):
        self.assert_refused("core.labels", arch.BASE + "domain.detection.X")

    def test_restore_uses_only_the_label_rules(self):
        self.assertEqual([], problems("core.backup", arch.BASE + "domain.labels.X"))
        self.assert_refused("core.backup", arch.BASE + "domain.detection.X")

    def test_domain_may_not_use_app_resources(self):
        self.assert_refused("domain.labels", arch.BASE + "R")
        self.assertEqual([], problems("feature.map", arch.BASE + "R"))

    def test_known_violation_is_exempt_only_in_its_own_package(self):
        text = f"import {arch.BASE}app.X"
        self.assertEqual([], arch.check([("TrackingService.kt", "feature.tracking", text)]))
        self.assertEqual(1, len(arch.check([("TrackingService.kt", "feature.map", text)])))

    def test_cycle_is_reported(self):
        files = [("A.kt", "core.data", f"import {arch.BASE}core.ui.X"), ("B.kt", "core.ui", f"import {arch.BASE}core.data.X")]
        self.assertEqual(["package cycle: core.data -> core.ui -> core.data"], arch.check(files))


if __name__ == "__main__":
    unittest.main()
