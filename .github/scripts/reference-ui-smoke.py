#!/usr/bin/env python3
"""Targeted offline reference-grid stress on a fresh CI release tablet only.

The fixed-seed release smoke stays unchanged in a separate job. Frame metrics
are diagnostic (emulator only); no physical pen or input-latency claim.
"""
import json
import pathlib
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.pashkite.artium"
XML = "/sdcard/artium-reference-ui.xml"
TITLES = {r["title"] for r in json.loads(pathlib.Path(
    "core/content/src/main/assets/references/images.json").read_text(encoding="utf-8"))}


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, stderr=subprocess.STDOUT, timeout=30)


def nodes():
    # Remove only this test's temporary accessibility dump, never app data.
    adb("shell", "rm", "-f", XML)
    adb("shell", "uiautomator", "dump", XML)
    root = ET.fromstring(adb("exec-out", "cat", XML))
    return [n.attrib for n in root.iter("node") if n.get("package") == PACKAGE]


def bounds(n):
    x0, y0, x1, y1 = map(int, re.findall(r"\d+", n["bounds"]))
    if x1 <= x0 or y1 <= y0:
        raise ValueError("Invisible node")
    return x0, y0, x1, y1


def labels(n):
    return (n.get("text", ""), n.get("content-desc", ""))


def match(nodes_, name):
    return [n for n in nodes_ if name in labels(n) and n.get("enabled") == "true"]


def cards(nodes_):
    # The app embeds a title + author in the accessibility description of
    # each picture and title text in its clickable parent.
    found = []
    for n in nodes_:
        desc = n.get("content-desc", "")
        if (desc in TITLES or desc.rsplit(" — ", 1)[0] in TITLES) and n.get("enabled") == "true":
            try:
                b = bounds(n)
            except ValueError:
                continue
            found.append((desc, b))
    return sorted(set(found), key=lambda c: (c[1][1], c[1][0]))


def wait(predicate, name, seconds=40):
    deadline = time.monotonic()+seconds
    while time.monotonic() < deadline:
        try:
            ns = nodes()
            result = predicate(ns)
            if result:
                return result
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired, ET.ParseError):
            pass
        time.sleep(.25)
    raise RuntimeError(f"Expected reference UI not reached: {name}")


def tap_bound(b):
    x0,y0,x1,y1 = b
    adb("shell","input","tap",str((x0+x1)//2),str((y0+y1)//2))


def tap_label(name):
    matches = wait(lambda ns: match(ns,name),name)
    clickable = [n for n in matches if n.get("clickable") == "true"]
    tap_bound(bounds((clickable or matches)[-1]))


def open_grid():
    tap_label("자료")
    wait(lambda ns: match(ns,"큐레이션 자료실") and cards(ns), "bundled image grid")
    return wait(cards,"image accessibility titles")


def scroll_grid(cs):
    # Gesture inside an observed card column, far from system navigation.
    left = min(b[0] for _,b in cs)
    right = max(b[2] for _,b in cs)
    top = min(b[1] for _,b in cs)
    bottom = max(b[3] for _,b in cs)
    if bottom-top < 100:
        raise RuntimeError("Reference grid does not have a usable scroll region")
    x = (left+right)//2
    adb("shell","input","swipe",str(x),str(top+(bottom-top)*4//5),
        str(x),str(top+(bottom-top)//5),"180")


def run(apk):
    assert adb("shell","getprop","ro.kernel.qemu").strip()=="1", "Disposable emulator required"
    adb("install","-r",apk)
    adb("logcat","-c")
    report=[]
    for cycle in range(3):
        adb("shell","am","force-stop",PACKAGE)
        adb("shell","am","start","-W","-n",PACKAGE+"/.MainActivity")
        wait(lambda ns: match(ns,"자료"),"home navigation")
        adb("shell","dumpsys","gfxinfo",PACKAGE,"reset")
        started=time.monotonic()
        cs=open_grid()
        seen={title for title,_ in cs}
        opened=0
        for step in range(8):
            scroll_grid(cs)
            old={title for title,_ in cs}
            cs=wait(lambda ns: cards(ns) if {t for t,_ in cards(ns)}-old else None,"new visible cards")
            seen.update(t for t,_ in cs)
            if step in (1,3,5,7):
                title,b=cs[len(cs)//2]
                tap_bound(b)
                wait(lambda ns: match(ns,"닫기") and match(ns,"레퍼런스 보드에 고정") and match(ns,title),"selected reference detail")
                # Mirrors the DPAD key family from one intermittent ANR.
                adb("shell","input","keyevent","21","22")
                tap_label("닫기")
                cs=wait(lambda ns: cards(ns) if not match(ns,"레퍼런스 보드에 고정") else None,"detail closed")
                opened+=1
        assert opened==4 and len(seen)>8,(opened,len(seen))
        frame=adb("shell","dumpsys","gfxinfo",PACKAGE,"framestats")
        if not re.search(r"Total frames rendered:\s*[1-9]\d*",frame):
            raise RuntimeError("No actual rendered frame measurements")
        pathlib.Path(f"reference-ui-frames-{cycle+1}.txt").write_text(frame,encoding="utf-8")
        metrics=[l.strip() for l in frame.splitlines() if re.search(r"Total frames rendered:|Janky frames:|percentile:",l)]
        print(f"cycle={cycle+1} unique_visible={len(seen)} opened={opened} elapsed_s={time.monotonic()-started:.2f} {'; '.join(metrics[:10])}",flush=True)
        report.append((len(seen),opened))
    assert len(report)==3
    print("Reference UI: 3 cold processes, 24 scrolls, 12 detail open/close cycles verified.",flush=True)


if __name__=="__main__":
    run(sys.argv[1])
