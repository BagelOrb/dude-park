"""Tests for what ui-shots.py finds suspect in a UI tree.

Run: python3 -m unittest discover -s scripts
"""

import importlib.util
import os
import unittest

_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "ui-shots.py")
_spec = importlib.util.spec_from_file_location("ui_shots", _PATH)
ui_shots = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ui_shots)


def button(bounds=(0, 0, 96, 96), children=(), **properties):
    return {"n": 1, "bounds": list(bounds), "properties": properties, "actions": ["OnClick"], "children": list(children)}


def suspect(node):
    return ui_shots.findings({"root": {"bounds": [0, 0, 800, 1600], "children": [node]}})


class Findings(unittest.TestCase):
    def test_a_named_button_of_material_size_is_fine(self):
        self.assertEqual([], suspect(button((0, 0, 80, 80), ContentDescription="[Settings]")))

    def test_a_button_without_a_name_is_suspect(self):
        self.assertIn("screen reader", suspect(button())[0])

    def test_a_button_without_a_number_is_found_by_its_place(self):
        node = button((10, 20, 106, 116))
        del node["n"]
        self.assertIn("[10, 20, 106, 116]", suspect(node)[0])

    def test_the_text_inside_a_button_names_it(self):
        self.assertEqual([], suspect(button(children=[{"bounds": [0, 0, 9, 9], "properties": {"Text": "[Navigate]"}}])))

    def test_a_small_button_is_suspect_with_its_size_in_dp(self):
        self.assertIn("24 x 40 dp", suspect(button((10, 10, 58, 90), Text="[Undo]"))[0])

    def test_a_button_that_the_edge_cuts_off_is_not_called_small(self):
        self.assertEqual([], suspect(button((784, 10, 800, 90), Text="[Custom]")))
        self.assertEqual([], suspect(button((10, 1590, 200, 1600), Text="[Car]")))

    def test_what_is_scrolled_out_of_view_is_skipped(self):
        self.assertEqual([], suspect(button((0, 0, 0, 0))))

    def test_text_that_is_not_pressed_may_be_small(self):
        self.assertEqual([], suspect({"bounds": [0, 0, 10, 10], "properties": {"Text": "[km]"}, "actions": ["GetTextLayoutResult"]}))


class Looks(unittest.TestCase):
    def test_several_are_separated_by_commas(self):
        self.assertEqual(["light", "dark"], ui_shots.looks("light,dark"))

    def test_an_unknown_one_is_refused(self):
        with self.assertRaises(ValueError):
            ui_shots.looks("sepia")


if __name__ == "__main__":
    unittest.main()
