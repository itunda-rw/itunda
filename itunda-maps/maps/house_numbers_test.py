"""python3 -m unittest house_numbers_test (from this folder); needs only the standard library."""
import struct
import unittest

from house_numbers import number, pack

STREET = [(-1.950, 30.070), (-1.950, 30.073)]  # east of the centre, so it starts at its western end


class Numbering(unittest.TestCase):
    def test_odd_on_the_left_even_on_the_right_in_order_from_the_start(self):
        # Walking east, north is on the left.
        buildings = [(-1.9499, 30.0720), (-1.9499, 30.0710), (-1.9501, 30.0715), (-1.9501, 30.0725)]
        names, records = number({"KG 1 Avenue": [STREET]}, buildings, lambda *_: None)
        found = {(lat, lon): no for lat, lon, no, _ in records}
        self.assertEqual([(0, "KG 1 Avenue")], names)
        self.assertEqual([1, 3], [found[-1.9499, 30.0710], found[-1.9499, 30.0720]])
        self.assertEqual([2, 4], [found[-1.9501, 30.0715], found[-1.9501, 30.0725]])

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
        data = pack([(0, "A")], [(-1.95, 30.06, 5, 0)], (-2.85, 28.85, -1.04, 30.91))
        self.assertEqual(b"NUM1", data[:4])
        rows, cols, south, west, names, records = struct.unpack(">iiiiii", data[4:28])
        self.assertEqual((1, 1, -2850000, 28850000), (names, records, south, west))
        self.assertEqual(28 + 4 * (rows * cols + 1) + 6 + 1 + 16 + 2 + 1, len(data))


if __name__ == "__main__":
    unittest.main()
