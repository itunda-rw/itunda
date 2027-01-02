"""python3 -m unittest survey_test (from this folder); needs only the standard library."""
import unittest

from survey import grid_of, name_for, tidy

GRID = grid_of([("KG 1 Street", [(-1.9500, 30.0700), (-1.9500, 30.0730)])])


class Survey(unittest.TestCase):
    def test_writes_street_codes_one_way(self):
        self.assertEqual("KK 199 Street", tidy("kk 199 st"))
        self.assertEqual("KG 354D Street", tidy("KG 354D  St"))
        self.assertEqual("KG 7 Avenue", tidy("KG 7 Ave"))
        self.assertIsNone(tidy("KG NEW 3 St"))

    def test_a_road_along_a_surveyed_street_takes_its_name(self):
        self.assertEqual("KG 1 Street", name_for([(-1.95004, 30.0705), (-1.95005, 30.0725)], GRID))

    def test_a_road_across_it_or_mostly_elsewhere_does_not(self):
        self.assertIsNone(name_for([(-1.9495, 30.0715), (-1.9505, 30.0715)], GRID))
        self.assertIsNone(name_for([(-1.9500, 30.0728), (-1.9500, 30.0760)], GRID))
        self.assertIsNone(name_for([(-1.9510, 30.0705), (-1.9510, 30.0725)], GRID))


if __name__ == "__main__":
    unittest.main()
