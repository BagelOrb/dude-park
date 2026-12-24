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

    def assert_allowed(self, package, *imported):
        self.assertEqual([], problems(package, *imported))

    # Rule 1: core.model <- domain <- core <- feature <- app.
    def test_a_layer_may_use_itself_and_those_to_its_left(self):
        self.assert_allowed("app", arch.BASE + "feature.map.X", arch.BASE + "core.database.X")
        self.assert_allowed("feature.map", arch.BASE + "core.data.X", arch.BASE + "domain.labels.X", arch.BASE + "core.model.X")
        self.assert_allowed("core.data", arch.BASE + "domain.labels.X", arch.BASE + "core.settings.X")
        self.assert_allowed("domain.labels", arch.BASE + "domain.detection.X", arch.BASE + "core.model.X")

    def test_a_layer_may_not_use_one_to_its_right(self):
        self.assert_refused("core.model", arch.BASE + "domain.labels.X")
        self.assert_refused("domain.detection", arch.BASE + "core.settings.X")
        self.assert_refused("core.data", arch.BASE + "feature.map.X")
        self.assert_refused("feature.tracking", arch.BASE + "app.X")

    # Rule 2: a feature imports no other feature and not core.database.
    def test_a_feature_may_use_itself(self):
        self.assert_allowed("feature.map.maplibre", arch.BASE + "feature.map.X")

    def test_a_feature_may_not_use_another_feature_or_the_database(self):
        self.assert_refused("feature.map", arch.BASE + "feature.timeline.X")
        self.assert_refused("feature.map", arch.BASE + "core.database.X")

    # Rule 3: core.model and domain are pure Kotlin.
    def test_pure_packages_may_use_kotlin_and_java(self):
        self.assert_allowed("domain.labels", "java.time.Instant")
        self.assert_allowed("feature.map", "android.net.Uri", arch.BASE + "R")

    def test_pure_packages_may_not_use_the_platform(self):
        self.assert_refused("core.model", "android.net.Uri")
        self.assert_refused("domain.labels", "android.net.Uri")
        self.assert_refused("domain.labels", arch.BASE + "R")
        self.assert_refused("core.model", arch.BASE + "BuildConfig")

    # Rule 4: in core, Compose only in packages with "ui" in their name.
    def test_core_ui_packages_may_use_compose(self):
        self.assert_allowed("core.ui", "androidx.compose.runtime.Composable")
        self.assert_allowed("core.actions.ui", "androidx.compose.runtime.Composable")
        self.assert_allowed("core.data", "androidx.room.withTransaction")

    def test_other_core_packages_may_not_use_compose(self):
        self.assert_refused("core.actions", "androidx.compose.runtime.Composable")
        self.assert_refused("core.settings", "androidx.compose.ui.graphics.Color")

    # Rule 6: only feature.map.maplibre imports MapLibre.
    def test_the_maplibre_package_may_use_maplibre(self):
        self.assert_allowed("feature.map.maplibre", "org.maplibre.android.maps.MapView", "org.maplibre.geojson.*")

    def test_no_other_package_may_use_maplibre(self):
        self.assert_refused("feature.map", "org.maplibre.android.maps.MapView")
        self.assert_refused("feature.timeline", "org.maplibre.geojson.*")
        self.assert_refused("app", "org.maplibre.android.MapLibre")

    # An app import outside the layer packages is reported, not crashed on.
    def test_an_app_name_outside_the_layers_is_refused(self):
        self.assert_refused("feature.map", arch.BASE + "Foo")
        self.assert_refused("core.data", arch.BASE + "*")

    # Rule 5: no cycles between areas.
    def test_a_subpackage_is_part_of_its_area(self):
        files = [
            ("A.kt", "core.actions", f"import {arch.BASE}core.ui.X"),
            ("B.kt", "core.actions.ui", f"import {arch.BASE}core.actions.X"),
        ]
        self.assertEqual([], arch.check(files))

    def test_cycle_is_reported(self):
        files = [("A.kt", "core.data", f"import {arch.BASE}core.ui.X"), ("B.kt", "core.ui", f"import {arch.BASE}core.data.X")]
        self.assertEqual(["package cycle: core.data -> core.ui -> core.data"], arch.check(files))


if __name__ == "__main__":
    unittest.main()
