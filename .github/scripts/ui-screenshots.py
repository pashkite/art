#!/usr/bin/env python3
"""Walks the main Artium screens on a booted emulator and saves a screenshot of each.

Finds buttons by their visible text or accessibility description (uiautomator dump), so it does not
depend on screen coordinates. Usage: python3 ui-screenshots.py <apk> <out_dir>
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.pashkite.artium"


def adb(*args, check=True):
    return subprocess.run(["adb", *args], check=check, capture_output=True, text=True).stdout


def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
    xml = adb("shell", "cat", "/sdcard/ui.xml", check=False)
    try:
        return ET.fromstring(xml[xml.find("<"):])
    except ET.ParseError:
        return None


def find(label, exact=False, prefer_bottom=False):
    """Centre of the first node whose text or content-desc matches; with prefer_bottom, the lowest one
    (the bottom navigation bar on phones, where a screen may also show the same word higher up)."""
    root = dump()
    if root is None:
        return None
    best = None
    for node in root.iter("node"):
        for key in ("text", "content-desc"):
            v = node.get(key) or ""
            if (v == label) if exact else (label in v):
                m = re.findall(r"\d+", node.get("bounds", ""))
                if len(m) == 4:
                    x1, y1, x2, y2 = map(int, m)
                    pos = ((x1 + x2) // 2, (y1 + y2) // 2)
                    if not prefer_bottom:
                        return pos
                    if best is None or pos[1] > best[1]:
                        best = pos
    return best


def visible_texts():
    """Texts on screen, for the log when a step cannot find its label."""
    root = dump()
    if root is None:
        return []
    return [n.get("text") for n in root.iter("node") if n.get("text")][:40]


def tap(label, exact=False, wait=2.0, prefer_bottom=False):
    pos = find(label, exact, prefer_bottom)
    if pos is None:
        print(f"  (not found: {label})")
        return False
    adb("shell", "input", "tap", str(pos[0]), str(pos[1]))
    time.sleep(wait)
    return True


def dismiss_system_tips():
    """Closes one-time system tips (e.g. the tablet taskbar tutorial) that can cover the app."""
    # "Wait" answers a "System UI isn't responding" dialog that a slow emulator boot can raise.
    for label in ("Wait", "Done", "Got it", "OK"):
        if find(label, exact=True):
            tap(label, exact=True, wait=1.0)


def size():
    m = re.search(r"(\d+)x(\d+)", adb("shell", "wm", "size"))
    return (int(m.group(1)), int(m.group(2))) if m else (1080, 2400)


def scroll_up():
    """Scrolls content up from the middle of the screen (never from the bottom edge, which opens the taskbar)."""
    w, h = size()
    adb("shell", "input", "swipe", str(w // 2), str(int(h * 0.7)), str(w // 2), str(int(h * 0.35)), "400")
    time.sleep(1.5)


def scroll_down():
    """Scrolls content back towards the top (swipe down from mid-screen)."""
    w, h = size()
    adb("shell", "input", "swipe", str(w // 2), str(int(h * 0.35)), str(w // 2), str(int(h * 0.7)), "300")
    time.sleep(1.0)


def tap_scrolling(label, tries=6, wait=2.5):
    """Finds [label] by scrolling the list from the top, then taps it."""
    for _ in range(4):
        scroll_down()
    for _ in range(tries):
        if find(label, exact=True):
            return tap(label, exact=True, wait=wait)
        scroll_up()
    print(f"  (not found after scrolling: {label})")
    return False


def shot(out_dir, name):
    path = os.path.join(out_dir, f"{name}.png")
    with open(path, "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], check=True, capture_output=True).stdout)
    print(f"saved {path}")


def main():
    apk, out_dir = sys.argv[1], sys.argv[2]
    os.makedirs(out_dir, exist_ok=True)
    # Galaxy-class display (S26 Ultra / Tab S9 Ultra) on the emulator, when the workflow asks for it.
    if os.environ.get("DISPLAY_SIZE"):
        adb("shell", "wm", "size", os.environ["DISPLAY_SIZE"], check=False)
    if os.environ.get("DISPLAY_DENSITY"):
        adb("shell", "wm", "density", os.environ["DISPLAY_DENSITY"], check=False)
    time.sleep(2)
    adb("install", "-r", "-g", apk)
    adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity")
    time.sleep(6)
    shot(out_dir, "01_first_launch")
    # Get past any first-run screens by pressing the usual forward buttons, recording each.
    dismiss_system_tips()
    for i in range(6):
        moved = False
        for label in ("시작하기", "다음", "건너뛰기", "나중에", "확인", "완료"):
            if tap(label, exact=True):
                shot(out_dir, f"02_first_run_{i}_{label}")
                moved = True
                break
        if not moved:
            break
    for i, tab in enumerate(("홈", "학습", "연습", "자료", "기록")):
        dismiss_system_tips()
        if tap(tab, exact=True, wait=3):
            shot(out_dir, f"1{i}_tab_{tab}")
            if tab == "학습":
                scroll_up()
                shot(out_dir, f"1{i}_tab_{tab}_scrolled")
    tap("홈", exact=True, wait=2)  # the settings button sits in the home tab's top bar
    if tap("설정", wait=3):
        shot(out_dir, "20_settings")
        scroll_up()
        shot(out_dir, "21_settings_scrolled")
        adb("shell", "input", "keyevent", "4")
        time.sleep(2)
    if tap("드로잉 스튜디오", wait=4):
        shot(out_dir, "30_studio")
        if tap("새 작품", wait=3) or tap("새 캔버스", wait=3):
            shot(out_dir, "31_studio_new")
            for label in ("만들기", "시작", "확인", "생성"):
                if tap(label, exact=True, wait=4):
                    break
            shot(out_dir, "32_studio_canvas")
            w, h = size()
            adb("shell", "input", "swipe", str(int(w * 0.3)), str(int(h * 0.45)), str(int(w * 0.7)), str(int(h * 0.55)), "300")
            time.sleep(1)
            shot(out_dir, "33_studio_after_stroke")
            # Studio phase 1: the single top bar's "더보기" sheet, and the tablet panel collapse toggles.
            if tap("더보기", exact=True, wait=2):
                shot(out_dir, "34_studio_more_sheet")
                adb("shell", "input", "keyevent", "4")
                time.sleep(1.5)
            # Studio phase 2: timelapse sheet, radial quick menu (finger long press), gallery grid.
            if tap("더보기", exact=True, wait=2) and tap("타임랩스", exact=True, wait=2):
                shot(out_dir, "36_timelapse_sheet")
                adb("shell", "input", "keyevent", "4")
                time.sleep(1.5)
            w, h = size()
            cx, cy = str(int(w * 0.5)), str(int(h * 0.5))
            adb("shell", "input", "swipe", cx, cy, cx, cy, "900")
            time.sleep(1.5)
            shot(out_dir, "37_quick_menu")
            tap("빠른 메뉴 닫기", wait=1.0)  # never the back key here: it would leave the studio
            time.sleep(1.0)
            if tap("색상·레이어 패널 접기", exact=True, wait=1.5):
                tap("보조 도구 패널 접기", exact=True, wait=1.5)
                shot(out_dir, "35_studio_panels_collapsed")
                tap("색상·레이어 패널 펼치기", exact=True, wait=1.5)
                tap("보조 도구 패널 펼치기", exact=True, wait=1.5)
            if not tap("작품함", wait=3):
                if tap("작업 공간 전환", wait=1.5):
                    tap("작품함", wait=3)
            shot(out_dir, "38_gallery_grid")
            # Phase 3, phones: 간단 and 전문가 layouts (the toggle is only in the phone bar).
            if tap("드로잉", exact=True, wait=2) or (tap("작업 공간 전환", wait=1.5) and tap("드로잉", exact=True, wait=2)):
                pass
            if tap("간단 모드", exact=True, wait=2):
                shot(out_dir, "40_phone_simple")
                if tap("전문가 모드", exact=True, wait=2):
                    shot(out_dir, "41_phone_pro")
                    tap("간단 모드", exact=True, wait=1.5)
            # Lesson loop: leave the studio with its own back button (it saves first), open lesson F01-01
            # from the 학습 tab and send it to the studio.
            if not tap("뒤로 (저장 후 나가기)", exact=True, wait=4):
                adb("shell", "input", "keyevent", "4")
                time.sleep(4)
            dismiss_system_tips()
            shot(out_dir, "39_after_leaving_studio")
            if tap("학습", exact=True, wait=3, prefer_bottom=True):
                shot(out_dir, "39b_learning_tab")
                # The lesson list is long and keeps its scroll position: find the lesson with the
                # topic search instead of scrolling.
                if tap("주제 검색", wait=1.5):
                    adb("shell", "input", "text", "F01-01")
                    time.sleep(2)
                    adb("shell", "input", "keyevent", "111")  # close the keyboard (Escape)
                    time.sleep(1.5)
                # The search field itself now reads "F01-01": take the lowest match (the result row).
                if not tap("F01-01", exact=True, wait=3, prefer_bottom=True):
                    print("  on screen:", visible_texts())
                if tap_scrolling("스튜디오에서 열기 (도해·참고 자료와 함께)", tries=3, wait=5):
                    shot(out_dir, "42_lesson_in_studio")
                    if tap("캔버스 가이드로 보내기", wait=3) or tap("send_guide_to_canvas", wait=3):
                        shot(out_dir, "43_lesson_guide_on_canvas")
                    adb("shell", "input", "keyevent", "4")
                    time.sleep(3)
                    shot(out_dir, "44_back_to_lesson")


if __name__ == "__main__":
    main()
