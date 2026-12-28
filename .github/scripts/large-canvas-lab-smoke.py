#!/usr/bin/env python3
"""Debug-only device smoke: create a 40K journal, draw via real touch input,
and restart to verify persistent journal length. Native core tests verify pixel
equivalence separately. This script runs on a fresh CI emulator, never user data."""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.pashkite.artium"
COMPONENT = PACKAGE + "/.LargeCanvasLabActivity"


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, stderr=subprocess.STDOUT, timeout=45)


def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/artium-lab-window.xml")
    xml = adb("exec-out", "cat", "/sdcard/artium-lab-window.xml")
    return ET.fromstring(xml).iter("node")


def state():
    result = {}
    for node in nodes():
        desc = node.attrib.get("content-desc")
        if desc in {"large_canvas_lab_status", "large_canvas_lab_surface", "lab_undo", "lab_redo"}:
            result[desc] = node.attrib
    return result


def wait_for(label, timeout=60):
    deadline = time.monotonic() + timeout
    last = ""
    while time.monotonic() < deadline:
        try:
            current = state()
            last = current.get("large_canvas_lab_status", {}).get("text", "")
            if "실패:" in last:
                raise RuntimeError(last)
            if label in last:
                return current, last
        except (subprocess.CalledProcessError, ET.ParseError):
            pass
        time.sleep(1)
    raise RuntimeError(f"Timed out waiting for {label!r}; last status {last!r}")


def storage(status):
    return int(re.search(r"저장 (\d+) bytes", status).group(1))


def bounds(node):
    x0, y0, x1, y1 = [int(x) for x in re.findall(r"\d+", node["bounds"])]
    assert x1 > x0 and y1 > y0
    return x0, y0, x1, y1


def launch():
    output = adb("shell", "am", "start", "-W", "-n", COMPONENT)
    if "Error" in output:
        raise RuntimeError(output)
    return wait_for("준비 완료")


def main(apk):
    print(adb("install", "-r", apk))
    adb("shell", "am", "force-stop", PACKAGE)
    before, status = launch()
    initial = storage(status)
    x0,y0,x1,y1 = bounds(before["large_canvas_lab_surface"])
    cx=(x0+x1)//2; cy=(y0+y1)//2
    adb("shell","input","swipe",str(cx-45),str(cy-30),str(cx+45),str(cy+30),"250")
    after, status = wait_for("획 저장 완료")
    saved = storage(status)
    assert saved > initial, (initial,saved,status)
    adb("shell","am","force-stop",PACKAGE)
    reopened,status=launch()
    assert storage(status)==saved, (saved,status)
    print(f"40K debug lab: touch stroke committed {initial} -> {saved} bytes; reopened same journal.")
    adb("shell","am","force-stop",PACKAGE)


if __name__=="__main__":
    main(sys.argv[1])
