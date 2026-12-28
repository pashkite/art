#!/usr/bin/env python3
"""Fresh CI emulator only: real touch -> pixels -> undo -> restart -> redo."""
import re
import sys
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.pashkite.artium"
COMPONENT = PACKAGE + "/.VectorCanvasLabActivity"


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, stderr=subprocess.STDOUT, timeout=45)


def state():
    adb("shell", "uiautomator", "dump", "/sdcard/artium-vector-lab.xml")
    root = ET.fromstring(adb("exec-out", "cat", "/sdcard/artium-vector-lab.xml"))
    return {n.attrib.get("content-desc"): n.attrib for n in root.iter("node")}


def wait(label, coordinate=None):
    deadline = time.monotonic() + 60
    last = ""
    while time.monotonic() < deadline:
        try:
            nodes = state()
            last = nodes.get("vector_lab_status", {}).get("text", "")
            if "실패:" in last:
                raise RuntimeError(last)
            if label in last and (coordinate is None or coordinate in last):
                match = re.search(r"pixels (\d+) · SHA ([a-f0-9]{64})", last)
                if match:
                    print(last, flush=True)
                    return nodes, (int(match[1]), match[2])
        except (subprocess.CalledProcessError, ET.ParseError):
            pass
        time.sleep(1)
    raise RuntimeError(f"Waiting for {label!r}: {last!r}")


def center(node):
    x0, y0, x1, y1 = map(int, re.findall(r"\d+", node["bounds"]))
    assert x1 > x0 and y1 > y0
    return (x0+x1)//2, (y0+y1)//2


def tap(nodes, key):
    x, y = center(nodes[key])
    adb("shell", "input", "tap", str(x), str(y))


def launch():
    print(adb("shell", "am", "start", "-W", "-n", COMPONENT))
    return wait("준비 완료")


def main(apk):
    print(adb("install", "-r", apk))
    adb("shell", "am", "force-stop", PACKAGE)
    nodes, baseline = launch()
    assert baseline[0] == 0, baseline  # fresh CI environment, never clear user data
    cx, cy = center(nodes["vector_lab_surface"])
    adb("shell", "input", "swipe", str(cx-45), str(cy-30), str(cx+45), str(cy+30), "300")
    nodes, drawn = wait("획 저장 완료")
    print(f"vector initial={baseline}; after actual touch={drawn}", flush=True)
    assert drawn[0] > 0 and drawn != baseline, (baseline, drawn)
    tap(nodes, "vector_lab_pan")
    nodes, blank = wait("이동 완료", "X 512 / Y 0")
    assert blank == baseline
    # Actual non-zero document origin: the stroke must appear in the panned viewport,
    # not in the initial viewport or at the View's position in its parent.
    cx, cy = center(nodes["vector_lab_surface"])
    adb("shell", "input", "swipe", str(cx-30), str(cy-40), str(cx+30), str(cy+40), "300")
    nodes, panned_ink = wait("획 저장 완료", "X 512 / Y 0")
    assert panned_ink[0] > 0 and panned_ink != baseline
    tap(nodes, "vector_lab_undo")
    nodes, panned_undone = wait("취소 완료", "X 512 / Y 0")
    assert panned_undone == baseline
    tap(nodes, "vector_lab_origin")
    nodes, returned = wait("이동 완료", "X 0 / Y 0")
    assert returned == drawn
    tap(nodes, "vector_lab_undo")
    nodes, undone = wait("취소 완료")
    assert undone == baseline
    adb("shell", "am", "force-stop", PACKAGE)
    nodes, reopened = launch()
    assert reopened == baseline
    tap(nodes, "vector_lab_redo")
    nodes, redone = wait("다시 완료")
    assert redone == drawn
    adb("shell", "am", "force-stop", PACKAGE)
    nodes, restored = launch()
    assert restored == drawn
    print(f"40K vector lab touch/zoomless pan/undo/restart/redo/restart: {drawn}")
    adb("shell", "am", "force-stop", PACKAGE)


if __name__ == "__main__":
    main(sys.argv[1])
