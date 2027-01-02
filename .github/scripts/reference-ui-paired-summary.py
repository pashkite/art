#!/usr/bin/env python3
"""Report all arms, not only favorable cycles; fail on missing observations."""
import pathlib
import re
import statistics
import sys


def extract(directory):
    text = (directory / "reference-ui-result.txt").read_text(encoding="utf-8")
    # Each measured launch is followed by its cycle-specific UI markers.
    # The separate rapid-navigation launch must not become a fourth metric.
    launches = list(re.finditer(r"^cycle=(\d+) launch=[^\n]*", text, re.M))
    starts = []
    for launch in launches:
        remainder = text[launch.end():]
        boundary = re.search(r"^(?:cycle=|rapid_navigation_launch=)", remainder, re.M)
        block = remainder[:boundary.start()] if boundary else remainder
        values = re.findall(r"^TotalTime:[ \t]*(\d+)[ \t]*$", block, re.M)
        if int(launch[1]) != len(starts) + 1 or len(values) != 1:
            raise ValueError(f"{directory.name}: invalid numbered startup observation")
        starts.append(int(values[0]))
    rows = re.findall(
        r"^cycle=(\d+) unique_visible=(\d+) opened=(\d+) elapsed_s=([\d.]+).*?"
        r"Total frames rendered:\s*(\d+); Janky frames:\s*(\d+).*?"
        r"50th percentile:\s*(\d+)ms;.*?95th percentile:\s*(\d+)ms",
        text, re.M,
    )
    if len(starts) != 3 or len(rows) != 3 or not all(starts):
        raise ValueError(f"{directory.name}: missing complete startup/grid metrics")
    result = []
    for i, (row, startup) in enumerate(zip(rows, starts), 1):
        cycle, visible, opened, elapsed, frames, jank, p50, p95 = row
        if int(cycle) != i or int(visible) <= 8 or int(opened) != 4 or int(frames) < 1:
            raise ValueError(f"{directory.name}: incomplete actual UI cycle {row}")
        result.append((startup, int(visible), int(opened), float(elapsed), int(frames),
                       int(jank), int(p50), int(p95)))
    if "24 scrolls, 12 detail open/close cycles verified" not in text:
        raise ValueError(f"{directory.name}: missing success marker")
    return result


def main(root):
    arms = {arm: extract(root / arm) for arm in ("A1", "B1", "B2", "A2")}
    print("arm cycle startup_ms seen details elapsed_s frames jank frame_p50_ms frame_p95_ms")
    for arm, rows in arms.items():
        for cycle, row in enumerate(rows, 1):
            print(arm, cycle, *row)
    for kind in ("A", "B"):
        rows = arms[kind + "1"] + arms[kind + "2"]
        print(kind, "median startup_ms", statistics.median(r[0] for r in rows),
              "median grid_elapsed_s", statistics.median(r[3] for r in rows),
              "median cycle_frame_p95_ms", statistics.median(r[7] for r in rows))
    print("Emulator diagnostics only; per-cycle medians are not pooled frame percentiles or physical pen latency.")


if __name__ == "__main__":
    main(pathlib.Path(sys.argv[1]))
