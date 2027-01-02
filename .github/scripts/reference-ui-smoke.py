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
REFERENCES = json.loads(pathlib.Path(
    "core/content/src/main/assets/references/images.json").read_text(encoding="utf-8"))
TITLES = {r["title"] for r in REFERENCES}
HOME_CROQUIS = {
    f'{r["title"]}, {r.get("author", "")}'
    for r in REFERENCES if "croquis" in r.get("uses", []) and not r.get("adultNudity", False)
}
CROQUIS_TITLES = {r["title"] for r in REFERENCES if "croquis" in r.get("uses", [])}
COPY_TITLES = {r["title"] for r in REFERENCES if "copy" in r.get("uses", [])}
COPY_DESCRIPTIONS = {f'{r["title"]}, {r.get("author", "")}' for r in REFERENCES if "copy" in r.get("uses", [])}
COURSES = json.loads(pathlib.Path("core/content/src/main/assets/courses/courses.json").read_text(encoding="utf-8"))
COURSE_TITLES = {c["title"] for c in COURSES}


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
    last = []
    while time.monotonic() < deadline:
        try:
            ns = nodes()
            last = ns
            result = predicate(ns)
            if result:
                return result
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired, ET.ParseError):
            pass
        time.sleep(.25)
    print(f"timeout={name} cards={cards(last)} scrollable={[(n.get('class'),n.get('bounds')) for n in last if n.get('scrollable')=='true']} labels={[(n.get('text'),n.get('content-desc'),n.get('bounds')) for n in last if any(labels(n))][:35]}",flush=True)
    raise RuntimeError(f"Expected reference UI not reached: {name}")


def tap_bound(b):
    x0,y0,x1,y1 = b
    adb("shell","input","tap",str((x0+x1)//2),str((y0+y1)//2))


def tap_label(name):
    matches = wait(lambda ns: match(ns,name),name)
    clickable = [n for n in matches if n.get("clickable") == "true"]
    tap_bound(bounds((clickable or matches)[-1]))


def home_cover(ns):
    if not match(ns, "워밍업"):
        return False
    for n in ns:
        if n.get("content-desc") in HOME_CROQUIS and n.get("enabled") == "true":
            try:
                bounds(n)
                return True
            except ValueError:
                continue
    return False


def visible_label(ns, choices, field):
    for n in ns:
        if n.get(field) in choices and n.get("enabled") == "true":
            try:
                bounds(n)
                return True
            except ValueError:
                continue
    return False


def open_grid():
    tap_label("자료")
    wait(lambda ns: match(ns,"큐레이션 자료실") and cards(ns), "bundled image grid")
    return wait(grid_state,"scrollable image grid with accessibility titles")


def grid_state(ns):
    if match(ns, "레퍼런스 보드에 고정"):
        return None
    cs = cards(ns)
    if not cs:
        return None
    # Pick the actual vertical scroll container, not a union of image
    # bounds (which can be clipped, separated by gutters or overlap a chip row).
    choices = []
    for n in ns:
        if n.get("scrollable") != "true":
            continue
        try:
            x0,y0,x1,y1 = bounds(n)
        except ValueError:
            continue
        contains = sum(x0 <= (b[0]+b[2])//2 <= x1 and y0 <= (b[1]+b[3])//2 <= y1 for _,b in cs)
        if contains and y1-y0>=100:
            choices.append((contains,(x1-x0)*(y1-y0),(x0,y0,x1,y1)))
    return (cs,max(choices)[2]) if choices else None


def scroll_grid(state, direction=1):
    cs,(left,top,right,bottom) = state
    # Start inside a visible card column, not on the center gutter.
    card = max((b for _,b in cs), key=lambda b:(b[2]-b[0])*(b[3]-b[1]))
    x = max(left+2,min(right-2,(card[0]+card[2])//2))
    y0,y1 = top+(bottom-top)*4//5,top+(bottom-top)//5
    if direction < 0:
        y0,y1 = y1,y0
    print(f"swipe   grid={(left,top,right,bottom)} visible={len(cs)} coordinates={(x,y0,x,y1)}",flush=True)
    adb("shell","input","swipe",str(x),str(y0),str(x),str(y1),"450")


def advance_grid(state, seen):
    # A slow/missed gesture gets a bounded retry. Never count a swipe unless
    # the resulting viewport includes an actual previously unseen image.
    for attempt in range(3):
        scroll_grid(state)
        try:
            return wait(lambda ns: g if (g:=grid_state(ns)) and {t for t,_ in g[0]}-seen else None,
                        "new visible cards",seconds=12)
        except RuntimeError:
            if attempt==2:
                raise
            state = wait(grid_state,"grid before retry")
    raise AssertionError("unreachable")


def run(apk):
    assert adb("shell","getprop","ro.kernel.qemu").strip()=="1", "Disposable emulator required"
    adb("install","-r",apk)
    adb("logcat","-c")
    report=[]
    for cycle in range(3):
        adb("shell","am","force-stop",PACKAGE)
        launch=adb("shell","am","start","-W","-n",PACKAGE+"/.MainActivity")
        print(f"cycle={cycle+1} launch={launch.strip()}",flush=True)
        wait(lambda ns: match(ns,"자료"),"home navigation")
        # On the tablet, verify the asynchronously loaded, non-nude warmup cover
        # actually appears, not merely the temporary brush-icon fallback.
        cover_started = time.monotonic()
        wait(home_cover, "actual home croquis reference")
        print(f"cycle={cycle+1} home_cover_ready_s={time.monotonic()-cover_started:.2f}",flush=True)
        startup=adb("shell","dumpsys","gfxinfo",PACKAGE,"framestats")
        pathlib.Path(f"reference-ui-frames-startup-{cycle+1}.txt").write_text(startup,encoding="utf-8")
        adb("shell","dumpsys","gfxinfo",PACKAGE,"reset")
        started=time.monotonic()
        state=open_grid()
        cs=state[0]
        seen={title for title,_ in cs}
        print(f"cycle={cycle+1} start visible={len(cs)} grid={state[1]}",flush=True)
        opened=0
        for step in range(8):
            state=advance_grid(state,seen)
            cs=state[0]
            seen.update(t for t,_ in cs)
            print(f"cycle={cycle+1} step={step+1} unique_visible={len(seen)}",flush=True)
            if step in (1,3,5,7):
                title,b=cs[len(cs)//2]
                tap_bound(b)
                wait(lambda ns: match(ns,"닫기") and match(ns,"레퍼런스 보드에 고정") and match(ns,title),"selected reference detail")
                # Mirrors the DPAD key family from one intermittent ANR.
                adb("shell","input","keyevent","21","22")
                tap_label("닫기")
                state=wait(grid_state,"detail closed")
                cs=state[0]
                opened+=1
                print(f"cycle={cycle+1} detail_closed={opened}",flush=True)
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
    # Separate cold navigation, without waiting for the Home cover. This
    # exercises entry while the shared manifest may still be loading.
    adb("shell","am","force-stop",PACKAGE)
    print("rapid_navigation_launch="+adb("shell","am","start","-W","-n",PACKAGE+"/.MainActivity").strip(),flush=True)
    state = open_grid()
    assert state[0], "Rapid navigation must display actual bundled pictures"
    print(f"Rapid cold navigation: {len(state[0])} actual visible reference cards verified.",flush=True)
    # Untimed, link-only and offline preview paths only; never open an external URL.
    tap_label("외부 강좌")
    wait(lambda ns: match(ns, f"{len(COURSES)}개 강좌 · 원본 링크만 모음(내용은 앱에 넣지 않음) · 인터넷 필요")
         and visible_label(ns, COURSE_TITLES, "text"), "actual course metadata")
    tap_label("연습")
    wait(lambda ns: match(ns, "이런 자료가 나옵니다")
         and visible_label(ns, CROQUIS_TITLES, "content-desc"), "croquis preview image")
    tap_label("모작")
    wait(lambda ns: visible_label(ns, COPY_TITLES, "content-desc")
         and visible_label(ns, COPY_DESCRIPTIONS, "content-desc"), "copy thumbnail and full reference")
    print("Untimed UI: actual course list, croquis preview and copy reference verified.",flush=True)


if __name__=="__main__":
    run(sys.argv[1])
