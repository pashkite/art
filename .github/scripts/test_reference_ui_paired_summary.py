#!/usr/bin/env python3
"""Regression for paired reference diagnostics; no emulator required."""
import importlib.util
import pathlib
import tempfile
import unittest

spec = importlib.util.spec_from_file_location(
    "paired_summary", pathlib.Path(__file__).with_name("reference-ui-paired-summary.py"))
summary = importlib.util.module_from_spec(spec)
spec.loader.exec_module(summary)


def fixture(rapid=True):
    rows = [
        f"cycle={i} launch=Starting: Intent\nStatus: ok\nTotalTime: {100*i}\nWaitTime: {100*i+1}\n"
        f"cycle={i} start visible=14\n"
        f"cycle={i} unique_visible=70 opened=4 elapsed_s=12.50 Total frames rendered: 80; "
        "Janky frames: 70 (87.5%); 50th percentile: 10ms; 95th percentile: 40ms\n"
        for i in (1, 2, 3)
    ]
    text = "".join(rows) + "Reference UI: 3 cold processes, 24 scrolls, 12 detail open/close cycles verified.\n"
    if rapid:
        text += "rapid_navigation_launch=Starting: Intent\nStatus: ok\nTotalTime: 9999\nWaitTime: 10000\n"
        text += "Rapid cold navigation: 14 actual visible reference cards verified.\n"
    return text


class PairedSummaryTest(unittest.TestCase):
    def extract(self, text):
        with tempfile.TemporaryDirectory() as directory:
            path = pathlib.Path(directory)
            (path / "reference-ui-result.txt").write_text(text, encoding="utf-8")
            return summary.extract(path)

    def test_three_cycles_legacy(self):
        self.assertEqual([100, 200, 300], [row[0] for row in self.extract(fixture(False))])

    def test_excludes_fourth_launch(self):
        self.assertEqual([100, 200, 300], [row[0] for row in self.extract(fixture())])

    def test_missing_start_is_not_filled_by_rapid(self):
        with self.assertRaises(ValueError):
            self.extract(fixture().replace("TotalTime: 200\n", ""))

    def test_duplicate_start_rejected(self):
        with self.assertRaises(ValueError):
            self.extract(fixture().replace("TotalTime: 200\n", "TotalTime: 200\nTotalTime: 201\n"))

    def test_duplicate_cycle_rejected(self):
        with self.assertRaises(ValueError):
            self.extract(fixture().replace("cycle=2 launch=", "cycle=1 launch="))

    def test_missing_details_rejected(self):
        with self.assertRaises(ValueError):
            self.extract(fixture().replace("opened=4", "opened=3", 1))

    def test_missing_success_marker_rejected(self):
        with self.assertRaises(ValueError):
            self.extract(fixture().replace("24 scrolls, 12 detail open/close cycles verified", "incomplete"))


if __name__ == "__main__":
    unittest.main()
