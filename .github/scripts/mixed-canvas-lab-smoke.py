#!/usr/bin/env python3
"""Fresh CI emulator only: real raster/vector touch -> pixels -> pan -> restart."""
import re
import sys
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.pashkite.artium"
COMPONENT = PACKAGE + "/.MixedCanvasLabActivity"


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, stderr=subprocess.STDOUT, timeout=45)


def state():
    adb("shell", "uiautomator", "dump", "/sdcard/artium-mixed-lab.xml")
    root = ET.fromstring(adb("exec-out", "cat", "/sdcard/artium-mixed-lab.xml"))
    return {n.attrib.get("content-desc"): n.attrib for n in root.iter("node")}


def wait(label, coordinate=None, saved=None):
    deadline = time.monotonic() + 60
    last = ""
    while time.monotonic() < deadline:
        try:
            nodes = state()
            last = nodes.get("mixed_lab_status", {}).get("text", "")
            if "실패:" in last:
                raise RuntimeError(last)
            if label in last and (coordinate is None or coordinate in last) and (saved is None or f"saved {saved} ·" in last):
                match = re.search(r"pixels (\d+) · SHA ([a-f0-9]{64}) · blue (\d+) · ink (\d+)", last)
                if match:
                    print(last, flush=True)
                    return nodes, (int(match[1]), match[2], int(match[3]), int(match[4]))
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


def select_mode(nodes, key, expected):
    # Input may land before the previous layout has settled. Verify the public
    # selected-mode label via accessibility and retry a missed tap, not a save.
    for _ in range(3):
        tap(nodes, key)
        for _ in range(3):
            nodes = state()
            mode = nodes.get("mixed_lab_mode", {}).get("text", "")
            if mode == expected:
                print("selected mode=" + mode, flush=True)
                return nodes
            time.sleep(0.5)
    raise RuntimeError("Mode selection did not reach " + expected + ": " + repr(mode))


def launch(optimized=False):
    args = ["shell", "am", "start", "-W", "-n", COMPONENT]
    if optimized:
        args += ["--ez", "optimized", "true"]
    print(adb(*args))
    return wait("준비 완료")


def main(apk, optimized=False):
    print(adb("install", "-r", apk))
    adb("shell", "am", "force-stop", PACKAGE)
    nodes, baseline = launch(optimized)
    assert baseline[0] == 0, baseline  # fresh CI environment, never clear user data
    cx, cy = center(nodes["mixed_lab_surface"])
    adb("shell", "input", "swipe", str(cx-80), str(cy-40), str(cx-15), str(cy-40), "300")
    nodes, painted = wait("획 저장 완료")
    assert painted[0] > 0 and painted[2] > 0 and painted[3] == 0, painted
    nodes = select_mode(nodes, "mixed_lab_vector", "선화 모드")
    cx, cy = center(nodes["mixed_lab_surface"])
    adb("shell", "input", "swipe", str(cx+10), str(cy+20), str(cx+80), str(cy+50), "300")
    nodes, mixed = wait("획 저장 완료")
    assert mixed[0] > painted[0] and mixed[2] == painted[2] and mixed[3] > 0, (painted, mixed)
    # Start two further strokes with minimal inter-command delay. Each
    # accepted stroke must be committed even if intermediate frames coalesce.
    cx, cy = center(nodes["mixed_lab_surface"])
    adb("shell", f"input swipe {cx-80} {cy+65} {cx-25} {cy+65} 60; input swipe {cx+20} {cy-65} {cx+75} {cy-65} 60")
    nodes, queued = wait("획 저장 완료", saved=4)
    assert queued[0] > mixed[0] and queued[2] == mixed[2] and queued[3] > mixed[3], (mixed, queued)
    mixed = queued
    tap(nodes, "mixed_lab_pan")
    nodes, blank = wait("이동 완료", "X 512 / Y 0")
    assert blank == baseline
    assert nodes.get("mixed_lab_mode", {}).get("text") == "선화 모드"
    cx, cy = center(nodes["mixed_lab_surface"])
    adb("shell", "input", "swipe", str(cx-30), str(cy-40), str(cx+30), str(cy+40), "300")
    nodes, far = wait("획 저장 완료", "X 512 / Y 0")
    assert far[0] > 0 and far[2] == 0 and far[3] > 0, far
    tap(nodes, "mixed_lab_origin")
    nodes, returned = wait("이동 완료", "X 0 / Y 0")
    assert returned == mixed
    if optimized:
        # Only this fresh CI emulator: exit via Activity so the owner can
        # publish its optional derived snapshot. Wait for successful close.
        adb("shell", "input", "keyevent", "KEYCODE_BACK")
        deadline = time.monotonic() + 60
        while time.monotonic() < deadline:
            log = adb("logcat", "-d", "-s", "ArtiumMixedLab:I")
            if "optimized lab healthy close" in log:
                adb("shell", "run-as", PACKAGE, "ls", "-l", "files/bound-optimized-canvas.mixlab/vector.vtc")
                break
            time.sleep(1)
        else:
            raise RuntimeError("Optimized lab did not close cleanly")
    adb("shell", "am", "force-stop", PACKAGE)
    nodes, reopened = launch(optimized)
    if optimized:
        status = nodes["mixed_lab_status"]["text"]
        match = re.search(r"restored (\d+)", status)
        assert match and int(match.group(1)) > 0, status
    assert reopened == mixed
    tap(nodes, "mixed_lab_pan")
    nodes, restored = wait("이동 완료", "X 512 / Y 0")
    assert restored == far
    marker = "40K optimized mixed lab actual touch, cached reopen pixelIdentical=true" if optimized else "40K mixed lab raster/vector actual touch, queued strokes, pan and reopen pixelIdentical=true"
    print(f"{marker}: {mixed}")
    adb("shell", "am", "force-stop", PACKAGE)


if __name__ == "__main__":
    main(sys.argv[1], optimized="--optimized" in sys.argv[2:])
