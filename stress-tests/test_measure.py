import unittest
from measure import check, SCENARIOS


def data():
    start = {"name": "coldStart", "metrics": {
        "timeToInitialDisplayMs": {"runs": [280] * 10},
        "timeToFullDisplayMs": {"runs": [320] * 10}}}
    return [start] + [
        {"name": name, "sampledMetrics": {"frameDurationCpuMs": {
            "runs": [[4.0] * 20 for _ in range(10)]}}}
        for name in SCENARIOS[1:]
    ]


class PerformanceGate(unittest.TestCase):
    def test_complete_data(self):
        self.assertEqual(check(data())["wordsFling"]["frames"], 200)

    def test_missing_or_bad(self):
        self.assertRaises(ValueError, check, data()[1:])
        for value in (-1, float('nan'), float('inf'), 350, 351):
            rows = data()
            rows[0]["metrics"]["timeToInitialDisplayMs"]["runs"][-1] = value
            self.assertRaises(ValueError, check, rows)

    def test_requires_interactive_first_frame(self):
        for samples in ([], [320] * 9, [270] * 10, [320] * 9 + [350]):
            rows = data()
            rows[0]["metrics"]["timeToFullDisplayMs"]["runs"] = samples
            self.assertRaises(ValueError, check, rows)

    def test_one_frozen_frame_is_enough(self):
        rows = data()
        rows[1]["sampledMetrics"]["frameDurationCpuMs"]["runs"][0][0] = 700
        self.assertRaises(ValueError, check, rows)

    def test_strict_frame_percentiles(self):
        for count, value in [(11, 6.5), (3, 8.33)]:
            rows = data()
            durations = rows[-1]["sampledMetrics"]["frameDurationCpuMs"]["runs"][-1]
            durations[:count] = [value] * count
            self.assertRaises(ValueError, check, rows)


if __name__ == "__main__":
    unittest.main()
