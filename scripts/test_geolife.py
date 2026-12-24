"""Tests for the converter of real tracks.

Run: python3 -m unittest discover -s scripts
"""

import unittest
from datetime import timedelta

import geolife


def at(minutes):
    return geolife.when("2008-01-01 00:00:00") + timedelta(minutes=minutes)


class Labels(unittest.TestCase):
    def test_reads_ways_of_travelling_in_order_and_without_overlaps(self):
        text = (
            "Start Time\tEnd Time\tTransportation Mode\n"
            "2008/01/01 00:10:00\t2008/01/01 00:20:00\tbus\n"
            "2008/01/01 00:00:00\t2008/01/01 00:10:00\twalk\n"
            "2008/01/01 00:15:00\t2008/01/01 00:30:00\tcar\n"
        )
        self.assertEqual([(at(0), at(10), "walk"), (at(10), at(20), "bus")], geolife.read_labels(text))

    def test_a_long_gap_in_the_locs_is_cut_out(self):
        times = [at(1), at(3), at(20), at(24), at(40)]
        self.assertEqual([(at(1), at(3), "bus"), (at(20), at(24), "bus")], geolife.tracked([(at(0), at(60), "bus")], times))


class Speeds(unittest.TestCase):
    def test_speed_comes_from_the_neighbours(self):
        step = 1 / 6371000 * 180 / 3.141592653589793 * 50  # 50 m north
        locs = [(at(0) + timedelta(seconds=5 * i), 50 + step * i, 5.0) for i in range(3)]
        self.assertAlmostEqual(10.0, geolife.speed_at(locs, 1), places=1)
        self.assertIsNone(geolife.speed_at(locs, 0))


if __name__ == "__main__":
    unittest.main()
