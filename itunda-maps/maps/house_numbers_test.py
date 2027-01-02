"""python3 -m unittest house_numbers_test (from this folder); needs only the standard library."""
import struct
import unittest

from house_numbers import Last, number, pack
from plots import Plots, inside

STREET = [(-1.950, 30.070), (-1.950, 30.073)]  # east of the centre, so it starts at its western end


class Numbering(unittest.TestCase):
    def test_odd_on_the_left_even_on_the_right_by_20_m_section(self):
        # Walking east, north is on the left.
        buildings = [(-1.9499, 30.0720), (-1.9499, 30.0710), (-1.9501, 30.0715), (-1.9501, 30.0725)]
        names, records = number({"KG 1 Avenue": [STREET]}, buildings, lambda *_: None)
        found = {(lat, lon): no for lat, lon, no, _, _ in records}
        self.assertEqual([(0, "KG 1 Avenue")], names)
        # 111 m and 222 m from the western end are sections 5 and 11.
        self.assertEqual([11, 23], [found[-1.9499, 30.0710], found[-1.9499, 30.0720]])
        self.assertEqual([18, 28], [found[-1.9501, 30.0715], found[-1.9501, 30.0725]])

    def test_two_in_one_section_are_told_apart(self):
        _, records = number({"A": [STREET]}, [(-1.9499, 30.07100), (-1.9498, 30.07101)], lambda *_: None)
        self.assertEqual([(11, 0), (11, 1)], sorted((r[2], r[3]) for r in records))

    def test_one_plot_has_one_number_and_keeps_it(self):
        box = (-1.97, 30.05, -1.94, 30.08)
        ring = [(-1.9499, 30.0709), (-1.9499, 30.0712), (-1.9490, 30.0712), (-1.9490, 30.0709)]
        self.assertTrue(inside(-1.9495, 30.0710, ring))
        self.assertFalse(inside(-1.9495, 30.0714, ring))
        plot_at = Plots([ring]).at
        # The front house, and one far behind it, beyond the reach of the street.
        compound = [(-1.9492, 30.0710), (-1.94985, 30.0710)]
        names, records = number({"A": [STREET]}, compound, lambda *_: "V, S, D", plot_at=plot_at)
        self.assertEqual([(11, 0), (11, 128)], sorted(r[2:4] for r in records))
        self.assertEqual((-1.94985, 30.0710), next(r[:2] for r in records if r[3] == 0))
        _, again = number({"A": [STREET]}, compound + [(-1.9497, 30.0711)], lambda *_: "V, S, D",
                          Last(pack(names, records, box)), plot_at)
        self.assertEqual([(11, 0), (11, 128), (11, 128)], sorted(r[2:4] for r in again))

    def test_a_new_house_moves_nobody(self):
        box = (-1.97, 30.05, -1.94, 30.08)
        village = lambda *_: "Amahoro, Remera, Gasabo"
        before = [(-1.9499, 30.07101), (-1.960, 30.060), (-1.963, 30.064)]
        names, records = number({"A": [STREET]}, before, village)
        last = Last(pack(names, records, box))
        # Built since: one just before the first house in the street, and one in the middle of the village.
        after = [(-1.9499, 30.07100)] + before + [(-1.9615, 30.062)]
        _, again = number({"A": [STREET]}, after, village, last)
        had = {(r[0], r[1]): r[2:4] for r in records}
        now = {(r[0], r[1]): r[2:4] for r in again}
        self.assertEqual(had, {k: now[k] for k in had})
        self.assertEqual((11, 1), now[-1.9499, 30.07100])
        self.assertEqual((3, 0), now[-1.9615, 30.062])

    def test_the_order_of_drawing_does_not_move_the_start(self):
        buildings = [(-1.9499, 30.0710)]
        _, one = number({"A": [STREET]}, buildings, lambda *_: None)
        _, other = number({"A": [STREET[::-1]]}, buildings, lambda *_: None)
        self.assertEqual(one, other)

    def test_away_from_streets_a_building_is_numbered_in_its_village(self):
        buildings = [(-1.960, 30.070), (-1.9601, 30.0701), (-1.963, 30.074)]
        names, records = number({"A": [STREET]}, buildings, lambda *_: "Amahoro, Remera, Gasabo")
        self.assertEqual((1, "Amahoro, Remera, Gasabo"), names[-1])
        self.assertEqual([1, 2, 3], sorted(r[2] for r in records))

    def test_the_file_says_how_many(self):
        data = pack([(0, "A")], [(-1.95, 30.06, 5, 0, 0)], (-2.85, 28.85, -1.04, 30.91))
        self.assertEqual(b"NUM2", data[:4])
        rows, cols, south, west, names, records = struct.unpack(">iiiiii", data[4:28])
        self.assertEqual((1, 1, -2850000, 28850000), (names, records, south, west))
        self.assertEqual(28 + 4 * (rows * cols + 1) + 7 + 1 + 16 + 2 + 1, len(data))


if __name__ == "__main__":
    unittest.main()
