"""Authored content for track F06 (색채와 디지털 채색).

Exercises are COLOR_REGIONS specs: the learner paints given regions with the practice marker and the
app measures the painted colour (HSV hue/saturation, OKLab lightness) against each region's rule and
the relations between regions (lighter, warmer, more saturated, hue difference). Every region carries
an example answer colour; generate_curriculum.check_color_spec paints the examples and requires >= 95,
so no exercise ships that its own answer cannot pass. Brushwork quality is not scored (stated in the
instructions). Exercise space 1080x1080, diagram space 800x640.
"""

import colorsys
import math

from curriculum_geometry import ACCENT, GOOD, GUIDE, INK, WRONG, arrow, line, poly, rect

# ---------------------------------------------------------------------------------------------
# helpers


def hexc(h, s, v):
    r, g, b = colorsys.hsv_to_rgb((h % 360) / 360.0, s, v)
    return "#%02X%02X%02X" % (round(r * 255), round(g * 255), round(b * 255))


def at_light(h, s, target):
    """The HSV colour of hue h and saturation s whose perceptual (OKLab) lightness is closest to target."""
    import color_eval
    lo, hi = 0.0, 1.0
    for _ in range(40):
        mid = (lo + hi) / 2
        if color_eval.measure_hex(hexc(h, s, mid))["light"] < target:
            lo = mid
        else:
            hi = mid
    return hexc(h, s, (lo + hi) / 2)


def light_of(c):
    import color_eval
    return color_eval.measure_hex(c)["light"]


def rect_poly(x1, y1, x2, y2):
    return [(x1, y1), (x2, y1), (x2, y2), (x1, y2)]


def ellipse_poly(cx, cy, rx, ry, n=40, a0=0.0, a1=360.0):
    return [(cx + rx * math.cos(math.radians(a0 + (a1 - a0) * i / n)), cy + ry * math.sin(math.radians(a0 + (a1 - a0) * i / n)))
            for i in range(n)]


def sector(cx, cy, r0, r1, a0, a1, n=8):
    outer = [(cx + r1 * math.cos(math.radians(a0 + (a1 - a0) * i / n)), cy + r1 * math.sin(math.radians(a0 + (a1 - a0) * i / n))) for i in range(n + 1)]
    inner = [(cx + r0 * math.cos(math.radians(a1 - (a1 - a0) * i / n)), cy + r0 * math.sin(math.radians(a1 - (a1 - a0) * i / n))) for i in range(n + 1)]
    return outer + inner


def region(rid, label, pts, example, **rules):
    r = {"id": rid, "labelKo": label, "polygon": [round(c, 1) for p in pts for c in p], "example": example}
    r.update(rules)
    return r


def hue(a, b):
    return {"from": a, "to": b}


def rng(lo=0.0, hi=1.0):
    return {"min": lo, "max": hi}


def rel(t, a, b, lo=None, hi=None):
    o = {"type": t, "a": a, "b": b}
    if lo is not None:
        o["min"] = lo
    if hi is not None:
        o["max"] = hi
    return o


def cspec(regions, relations=(), palette=None, free=False, brush=40, min_cov=0.6):
    s = {"targetType": "COLOR_REGIONS", "regions": regions, "relations": list(relations), "brushPx": brush,
         "minCoverage": min_cov, "freeColor": free or not palette}
    if palette:
        s["palette"] = list(palette)
    return s


# 1080 exercise space -> 800 x 640 diagram space
DS, DOX, DOY = 0.56, 97.6, 17.6


def D(p):
    return (DOX + p[0] * DS, DOY + p[1] * DS)


def fpoly(pts, fill=None, color=INK, width=2, closed=True):
    q = poly([D(p) for p in pts], color, width, closed=closed)
    if fill:
        q["fill"] = fill
    return q


def layout(spec_regions, fills=None, color=INK, width=2):
    """Region outlines of an exercise layout, optionally filled ({region id: hex})."""
    fills = fills or {}
    out = []
    for r in spec_regions:
        out.append(fpoly(list(zip(r["polygon"][0::2], r["polygon"][1::2])), fills.get(r["id"]), color, width))
        # Holes (areas cut out of a region) stay unpainted paper.
        out += [fpoly(list(zip(h[0::2], h[1::2])), "#FFFFFF" if r["id"] in fills else None, color, width) for h in r.get("holes", [])]
    return out


def examples(spec_regions):
    return {r["id"]: r["example"] for r in spec_regions}


def swatches(colors, x, y, size=44, gap=10, vertical=False):
    out = []
    for i, c in enumerate(colors):
        x1, y1 = (x, y + i * (size + gap)) if vertical else (x + i * (size + gap), y)
        p = rect(x1, y1, x1 + size, y1 + size, GUIDE, 1)
        p["fill"] = c
        out.append(p)
    return out


def wheel(cx, cy, r0, r1, steps=12, sat=0.85, val=0.95):
    out = []
    for i in range(steps):
        a0, a1 = -90 + i * 360 / steps - 180 / steps, -90 + i * 360 / steps + 180 / steps
        pts = sector(cx, cy, r0, r1, a0, a1, 4)
        q = poly(pts, GUIDE, 1, closed=True)
        q["fill"] = hexc(i * 360 / steps, sat, val)
        out.append(q)
    return out


def wheel_point(cx, cy, r, hue_deg):
    a = math.radians(-90 + hue_deg)
    return cx + r * math.cos(a), cy + r * math.sin(a)


def cross(x, y, r=26):
    return [line(x - r, y - r, x + r, y + r, WRONG, 4), line(x - r, y + r, x + r, y - r, WRONG, 4)]


def check(x, y, r=22):
    return [poly([(x - r, y), (x - r * 0.3, y + r * 0.7), (x + r, y - r * 0.8)], GOOD, 4)]


SCORING_NOTE = "자동 평가: 영역별로 칠한 비율과, 칠한 색의 색상·채도·명도(지각 명도)가 조건에 맞는지, 영역 사이 관계(더 밝음·더 따뜻함 등)를 측정합니다. 붓 자국의 고르기는 평가하지 않습니다."

LESSONS = {}

# =============================================================================================
# F06-01 색상환
_hues01 = [i * 30 for i in range(12)]
_g01_regions = [region(f"h{h}", f"{h}° 칸", sector(540, 540, 230, 430, -90 + h - 15, -90 + h + 15), hexc(h, 0.9, 0.95),
                       hue=hue((h - 15) % 360, (h + 15) % 360), saturation=rng(0.5, 1.0)) for h in _hues01]
_pal01 = [hexc(h, 0.9, 0.95) for h in (210, 30, 300, 120, 0, 180, 60, 270, 150, 330, 90, 240)]
_i01_regions = [region(f"h{h}", nm, sector(540, 560, 180, 420, -90 + h - 26, -90 + h + 26), hexc(h, 0.85, 0.9),
                       hue=hue((h - 20) % 360, (h + 20) % 360), saturation=rng(0.5, 1.0))
                for h, nm in ((0, "빨강"), (60, "노랑"), (120, "초록"), (180, "청록"), (240, "파랑"), (300, "자주"))]

LESSONS["F06-01"] = {
    "summary": "색상환은 색을 원 위에 순서대로 놓은 지도입니다. 12색 색상환을 직접 칠해 이웃 색과 반대편 색의 위치를 익힙니다.",
    "skill": "색상환에서 각 색의 위치와 이웃·반대 관계를 정확히 찾는 능력",
    "minutes": 15,
    "theory": (
        "### 색상환 — 색의 지도\n"
        "**색상**(빨강, 노랑, 파랑처럼 색의 종류)은 원 위에 순서대로 놓을 수 있습니다. 빨강에서 노랑, 초록, 청록, 파랑, 자주를 거쳐 다시 빨강으로 돌아옵니다. 이 원이 **색상환**입니다.\n\n"
        "**각도로 말하기**: 디지털 색 선택기(HSV)는 색상을 0~360°로 표시합니다. 빨강 0°, 노랑 60°, 초록 120°, 청록 180°, 파랑 240°, 자주 300°입니다. 12색 색상환은 30°마다 한 칸입니다.\n\n"
        "**왜 원인가**: 원 위에서 **가까운 색은 잘 어울리고**(유사색, F06-04), **정반대(180°) 색은 서로를 가장 강하게 돋보이게** 합니다(보색, F06-05). 이후 모든 배색은 이 지도 위의 거리로 설명됩니다.\n\n"
        "**물감 색상환과의 차이**: 전통 회화의 빨강·노랑·파랑(RYB) 색상환과 화면의 RGB 색상환은 색의 간격이 조금 다릅니다. 이 과정은 디지털 채색을 다루므로 화면 기준(HSV) 각도를 씁니다.\n\n"
        "**점검**: 시계 방향으로 색이 끊김 없이 이어지는가? 맞은편 칸끼리 보색인가(빨강↔청록, 노랑↔파랑)?"
    ),
    "why": "색을 고를 때마다 '이 색은 색상환의 어디인가'를 떠올릴 수 있어야 배색을 계획할 수 있습니다. 이후 F06 모든 단원이 이 위치 감각을 사용합니다.",
    "review": "디지털 색 선택기에서 색상 슬라이더만 움직여 0°, 60°, 120°, 180°, 240°, 300°를 차례로 찍어 보고, 맞은편 색끼리 나란히 놓아 보세요.",
    "steps": [
        ("1단계: 빨강(0°)을 맨 위에 두고 시계 방향으로 노랑(60°), 초록(120°)… 순서를 정합니다.",
         wheel(400, 320, 120, 250) + [line(400, 320, 400, 60, INK, 2), arrow(560, 120, 650, 230, ACCENT, 3)]),
        ("2단계: 각 칸의 색상 각도를 확인하며 30°씩 채웁니다. 이웃 칸은 비슷한 색입니다.",
         wheel(400, 320, 120, 250) + [arrow(*wheel_point(400, 320, 270, 0), *wheel_point(400, 320, 270, 30), ACCENT, 3),
                                      arrow(*wheel_point(400, 320, 270, 30), *wheel_point(400, 320, 270, 60), ACCENT, 3)]),
        ("3단계: 맞은편 칸(180° 떨어진 색)이 보색입니다. 빨강↔청록, 노랑↔파랑을 확인합니다.",
         wheel(400, 320, 120, 250) + [line(*wheel_point(400, 320, 250, 0), *wheel_point(400, 320, 250, 180), INK, 3),
                                      line(*wheel_point(400, 320, 250, 60), *wheel_point(400, 320, 250, 240), INK, 3)]),
    ],
    "mistake": ("흔한 실수: 색 순서를 건너뛰어(노랑 다음 파랑) 초록과 청록 칸이 빠지거나 뒤바뀐 색상환",
                [fpoly(list(zip(r["polygon"][0::2], r["polygon"][1::2])), hexc(h, 0.9, 0.95), GUIDE, 1)
                 for r, h in zip(_g01_regions, (0, 30, 60, 240, 210, 180, 120, 150, 270, 300, 330, 90))] + cross(400, 320)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "12칸 고리에 맨 위(빨강 0°)부터 시계 방향으로 30°씩 색상환을 칠하세요. 아래 팔레트의 12색은 순서가 섞여 있습니다. 칸마다 알맞은 색을 골라 칠합니다. " + SCORING_NOTE,
        "spec": cspec(_g01_regions, palette=_pal01, brush=44),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색 선택기로 6색 색상환(빨강·노랑·초록·청록·파랑·자주)을 맨 위 빨강부터 시계 방향으로 칠하세요. 맞은편 칸끼리 보색이 되어야 합니다. " + SCORING_NOTE,
        "spec": cspec(_i01_regions, free=True, brush=48,
                      relations=[rel("HUE_DIFF", "h0", "h180", 150), rel("HUE_DIFF", "h60", "h240", 150), rel("HUE_DIFF", "h120", "h300", 150)]),
    },
    "demo": ["{n}번째 칸"],
}

# =============================================================================================
# F06-02 색상 명도 채도
_g02_boxes = [rect_poly(110 + i * 180, 380, 250 + i * 180, 700) for i in range(5)]
_g02_cols = [at_light(220, 0.7, t) for t in (0.30, 0.42, 0.54, 0.66)] + [at_light(220, 0.3, 0.82)]
_g02_regions = [region(f"v{i}", f"{i + 1}번 칸", b, c, hue=hue(200, 240), lightness=rng(round(light_of(c) - 0.05, 2), round(light_of(c) + 0.05, 2)))
                for i, (b, c) in enumerate(zip(_g02_boxes, _g02_cols))]
_pal02 = [_g02_cols[3], _g02_cols[0], hexc(30, 0.75, 0.6), _g02_cols[4], _g02_cols[2], _g02_cols[1], hexc(220, 0.05, 0.6)]
_i02_boxes = [rect_poly(380, 90 + i * 185, 700, 245 + i * 185) for i in range(5)]
_i02_cols = [hexc(25, s, v) for s, v in ((0.0, 0.62), (0.25, 0.68), (0.45, 0.74), (0.7, 0.82), (0.95, 0.9))]
_i02_sat = [(0.0, 0.08), (0.15, 0.35), (0.35, 0.55), (0.6, 0.8), (0.85, 1.0)]
_i02_regions = [region(f"s{i}", f"{i + 1}번 칸", b, c, saturation=rng(*_i02_sat[i]), **({} if i == 0 else {"hue": hue(10, 45)}))
                for i, (b, c) in enumerate(zip(_i02_boxes, _i02_cols))]

LESSONS["F06-02"] = {
    "summary": "모든 색은 색상·명도·채도 세 가지로 설명됩니다. 같은 색상에서 명도만 바꾼 단계와, 비슷한 명도에서 채도만 바꾼 단계를 만들어 세 축을 분리해 봅니다.",
    "skill": "색을 색상·명도·채도로 분리해 한 가지 축만 의도대로 바꾸는 능력",
    "minutes": 20,
    "theory": (
        "### 색의 세 속성\n"
        "- **색상**: 어떤 색 계열인가(빨강, 파랑…). 색상환 위의 각도.\n"
        "- **명도**: 얼마나 밝은가. 흑백 사진으로 찍었을 때의 밝기. F05의 명도 단계와 같은 개념입니다.\n"
        "- **채도**: 얼마나 선명한가. 채도가 0이면 회색(무채색), 높을수록 원색에 가깝습니다.\n\n"
        "**명도는 눈으로 판단하기 어렵다**: 순수한 노랑과 순수한 파랑은 둘 다 '진한 원색'이지만 노랑이 훨씬 밝습니다. 색 선택기의 '밝기(V)' 값이 같아도 실제 밝기는 다릅니다. 이 앱의 명도 표시는 사람이 느끼는 밝기(지각 명도, OKLab L)를 씁니다.\n\n"
        "**한 축만 바꾸기**: 그림자 색을 만들 때 초보자는 색에 검정을 섞어 명도와 채도를 함께 떨어뜨립니다. 세 축을 분리해서 '명도만 낮추고 채도는 유지' 같은 조절을 할 수 있어야 색이 탁해지지 않습니다.\n\n"
        "**점검**: 명도 단계에서 색상이 바뀌지 않았는가? 채도 단계에서 명도가 크게 바뀌지 않았는가?"
    ),
    "why": "명도는 형태를, 색상과 채도는 분위기를 담당합니다. 세 축을 분리해 조절할 수 있어야 명암 구조(F05)를 유지한 채 색을 입힐 수 있습니다.",
    "review": "색 선택기에서 색상을 고정하고 명도만 다섯 단계로 바꿔 칠해 보세요. 그 다음 흑백으로 바꿔 보며 단계가 고르게 나뉘었는지 확인합니다.",
    "steps": [
        ("1단계: 같은 파랑 계열에서 명도만 다섯 단계로 나눕니다(왼쪽 어두움 → 오른쪽 밝음).",
         swatches(_g02_cols, 160, 260, 80, 14) + [arrow(160, 380, 620, 380, ACCENT, 3)]),
        ("2단계: 명도가 비슷한 상태에서 채도만 바꾸면 회색 → 선명한 주황으로 변합니다.",
         swatches(_i02_cols, 160, 220, 80, 14) + [line(160, 330, 620, 330, INK, 2), arrow(160, 350, 620, 350, ACCENT, 3)]),
        ("3단계: 흑백으로 보면 명도 단계는 고르게 나뉘고, 채도 단계는 거의 같은 회색으로 보여야 합니다.",
         swatches(_g02_cols, 160, 160, 80, 14) + swatches(["#3A3A3A", "#5E5E5E", "#868686", "#ADADAD", "#EDEDED"], 160, 300, 80, 14)
         + [arrow(400, 250, 400, 290, ACCENT, 3)]),
    ],
    "mistake": ("흔한 실수: 어둡게 하려고 검정을 섞어 명도 단계마다 채도까지 떨어져 탁한 회색이 된 예",
                swatches([hexc(220, 0.75 * k, 0.95 * k) for k in (0.3, 0.45, 0.6, 0.8, 1.0)], 160, 260, 80, 14) + cross(620, 420)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "다섯 칸을 왼쪽(가장 어두움)부터 오른쪽(가장 밝음)까지 파랑 계열 명도 단계로 칠하세요. 팔레트에는 다른 색상과 회색도 섞여 있으니 파랑 계열만 고릅니다. " + SCORING_NOTE,
        "spec": cspec(_g02_regions, palette=_pal02, brush=40,
                      relations=[rel("LIGHTER", f"v{i + 1}", f"v{i}", 0.06) for i in range(4)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색 선택기로 위 칸(회색)부터 아래 칸(가장 선명한 주황)까지 채도만 높여 가세요. 다섯 칸의 명도는 비슷하게 유지합니다. " + SCORING_NOTE,
        "spec": cspec(_i02_regions, free=True, brush=40,
                      relations=[rel("MORE_SATURATED", f"s{i + 1}", f"s{i}", 0.12) for i in range(4)]
                      + [rel("SIMILAR_LIGHTNESS", "s0", "s4", hi=0.12)]),
    },
    "demo": ["{n}번 칸"],
}

# =============================================================================================
# F06-03 따뜻한 색과 차가운 색
_sun03 = ellipse_poly(300, 300, 130, 130)
_sky03 = [(60, 60), (1020, 60), (1020, 560), (60, 560)]
_g03_regions = [
    region("sun", "해", _sun03, hexc(38, 0.85, 1.0), hue=hue(20, 60), saturation=rng(0.5, 1.0)),
    region("sand", "모래사장", [(60, 700), (1020, 640), (1020, 1020), (60, 1020)], hexc(32, 0.6, 0.9), hue=hue(15, 50)),
    region("sea", "바다", [(60, 580), (1020, 580), (1020, 630), (60, 690)], hexc(205, 0.8, 0.7), hue=hue(180, 240)),
    region("sky", "하늘(해 오른쪽)", [(480, 80), (1000, 80), (1000, 540), (480, 540)], hexc(200, 0.45, 0.95), hue=hue(180, 240)),
]
_pal03 = [hexc(38, 0.85, 1.0), hexc(205, 0.8, 0.7), hexc(32, 0.6, 0.9), hexc(200, 0.45, 0.95), hexc(0, 0.0, 0.6), hexc(120, 0.6, 0.6)]
_i03_regions = [
    region("front", "앞 언덕", [(60, 780), (540, 700), (1020, 800), (1020, 1020), (60, 1020)], hexc(28, 0.75, 0.85), hue=hue(0, 60)),
    region("mid", "가운데 언덕", [(60, 560), (500, 480), (1020, 580), (1020, 760), (540, 680), (60, 760)], hexc(150, 0.35, 0.7), saturation=rng(0.12, 1.0)),
    region("back", "먼 산", [(60, 400), (380, 240), (700, 330), (1020, 260), (1020, 540), (500, 450), (60, 540)], hexc(225, 0.45, 0.8), hue=hue(190, 260)),
]

LESSONS["F06-03"] = {
    "summary": "빨강·주황·노랑 쪽은 따뜻하게, 청록·파랑 쪽은 차갑게 느껴집니다. 따뜻한 색은 다가오고 차가운 색은 물러나 보이는 성질로 공간과 분위기를 만듭니다.",
    "skill": "색의 온도(따뜻함·차가움)를 구분하고 공간·분위기 표현에 의도적으로 쓰는 능력",
    "minutes": 15,
    "theory": (
        "### 따뜻한 색과 차가운 색\n"
        "색상환을 반으로 나누면 **빨강~노랑 쪽은 따뜻하게**(불, 햇빛), **청록~파랑 쪽은 차갑게**(물, 그늘, 하늘) 느껴집니다. 초록과 자주는 그 사이에서 섞인 색에 따라 달라집니다.\n\n"
        "**색 온도는 상대적이다**: 같은 보라도 파랑 옆에서는 따뜻해 보이고 빨강 옆에서는 차가워 보입니다. 그래서 '이 색이 따뜻한가'보다 '**옆 색보다** 따뜻한가'를 생각합니다.\n\n"
        "**공간감**: 따뜻하고 선명한 색은 앞으로 **나와 보이고**, 차갑고 흐린 색은 **물러나 보입니다**. 풍경에서 앞쪽을 따뜻하게, 먼 곳을 차갑게 칠하면 깊이가 생깁니다(F06-13 대기 원근으로 이어짐).\n\n"
        "**채도와의 관계**: 회색에는 온도가 거의 없습니다. 채도가 높을수록 온도 차이가 강해집니다.\n\n"
        "**점검**: 장면에서 가장 따뜻한 곳과 가장 차가운 곳은 어디인가? 앞에 있어야 할 것이 더 따뜻한가?"
    ),
    "why": "색 온도는 빛(햇빛은 따뜻, 그늘은 차가움)과 공간감, 감정 표현의 기본 도구입니다. 광원색(F06-08)과 환경광(F06-12)도 온도 차이로 표현합니다.",
    "review": "주변의 물건 다섯 개를 따뜻한 순서대로 나열해 보고, 회색에 가까운 물건은 왜 순서를 정하기 어려운지 생각해 보세요.",
    "steps": [
        ("1단계: 색상환을 따뜻한 반쪽(빨강~노랑)과 차가운 반쪽(청록~파랑)으로 나눕니다.",
         wheel(400, 320, 110, 240) + [line(*wheel_point(400, 320, 260, 120), *wheel_point(400, 320, 260, 300), INK, 3)]),
        ("2단계: 해와 모래는 따뜻한 쪽, 바다와 하늘은 차가운 쪽에서 고릅니다.",
         layout(_g03_regions, {"sun": _g03_regions[0]["example"], "sand": _g03_regions[1]["example"]}) + [arrow(560, 120, 650, 200, ACCENT, 3)]),
        ("3단계: 완성 후 따뜻한 곳(앞·빛)과 차가운 곳(뒤·그늘)이 분명히 나뉘는지 확인합니다.",
         layout(_g03_regions, examples(_g03_regions)) + check(700, 560)),
    ],
    "mistake": ("흔한 실수: 바다와 하늘까지 따뜻한 회색빛으로 칠해 장면 전체의 온도 차이가 사라진 예",
                layout(_g03_regions, {"sun": hexc(38, 0.85, 1.0), "sand": hexc(32, 0.6, 0.9), "sea": hexc(30, 0.25, 0.6), "sky": hexc(40, 0.2, 0.85)}) + cross(640, 200)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "해변 그림의 해·모래·바다·하늘(해 오른쪽 사각형)을 칠하세요. 해와 모래는 따뜻한 색, 바다와 하늘은 차가운 색입니다. 팔레트에서 골라 씁니다. " + SCORING_NOTE,
        "spec": cspec(_g03_regions, palette=_pal03, brush=44,
                      relations=[rel("WARMER", "sun", "sky", 0.6), rel("WARMER", "sand", "sea", 0.5)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색 선택기로 세 겹의 언덕을 칠하세요. 앞 언덕이 가장 따뜻하고(주황 계열), 먼 산이 가장 차가워야(파랑 계열) 합니다. 가운데 언덕은 그 사이 온도입니다. " + SCORING_NOTE,
        "spec": cspec(_i03_regions, free=True, brush=48,
                      relations=[rel("WARMER", "front", "mid", 0.25), rel("WARMER", "mid", "back", 0.2)]),
    },
    "demo": ["{n}번 영역"],
}

# =============================================================================================
# F06-04 유사색
_petals04 = [ellipse_poly(540 + 230 * math.cos(math.radians(a)), 470 + 230 * math.sin(math.radians(a)), 120, 120) for a in (-90, -18, 54, 126, 198)]
_g04_regions = [
    region("p0", "위 꽃잎", _petals04[0], hexc(52, 0.9, 1.0), hue=hue(40, 65)),
    region("p1", "오른쪽 꽃잎", _petals04[1], hexc(38, 0.9, 1.0), hue=hue(26, 50)),
    region("p3", "왼쪽 아래 꽃잎", _petals04[3], hexc(24, 0.9, 0.98), hue=hue(12, 36)),
    region("core", "꽃 가운데", ellipse_poly(540, 470, 95, 95), hexc(12, 0.85, 0.9), hue=hue(355, 25)),
]
_pal04 = [hexc(52, 0.9, 1.0), hexc(215, 0.8, 0.85), hexc(24, 0.9, 0.98), hexc(280, 0.6, 0.8), hexc(12, 0.85, 0.9), hexc(38, 0.9, 1.0)]
_g04_rel = [rel("HUE_DIFF", "p0", "p1", 8, 30), rel("HUE_DIFF", "p1", "p3", 8, 30), rel("HUE_DIFF", "p3", "core", 5, 30), rel("HUE_DIFF", "p0", "core", 25, 60)]
_i04_regions = [
    region(f"b{i}", f"{i + 1}번 줄무늬", rect_poly(120, 150 + i * 200, 960, 300 + i * 200), hexc(h, 0.7, 0.85), hue=hue(130, 240))
    for i, h in enumerate((150, 175, 200, 225))
]

LESSONS["F06-04"] = {
    "summary": "색상환에서 이웃한 3~4색(유사색)으로 배색하면 차분하고 통일감 있는 그림이 됩니다. 이웃 색의 간격을 의도적으로 고르게 유지합니다.",
    "skill": "색상환에서 이웃한 색만으로 통일감 있는 배색을 만드는 능력",
    "minutes": 15,
    "theory": (
        "### 유사색 — 이웃끼리 모이기\n"
        "색상환에서 **이웃한 색**(서로 30° 안팎, 전체 범위 90° 이내)을 **유사색**이라고 합니다. 노랑·주황·주홍, 또는 초록·청록·파랑처럼 공통된 성분을 나누어 가진 색들이라 자연스럽게 어울립니다.\n\n"
        "**효과**: 노을, 숲, 바다처럼 자연 풍경에는 유사색 배색이 많습니다. 차분하고 통일감이 있지만, 명도 차이가 작으면 단조로워질 수 있습니다.\n\n"
        "**만드는 법**\n"
        "1. 중심 색 하나를 고릅니다.\n"
        "2. 색상환에서 한쪽 또는 양쪽으로 한 칸(약 15~30°)씩 이동해 2~3색을 더합니다.\n"
        "3. 강조가 필요하면 그 안에서 **명도와 채도**로 차이를 줍니다.\n\n"
        "**점검**: 사용한 색이 모두 색상환의 한 부채꼴(90° 이내) 안에 있는가? 이웃 색끼리 간격이 고르게 이어지는가?"
    ),
    "why": "유사색은 가장 실패가 적은 배색입니다. 배경과 분위기를 통일할 때, 주인공에게 쓸 대비 색을 돋보이게 할 바탕으로 자주 씁니다.",
    "review": "노을 사진에서 쓰인 색을 3~4개 뽑아 색상환 위에 점으로 찍어 보세요. 한 부채꼴 안에 모이는지 확인합니다.",
    "steps": [
        ("1단계: 중심 색(주황)을 고르고 색상환에서 위치를 찾습니다.",
         wheel(400, 320, 110, 240) + [arrow(*wheel_point(400, 320, 300, 30), *wheel_point(400, 320, 250, 30), ACCENT, 3)]),
        ("2단계: 양옆 한 칸씩 이웃 색(노랑, 주홍)을 더합니다. 모두 한 부채꼴 안입니다.",
         wheel(400, 320, 110, 240) + [poly(sector(400, 320, 100, 260, -90 - 5, -90 + 65, 8), INK, 4, closed=True)]),
        ("3단계: 꽃잎마다 이웃 색을 차례로 배치해 노랑 → 주황 → 주홍으로 흐르게 칠합니다.",
         layout(_g04_regions, examples(_g04_regions)) + check(700, 560)),
    ],
    "mistake": ("흔한 실수: 유사색 꽃에 파랑 꽃잎을 하나 섞어 통일감이 깨진 예(색상환에서 멀리 떨어진 색)",
                layout(_g04_regions, {"p0": hexc(52, 0.9, 1.0), "p1": hexc(215, 0.8, 0.85), "p3": hexc(24, 0.9, 0.98), "core": hexc(12, 0.85, 0.9)}) + cross(640, 220)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "꽃의 위 꽃잎 → 오른쪽 꽃잎 → 왼쪽 아래 꽃잎 → 가운데를 노랑에서 주홍으로 흐르는 유사색으로 칠하세요. 이웃한 영역끼리는 색상환에서 한 칸 정도 떨어진 색입니다. 팔레트의 파랑과 보라는 유사색이 아닙니다. " + SCORING_NOTE,
        "spec": cspec(_g04_regions, palette=_pal04, brush=40, relations=_g04_rel),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색 선택기로 네 줄무늬를 초록~파랑 사이의 유사색으로 칠하세요. 위에서 아래로 색상이 한 방향으로 조금씩 이동해야 합니다(이웃 줄끼리 약 15~40° 차이). " + SCORING_NOTE,
        "spec": cspec(_i04_regions, free=True, brush=44,
                      relations=[rel("HUE_DIFF", f"b{i}", f"b{i + 1}", 12, 40) for i in range(3)] + [rel("HUE_DIFF", "b0", "b3", 45, 100)]),
    },
    "demo": ["{n}번 영역"],
}

# =============================================================================================
# F06-05 보색
_g05_regions = [
    region("ball", "공", ellipse_poly(540, 560, 200, 200), hexc(28, 0.9, 1.0), hue=hue(15, 45), saturation=rng(0.6, 1.0)),
    region("bg_l", "배경(왼쪽)", [(80, 120), (300, 120), (300, 980), (80, 980)], hexc(212, 0.8, 0.75), hue=hue(195, 235)),
    region("bg_r", "배경(오른쪽)", [(780, 120), (1000, 120), (1000, 980), (780, 980)], hexc(212, 0.8, 0.75), hue=hue(195, 235)),
]
_pal05 = [hexc(28, 0.9, 1.0), hexc(100, 0.7, 0.7), hexc(212, 0.8, 0.75), hexc(330, 0.6, 0.8), hexc(55, 0.8, 1.0)]
_i05_regions = [
    region("apple", "사과", ellipse_poly(520, 600, 250, 230), hexc(358, 0.85, 0.85), hue=hue(340, 15)),
    region("leaf", "잎", [(560, 300), (700, 210), (820, 230), (720, 320)], hexc(125, 0.75, 0.7), hue=hue(95, 160)),
]

LESSONS["F06-05"] = {
    "summary": "색상환에서 정반대(180°)에 있는 두 색은 서로를 가장 강하게 돋보이게 합니다. 보색 대비로 주인공을 띄우고, 보색을 섞으면 회색이 되는 성질도 익힙니다.",
    "skill": "보색 쌍을 정확히 찾고 대비를 이용해 주인공을 강조하는 능력",
    "minutes": 15,
    "theory": (
        "### 보색 — 정반대의 힘\n"
        "색상환에서 서로 **정반대(약 180°)**에 있는 두 색을 **보색**이라고 합니다. 화면(HSV) 기준으로 빨강↔청록, 노랑↔파랑, 초록↔자주, 주황↔하늘색 계열입니다.\n\n"
        "**보색 대비**: 보색을 나란히 놓으면 두 색 모두 더 선명해 보입니다. 주인공을 보색 배경 위에 두면 가장 강하게 눈에 띕니다. 영화 포스터의 주황 인물·청록 배경이 대표적입니다.\n\n"
        "**보색 혼합**: 반대로 보색끼리 섞으면 서로를 지워 **회색(무채색)**에 가까워집니다. 그래서 색을 탁하게(채도를 낮게) 만들 때 검정 대신 소량의 보색을 섞기도 합니다.\n\n"
        "**주의**: 보색을 같은 면적·같은 채도로 쓰면 눈이 피로하고 산만합니다. **한쪽을 넓고 약하게, 다른 쪽을 작고 강하게** 쓰는 것이 보통입니다.\n\n"
        "**점검**: 두 색이 색상환에서 거의 맞은편에 있는가? 주인공 쪽이 더 작고 선명한가?"
    ),
    "why": "보색 대비는 시선을 끌어야 하는 곳(얼굴, 주인공, 신호)을 만드는 가장 강한 색 도구입니다. 그림자 색에 보색 기운을 넣는 표현(F06-08)의 바탕이기도 합니다.",
    "review": "색상 슬라이더로 한 색을 고른 뒤 180°를 더한 색을 찾아 두 색을 나란히 칠해 보세요. 두 색을 섞으면 어떤 색이 되는지도 확인합니다.",
    "steps": [
        ("1단계: 주인공 색(주황)을 고르고 색상환 맞은편(약 180°)에서 보색을 찾습니다.",
         wheel(400, 320, 110, 240) + [line(*wheel_point(400, 320, 260, 30), *wheel_point(400, 320, 260, 210), INK, 4)]),
        ("2단계: 넓은 배경은 보색(파랑)으로, 작은 주인공은 선명한 주황으로 둡니다.",
         layout(_g05_regions, {"bg_l": _g05_regions[1]["example"], "bg_r": _g05_regions[2]["example"]}) + [arrow(400, 140, 400, 230, ACCENT, 3)]),
        ("3단계: 보색 위의 주인공이 가장 선명하게 떠 보이는지 확인합니다.",
         layout(_g05_regions, examples(_g05_regions)) + check(560, 600)),
    ],
    "mistake": ("흔한 실수: 공과 배경을 이웃 색(주황·노랑)으로 칠해 대비가 약하고 공이 배경에 묻힌 예",
                layout(_g05_regions, {"ball": hexc(28, 0.9, 1.0), "bg_l": hexc(48, 0.7, 0.95), "bg_r": hexc(48, 0.7, 0.95)}) + cross(400, 330)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "가운데 공은 선명한 주황으로, 양쪽 배경 띠는 주황의 보색(파랑 계열)으로 칠하세요. 팔레트에서 골라 씁니다. " + SCORING_NOTE,
        "spec": cspec(_g05_regions, palette=_pal05, brush=44,
                      relations=[rel("HUE_DIFF", "ball", "bg_l", 160), rel("HUE_DIFF", "ball", "bg_r", 160), rel("MORE_SATURATED", "ball", "bg_l", 0.0)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색 선택기로 빨간 사과와 보색 관계의 잎을 칠하세요. 사과는 빨강, 잎은 빨강의 보색 쪽(초록 계열)입니다. " + SCORING_NOTE,
        "spec": cspec(_i05_regions, free=True, brush=44, relations=[rel("HUE_DIFF", "apple", "leaf", 120)]),
    },
    "demo": ["{n}번 영역"],
}

# =============================================================================================
# F06-06 삼각색
_tri06 = [(540, 140), (930, 820), (150, 820)]
_cent06 = (540, 593)
_g06_regions = [
    region("t0", "위 조각", [(540, 160), (700, 440), (540, 560), (380, 440)], hexc(0, 0.85, 0.9), hue=hue(345, 15)),
    region("t1", "오른쪽 조각", [(720, 470), (900, 800), (640, 800), (570, 610)], hexc(120, 0.75, 0.75), hue=hue(105, 135)),
    region("t2", "왼쪽 조각", [(360, 470), (510, 610), (440, 800), (180, 800)], hexc(240, 0.75, 0.9), hue=hue(225, 255)),
]
_pal06 = [hexc(0, 0.85, 0.9), hexc(60, 0.85, 0.95), hexc(120, 0.75, 0.75), hexc(180, 0.7, 0.8), hexc(240, 0.75, 0.9), hexc(300, 0.6, 0.85)]
_i06_regions = [
    region("a", "왼쪽 원", ellipse_poly(230, 540, 140, 140), hexc(30, 0.8, 0.95), saturation=rng(0.4, 1.0)),
    region("b", "가운데 원", ellipse_poly(540, 540, 140, 140), hexc(150, 0.7, 0.75), saturation=rng(0.4, 1.0)),
    region("c", "오른쪽 원", ellipse_poly(850, 540, 140, 140), hexc(270, 0.6, 0.85), saturation=rng(0.4, 1.0)),
]
_rel06i = [rel("HUE_DIFF", "a", "b", 100, 140), rel("HUE_DIFF", "b", "c", 100, 140), rel("HUE_DIFF", "a", "c", 100, 140)]

LESSONS["F06-06"] = {
    "summary": "색상환에 정삼각형을 그렸을 때 꼭짓점의 세 색(120°씩 떨어진 색)은 생기 있고 균형 잡힌 배색이 됩니다. 한 색을 주인공으로 두고 나머지로 받쳐 줍니다.",
    "skill": "색상환에서 120° 간격의 삼각 배색을 찾아 주·보조 비율로 쓰는 능력",
    "minutes": 15,
    "theory": (
        "### 삼각색 — 120°씩 떨어진 세 색\n"
        "색상환에 정삼각형을 올려놓으면 꼭짓점이 가리키는 세 색은 서로 **120°씩** 떨어집니다. 빨강·초록·파랑(화면의 삼원색), 주황·청록 쪽 초록·보라 같은 조합입니다.\n\n"
        "**특징**: 보색보다 대비가 덜 날카롭고, 유사색보다 생기가 있습니다. 어린이 그림책, 게임 아이콘처럼 밝고 활기찬 분위기에 잘 맞습니다.\n\n"
        "**비율이 중요하다**: 세 색을 같은 양, 같은 채도로 쓰면 산만합니다.\n"
        "- 한 색을 **주인공**(넓거나 가장 선명)으로\n"
        "- 나머지 두 색은 **보조**(작게, 또는 채도·명도를 낮춰서)\n\n"
        "**찾는 법**: 첫 색의 각도에 120°와 240°를 더합니다. 예: 30°(주황) → 150°(청록 쪽 초록) → 270°(보라).\n\n"
        "**점검**: 세 색의 색상 차가 서로 약 120°인가? 주인공 색이 분명한가?"
    ),
    "why": "삼각색은 캐릭터 의상, 아이콘, 일러스트에서 서로 다른 요소를 구분하면서도 조화를 유지하는 배색입니다.",
    "review": "좋아하는 색 하나를 고르고 색상 각도에 120°, 240°를 더해 나머지 두 색을 찾아 작은 그림에 칠해 보세요.",
    "steps": [
        ("1단계: 색상환 위에 정삼각형을 올려 세 꼭짓점의 색을 찾습니다.",
         wheel(400, 320, 110, 240) + [poly([wheel_point(400, 320, 250, a) for a in (0, 120, 240)], INK, 4, closed=True)]),
        ("2단계: 삼각형을 돌리면 다른 삼각색이 됩니다(주황·초록·보라).",
         wheel(400, 320, 110, 240) + [poly([wheel_point(400, 320, 250, a) for a in (30, 150, 270)], INK, 4, closed=True),
                                      arrow(*wheel_point(400, 320, 280, 0), *wheel_point(400, 320, 280, 30), ACCENT, 3)]),
        ("3단계: 세 조각을 삼각색으로 칠하고, 실제 그림에서는 한 색을 주인공으로 크게 씁니다.",
         layout(_g06_regions, examples(_g06_regions)) + check(700, 600)),
    ],
    "mistake": ("흔한 실수: 120°가 아니라 이웃한 세 색(빨강·주황·노랑)을 골라 삼각색이 아닌 유사색이 된 예",
                layout(_g06_regions, {"t0": hexc(0, 0.85, 0.9), "t1": hexc(30, 0.85, 0.95), "t2": hexc(55, 0.85, 0.95)}) + cross(400, 320)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "삼각형의 세 조각을 빨강(위)·초록(오른쪽)·파랑(왼쪽)의 삼각색으로 칠하세요. 팔레트에서 고릅니다. " + SCORING_NOTE,
        "spec": cspec(_g06_regions, palette=_pal06, brush=40,
                      relations=[rel("HUE_DIFF", "t0", "t1", 100, 140), rel("HUE_DIFF", "t1", "t2", 100, 140), rel("HUE_DIFF", "t0", "t2", 100, 140)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색 선택기로 세 원을 원하는 삼각색으로 칠하세요(빨강·초록·파랑 말고 다른 조합을 추천). 세 색은 서로 약 120° 떨어지고 채도가 너무 낮지 않아야 합니다. " + SCORING_NOTE,
        "spec": cspec(_i06_regions, free=True, brush=44, relations=_rel06i),
    },
    "demo": ["{n}번 조각"],
}

# =============================================================================================
# F06-07 제한 팔레트
_pal07 = ["#F2E3C6", "#C9733F", "#3E5C76", "#22303C"]
_g07_regions = [
    region("sky", "하늘", [(80, 80), (1000, 80), (1000, 520), (760, 520), (540, 330), (320, 520), (80, 520)], "#F2E3C6", matchColor="#F2E3C6", maxDeltaE=6),
    region("wall", "집 벽", rect_poly(360, 520, 720, 900), "#C9733F", matchColor="#C9733F", maxDeltaE=6),
    region("roof", "지붕", [(320, 520), (540, 330), (760, 520)], "#22303C", matchColor="#22303C", maxDeltaE=6),
    region("ground", "땅", [(80, 900), (1000, 900), (1000, 1000), (80, 1000)], "#3E5C76", matchColor="#3E5C76", maxDeltaE=6),
]
_rel07 = [rel("LIGHTER", "sky", "wall", 0.15), rel("LIGHTER", "wall", "roof", 0.2), rel("LIGHTER", "ground", "roof", 0.05)]
_pal07i = ["#E9EDD9", "#8DA07A", "#5B4636", "#2B2B2B"]
_i07_regions = [
    region("sky", "하늘", [(80, 80), (1000, 80), (1000, 600), (820, 600), (820, 180), (260, 180), (260, 600), (80, 600)], "#E9EDD9"),
    region("leaf", "나뭇잎", ellipse_poly(540, 400, 260, 200), "#8DA07A"),
    region("trunk", "줄기", rect_poly(500, 600, 580, 900), "#5B4636"),
    region("ground", "땅", rect_poly(80, 900, 1000, 1000), "#2B2B2B"),
]

LESSONS["F06-07"] = {
    "summary": "색을 3~5개로 제한하면 그림이 저절로 통일되고, 명도 배치가 선명하게 드러납니다. 주어진 4색만으로 밝음·중간·어두움을 정리해 장면을 만듭니다.",
    "skill": "제한된 팔레트 안에서 명도 위계를 세워 장면을 구성하는 능력",
    "minutes": 20,
    "theory": (
        "### 제한 팔레트 — 적게 쓸수록 통일된다\n"
        "색을 마음대로 많이 쓰면 그림이 산만해지기 쉽습니다. 처음부터 **3~5색만** 정해 두고 그 안에서만 칠하는 방법을 **제한 팔레트**라고 합니다.\n\n"
        "**좋은 제한 팔레트의 조건**\n"
        "- **명도가 고르게 퍼져 있다**: 밝은 색 1, 중간 1~2, 어두운 색 1. 명도 단계(F05-01)가 갖춰져야 형태가 읽힙니다.\n"
        "- **온도 차이가 있다**: 따뜻한 색과 차가운 색을 하나씩 넣으면 빛과 그늘을 구분할 수 있습니다.\n"
        "- **주인공 색이 하나**: 가장 채도가 높은 색은 하나만 둡니다.\n\n"
        "**배치 순서**: 장면에서 가장 밝은 곳(하늘, 빛 받는 면)과 가장 어두운 곳(그림자, 지붕)을 먼저 정하고, 남은 색을 중간에 둡니다. 같은 색이 화면 여러 곳에 반복되면 통일감이 생깁니다.\n\n"
        "**점검**: 정해진 색 외의 색을 쓰지 않았는가? 흑백으로 봐도 장면이 읽히는가?"
    ),
    "why": "제한 팔레트는 빠른 채색 연습, 게임 픽셀 아트, 포스터 디자인의 기본 방법입니다. 색 고르기 고민을 줄이고 명도 구조에 집중하게 합니다.",
    "review": "좋아하는 그림 한 장에서 가장 많이 쓰인 4색을 뽑아 명도 순으로 나열해 보세요. 밝음·중간·어두움이 고르게 있는지 확인합니다.",
    "steps": [
        ("1단계: 4색 팔레트를 명도 순으로 놓습니다(밝음 → 어두움).",
         swatches(_pal07, 220, 260, 80, 14) + [arrow(220, 370, 600, 370, ACCENT, 3)]),
        ("2단계: 가장 밝은 색은 하늘, 가장 어두운 색은 지붕에 둡니다.",
         layout(_g07_regions, {"sky": "#F2E3C6", "roof": "#22303C"}) + swatches(_pal07, 600, 40, 40, 8, vertical=True)),
        ("3단계: 남은 색으로 벽과 땅을 칠해 네 색만으로 장면을 완성합니다.",
         layout(_g07_regions, examples(_g07_regions)) + check(700, 560)),
    ],
    "mistake": ("흔한 실수: 하늘과 벽을 비슷한 명도의 색으로 칠해 집이 배경에 묻히고, 지붕이 하늘보다 밝아진 예",
                layout(_g07_regions, {"sky": "#C9733F", "wall": "#C9733F", "roof": "#F2E3C6", "ground": "#3E5C76"}) + cross(400, 250)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "4색 팔레트만으로 집 장면을 칠하세요: 가장 밝은 색은 하늘, 가장 어두운 색은 지붕, 주황은 벽, 남은 청회색은 땅입니다. " + SCORING_NOTE,
        "spec": cspec(_g07_regions, palette=_pal07, brush=44, relations=_rel07),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 다른 4색 팔레트(연두빛 흰색, 올리브, 갈색, 먹색)만으로 나무 장면을 칠하세요. 하늘이 가장 밝고, 땅이 가장 어둡고, 나뭇잎은 줄기보다 밝아야 합니다. " + SCORING_NOTE,
        "spec": cspec(_i07_regions, palette=_pal07i, brush=44,
                      relations=[rel("LIGHTER", "sky", "leaf", 0.15), rel("LIGHTER", "leaf", "trunk", 0.15), rel("LIGHTER", "trunk", "ground", 0.05)]),
    },
    "demo": ["{n}번 영역"],
}

# =============================================================================================
# F06-08 고유색과 광원색
_top08 = [(540, 300), (820, 420), (540, 540), (260, 420)]
_left08 = [(260, 420), (540, 540), (540, 860), (260, 740)]
_right08 = [(540, 540), (820, 420), (820, 740), (540, 860)]
_g08_regions = [
    region("lit", "윗면(빛)", _top08, hexc(14, 0.75, 1.0), hue=hue(0, 35), lightness=rng(0.6, 0.85)),
    region("mid", "왼쪽 면", _left08, hexc(356, 0.85, 0.82), hue=hue(340, 15)),
    region("shade", "오른쪽 면(그림자)", _right08, hexc(335, 0.7, 0.45), hue=hue(300, 350), lightness=rng(0.2, 0.5)),
]
_pal08 = [hexc(14, 0.75, 1.0), hexc(356, 0.85, 0.82), hexc(0, 0.0, 0.35), hexc(335, 0.7, 0.45), hexc(0, 0.9, 0.3), hexc(40, 0.4, 1.0)]
_rel08 = [rel("LIGHTER", "lit", "mid", 0.05), rel("LIGHTER", "mid", "shade", 0.15), rel("WARMER", "lit", "shade", 0.1)]
_i08_regions = [
    region("lit", "윗면(달빛)", _top08, hexc(210, 0.25, 0.92), hue=hue(185, 240), lightness=rng(0.75, 1.0), saturation=rng(0.1, 0.45)),
    region("mid", "왼쪽 면", _left08, hexc(220, 0.25, 0.7), hue=hue(195, 250)),
    region("shade", "오른쪽 면(그림자)", _right08, hexc(240, 0.4, 0.4), hue=hue(215, 275), lightness=rng(0.15, 0.5)),
]

LESSONS["F06-08"] = {
    "summary": "물체 자체의 색(고유색)은 빛의 색(광원색)을 만나 바뀝니다. 따뜻한 빛 아래 빨간 상자의 밝은 면은 주황 쪽으로, 그림자 면은 보라 쪽으로 이동합니다.",
    "skill": "광원색에 따라 밝은 면과 그림자 면의 색상·명도를 다르게 이동시키는 능력",
    "minutes": 20,
    "theory": (
        "### 고유색과 광원색\n"
        "**고유색**은 흰 빛 아래에서 보이는 물체 자체의 색입니다(빨간 상자는 빨강). 하지만 실제로 보이는 색은 **비추는 빛의 색**과 섞입니다.\n\n"
        "**밝은 면 = 고유색 + 광원색**: 노을처럼 따뜻한 빛을 받는 면은 고유색이 **빛의 색 쪽으로 이동**합니다. 빨간 상자의 윗면은 주황빛 빨강, 흰 상자는 크림색이 됩니다.\n\n"
        "**그림자 면 = 고유색 + 주변(하늘)빛**: 직사광이 닿지 않는 면은 하늘·주변에서 오는 빛을 받습니다. 맑은 날 하늘빛은 푸르므로, 그림자는 고유색이 **차가운 쪽(보라·파랑)으로 이동**하고 어두워집니다.\n\n"
        "**흔한 실수**: 그림자를 고유색에 검정을 섞어 만들면 색이 탁하고 죽어 보입니다. 명도를 낮추면서 **색상도 함께 이동**시킵니다.\n\n"
        "**점검**: 밝은 면이 광원색 쪽으로 이동했는가? 그림자 면이 더 어둡고 반대 온도인가? 세 면 모두 여전히 같은 물체(같은 고유색 계열)로 보이는가?"
    ),
    "why": "광원색을 이해하면 같은 물체를 아침, 노을, 밤 장면에 맞게 칠할 수 있습니다. 캐릭터를 배경 조명에 '녹아들게' 하는 핵심 기술입니다.",
    "review": "흰 종이를 창가(낮), 전구 아래(밤), 휴대폰 화면 빛 아래에서 보고 밝은 면과 그림자 면의 색이 어떻게 달라지는지 관찰해 칠해 보세요.",
    "steps": [
        ("1단계: 고유색(빨강)과 광원색(따뜻한 주황빛)을 정합니다.",
         swatches([hexc(356, 0.85, 0.82)], 200, 260, 110) + swatches([hexc(30, 0.6, 1.0)], 420, 260, 110) + [arrow(330, 315, 410, 315, ACCENT, 3)]),
        ("2단계: 빛을 받는 윗면은 광원색 쪽(주황빛 빨강)으로 밝게, 그림자 면은 하늘빛 쪽(보랏빛)으로 어둡게 이동합니다.",
         layout(_g08_regions, {"lit": _g08_regions[0]["example"], "shade": _g08_regions[2]["example"]}) + [arrow(540, 60, 480, 190, ACCENT, 3)]),
        ("3단계: 세 면이 같은 빨간 상자로 읽히면서 빛과 그림자의 온도가 달라야 합니다.",
         layout(_g08_regions, examples(_g08_regions)) + check(700, 560)),
    ],
    "mistake": ("흔한 실수: 그림자 면에 검정을 섞어 칙칙한 갈색이 되고, 밝은 면에 흰색을 섞어 분홍이 된 예",
                layout(_g08_regions, {"lit": hexc(356, 0.4, 1.0), "mid": hexc(356, 0.85, 0.82), "shade": hexc(10, 0.6, 0.3)}) + cross(640, 520)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "따뜻한 노을빛이 위에서 비치는 빨간 상자의 세 면을 칠하세요: 윗면은 주황빛 빨강(가장 밝음), 왼쪽 면은 고유색 빨강, 오른쪽 그림자 면은 보랏빛 빨강(가장 어두움). 팔레트의 회색·검붉은색은 탁한 그림자 색이라 쓰지 않습니다. " + SCORING_NOTE,
        "spec": cspec(_g08_regions, palette=_pal08, brush=40, relations=_rel08),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색 선택기로 푸른 달빛 아래의 흰 상자를 칠하세요. 윗면은 밝은 푸른빛 흰색, 왼쪽 면은 회청색, 오른쪽 그림자 면은 어두운 남보라입니다. " + SCORING_NOTE,
        "spec": cspec(_i08_regions, free=True, brush=40,
                      relations=[rel("LIGHTER", "lit", "mid", 0.1), rel("LIGHTER", "mid", "shade", 0.15)]),
    },
    "demo": ["{n}번 면"],
}

# =============================================================================================
# F06-09 피부 색 변화
_face = dict(cx=540, cy=560)
_forehead09 = [(330, 260), (750, 260), (790, 420), (290, 420)]
_mid09 = [(290, 440), (790, 440), (780, 650), (300, 650)]
_jaw09 = [(310, 670), (770, 670), (680, 860), (540, 910), (400, 860)]
_g09_regions = [
    region("forehead", "이마(노란 기운)", _forehead09, hexc(32, 0.38, 0.95), hue=hue(25, 45)),
    region("cheek", "볼·코(붉은 기운)", _mid09, hexc(12, 0.48, 0.93), hue=hue(0, 22)),
    region("jaw", "턱(푸르거나 올리브 기운)", _jaw09, hexc(28, 0.3, 0.78), hue=hue(15, 50)),
]
_pal09 = [hexc(32, 0.38, 0.95), hexc(12, 0.48, 0.93), hexc(28, 0.3, 0.78), hexc(30, 0.05, 0.9), hexc(350, 0.7, 0.9), hexc(48, 0.6, 0.95)]
_rel09 = [rel("MORE_SATURATED", "cheek", "forehead", 0.05), rel("MORE_SATURATED", "cheek", "jaw", 0.1), rel("LIGHTER", "forehead", "jaw", 0.05)]
_i09_regions = [
    region("forehead", "이마", _forehead09, hexc(28, 0.55, 0.62), hue=hue(18, 42), lightness=rng(0.4, 0.72)),
    region("cheek", "볼·코", _mid09, hexc(10, 0.62, 0.6), hue=hue(0, 22), lightness=rng(0.4, 0.72)),
    region("jaw", "턱", _jaw09, hexc(25, 0.45, 0.48), hue=hue(12, 45), lightness=rng(0.3, 0.62)),
]

LESSONS["F06-09"] = {
    "summary": "피부는 한 가지 색이 아닙니다. 얼굴을 이마·볼·턱 세 구역으로 나누면 노란 기운, 붉은 기운, 푸르거나 올리브 기운이 차례로 나타납니다. 모든 피부색에 같은 원리를 적용합니다.",
    "skill": "피부색 안의 구역별 색상·채도 변화를 관찰하고 표현하는 능력",
    "minutes": 20,
    "theory": (
        "### 피부 색 변화 — 세 구역\n"
        "피부를 한 가지 '살색'으로 칠하면 인형처럼 납작해 보입니다. 피부 아래의 혈관, 뼈, 지방의 두께가 구역마다 달라 **색이 조금씩 바뀝니다**.\n\n"
        "**얼굴의 세 구역**(초상화에서 흔히 쓰는 관찰법)\n"
        "1. **이마**: 뼈 위로 피부가 얇아 **노란 기운**, 빛을 잘 받아 밝은 편.\n"
        "2. **볼·코·귀**: 혈관이 많아 **붉은 기운**, 셋 중 **채도가 가장 높음**.\n"
        "3. **턱·입 주변**: 수염 자국이나 그늘로 **푸르거나 올리브 기운**, 채도가 낮고 조금 어두움.\n\n"
        "**모든 피부색에 해당**: 밝은 피부든 어두운 피부든 이 차이는 나타납니다. 어두운 피부는 전체 명도가 낮고 채도가 조금 높을 뿐, 구역 간 관계는 같습니다. 피부색을 '기본 살색' 하나로 정하지 말고 **그 사람의 피부에서 관찰**합니다.\n\n"
        "**차이는 작게**: 구역 차이는 색상 10~20° 안팎의 미세한 변화입니다. 너무 크면 화장이나 멍처럼 보입니다.\n\n"
        "**점검**: 볼이 가장 붉고 선명한가? 이마는 노란 쪽, 턱은 탁한 쪽인가? 세 구역이 한 사람의 피부로 이어져 보이는가?"
    ),
    "why": "인물화의 생기는 피부색의 미세한 변화에서 나옵니다. 인체(H 트랙)와 캐릭터 채색에서 이 세 구역을 출발점으로 씁니다.",
    "review": "거울이나 인물 사진에서 이마·볼·턱의 색을 색 선택기로 각각 찍어 보고, 색상과 채도 숫자를 비교해 보세요.",
    "steps": [
        ("1단계: 얼굴을 이마·볼과 코·턱의 세 가로 구역으로 나눕니다.",
         [fpoly(_forehead09, None, INK, 2), fpoly(_mid09, None, INK, 2), fpoly(_jaw09, None, INK, 2)]
         + [line(*D((250, 430)), *D((830, 430)), GUIDE, 2), line(*D((250, 660)), *D((830, 660)), GUIDE, 2)]),
        ("2단계: 이마는 노란 기운, 볼은 붉은 기운(가장 선명), 턱은 올리브 기운으로 기본 피부색에서 조금씩 이동합니다.",
         layout(_g09_regions, {"cheek": _g09_regions[1]["example"]}) + swatches([r["example"] for r in _g09_regions], 640, 120, 50, 10, vertical=True)),
        ("3단계: 경계를 부드럽게 이어 한 사람의 피부로 보이게 합니다. 어두운 피부도 같은 관계입니다.",
         layout(_g09_regions, examples(_g09_regions)) + swatches([r["example"] for r in _i09_regions], 640, 120, 50, 10, vertical=True)),
    ],
    "mistake": ("흔한 실수: 얼굴 전체를 한 가지 살색으로 칠하고 볼에만 진한 분홍을 얹어 화장처럼 보이는 예",
                layout(_g09_regions, {"forehead": hexc(25, 0.3, 0.95), "cheek": hexc(345, 0.6, 0.95), "jaw": hexc(25, 0.3, 0.95)}) + cross(640, 330)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "밝은 피부의 얼굴 세 구역을 칠하세요: 이마는 노란 기운, 볼·코는 붉은 기운(가장 선명), 턱은 탁한 올리브 기운(이마보다 조금 어두움). 팔레트에서 고릅니다. 너무 진한 분홍과 노랑은 과장된 색입니다. " + SCORING_NOTE,
        "spec": cspec(_g09_regions, palette=_pal09, brush=40, relations=_rel09),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색 선택기로 어두운 피부의 얼굴 세 구역을 칠하세요. 전체 명도는 낮지만 볼이 가장 선명하고 붉으며, 턱이 가장 어둡고 탁한 관계는 같습니다. " + SCORING_NOTE,
        "spec": cspec(_i09_regions, free=True, brush=40,
                      relations=[rel("MORE_SATURATED", "cheek", "forehead", 0.03), rel("MORE_SATURATED", "cheek", "jaw", 0.08), rel("LIGHTER", "forehead", "jaw", 0.05)]),
    },
    "demo": ["{n}번 구역"],
}

# =============================================================================================
# F06-10 채색 레이어
_disk10 = ellipse_poly(540, 520, 300, 300)
_lit10 = ellipse_poly(450, 420, 150, 130)
_shadow10 = [(540 + 300 * math.cos(math.radians(a)), 520 + 300 * math.sin(math.radians(a))) for a in range(-20, 141, 10)] + \
            [(540 + 190 * math.cos(math.radians(a)), 560 + 190 * math.sin(math.radians(a))) for a in range(130, -11, -10)]
_cast10 = ellipse_poly(640, 895, 300, 55)
_g10_regions = [
    region("lit", "밝은 부분(빛 레이어)", _lit10, hexc(150, 0.35, 0.92), hue=hue(120, 175), lightness=rng(0.72, 0.95)),
    region("shadow", "그림자(그림자 레이어)", _shadow10, hexc(175, 0.6, 0.45), hue=hue(150, 210), lightness=rng(0.3, 0.55)),
    region("cast", "바닥 그림자", _cast10, hexc(220, 0.3, 0.4), lightness=rng(0.2, 0.5)),
]
_pal10 = [hexc(150, 0.55, 0.75), hexc(150, 0.35, 0.92), hexc(175, 0.6, 0.45), hexc(220, 0.3, 0.4), hexc(0, 0.0, 0.2), hexc(60, 0.3, 1.0)]
_i10_top = [(540, 230), (840, 360), (540, 490), (240, 360)]
_i10_left = [(240, 360), (540, 490), (540, 820), (240, 690)]
_i10_right = [(540, 490), (840, 360), (840, 690), (540, 820)]
_i10_regions = [
    region("top", "윗면", _i10_top, hexc(48, 0.45, 0.98), hue=hue(30, 65)),
    region("left", "왼쪽 면", _i10_left, hexc(42, 0.6, 0.8), hue=hue(25, 60)),
    region("right", "오른쪽 면(그림자)", _i10_right, hexc(25, 0.6, 0.5), hue=hue(5, 50)),
    region("cast", "바닥 그림자", [(840, 700), (1020, 640), (1020, 820), (560, 900)], hexc(250, 0.25, 0.35), hue=hue(195, 295), lightness=rng(0.15, 0.5)),
]

LESSONS["F06-10"] = {
    "summary": "디지털 채색은 바탕색 → 그림자 → 빛 순서로 레이어를 쌓습니다. 바탕을 깔고, 그림자와 빛을 각 레이어에서 따로 조절하면 수정이 쉽고 색이 탁해지지 않습니다.",
    "skill": "바탕·그림자·빛 레이어 순서로 채색하고 각 레이어의 색을 따로 조절하는 능력",
    "minutes": 20,
    "theory": (
        "### 채색 레이어 — 순서대로 쌓기\n"
        "디지털 채색의 기본 흐름은 세 겹입니다.\n"
        "1. **바탕 레이어**: 물체 전체를 고유색 하나로 칠합니다. 실루엣이 정확한지 이 단계에서 확인합니다.\n"
        "2. **그림자 레이어**: 바탕 위에 그림자 영역만 칠합니다(F05의 명암 경계를 따름). 바탕색보다 어둡고 조금 차가운 쪽으로 이동합니다. 곱하기(Multiply) 레이어를 쓰면 바탕색이 비쳐 자연스럽습니다.\n"
        "3. **빛 레이어**: 빛을 받는 부분을 밝고 조금 따뜻한 색으로 얹습니다(스크린/더하기 레이어를 쓰기도 함).\n\n"
        "**왜 나누는가**: 그림자 색이 마음에 안 들면 그 레이어만 바꾸면 됩니다. 한 레이어에서 섞어 칠하면 수정할 때마다 색이 탁해집니다.\n\n"
        "**바닥 그림자**: 물체 밖에 생기는 그림자는 별도 레이어로, 바닥 색과 빛 색을 고려해 칠합니다.\n\n"
        "**이 실습에서**: 연습 캔버스는 한 장이지만, 나중에 칠한 색이 앞의 색을 덮습니다. 구 전체를 바탕색으로 칠한 뒤 그림자, 빛 순서로 덮어 칠해 보세요. 평가는 최종 색을 봅니다.\n\n"
        "**점검**: 그림자가 바탕보다 어둡고 차가운가? 빛이 바탕보다 밝고 따뜻한가? 세 색이 같은 물체로 보이는가?"
    ),
    "why": "레이어 순서는 스튜디오의 레이어 기능(F12 이후 작업)과 직결되는 실무 흐름입니다. 수정이 쉬워 완성도를 높이는 데 결정적입니다.",
    "review": "스튜디오에서 구 하나를 바탕·그림자(곱하기)·빛 세 레이어로 칠한 뒤, 그림자 레이어의 색만 바꿔 분위기가 어떻게 달라지는지 비교해 보세요.",
    "steps": [
        ("1단계: 바탕 레이어 — 구 전체를 고유색(초록) 하나로 칠합니다.",
         [fpoly(_disk10, hexc(150, 0.55, 0.75), INK, 2), fpoly(_cast10, None, GUIDE, 1)]),
        ("2단계: 그림자 레이어 — 명암 경계 너머를 더 어둡고 조금 차가운 청록으로 덮습니다. 바닥 그림자도 칠합니다.",
         [fpoly(_disk10, hexc(150, 0.55, 0.75), INK, 2), fpoly(_shadow10, _g10_regions[1]["example"], GUIDE, 1), fpoly(_cast10, _g10_regions[2]["example"], GUIDE, 1)]),
        ("3단계: 빛 레이어 — 빛 받는 부분에 밝고 따뜻한 연두를 얹어 완성합니다.",
         [fpoly(_disk10, hexc(150, 0.55, 0.75), INK, 2)] + layout(_g10_regions, examples(_g10_regions), GUIDE, 1) + check(700, 300)),
    ],
    "mistake": ("흔한 실수: 그림자를 검정으로 덮어 바탕색이 사라지고, 빛을 흰색으로 덮어 형태가 하얗게 날아간 예",
                [fpoly(_disk10, hexc(150, 0.55, 0.75), INK, 2), fpoly(_shadow10, "#222222", GUIDE, 1), fpoly(_lit10, "#FFFFFF", GUIDE, 1)] + cross(640, 330)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "구를 레이어 순서로 칠하세요: ① 구 전체를 바탕 초록으로 → ② 오른쪽 아래 그림자 영역을 어두운 청록으로 덮고 바닥 그림자를 칠함 → ③ 왼쪽 위 밝은 영역을 밝은 연두로 덮음. 평가는 밝은 부분·그림자·바닥 그림자의 최종 색을 봅니다. " + SCORING_NOTE,
        "spec": cspec(_g10_regions, palette=_pal10, brush=36,
                      relations=[rel("LIGHTER", "lit", "shadow", 0.25), rel("WARMER", "lit", "shadow", 0.05)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색 선택기로 노란 상자를 레이어 순서로 칠하세요(바탕 → 그림자 → 빛). 윗면이 가장 밝고, 오른쪽 면은 그림자(더 어둡고 주황·갈색 쪽), 바닥 그림자는 차갑고 어둡게 칠합니다. " + SCORING_NOTE,
        "spec": cspec(_i10_regions, free=True, brush=40,
                      relations=[rel("LIGHTER", "top", "left", 0.05), rel("LIGHTER", "left", "right", 0.12), rel("WARMER", "right", "cast", 0.2)]),
    },
    "demo": ["{n}번 영역"],
}

# =============================================================================================
# F06-11 그라데이션과 경계
_g11_bands = [rect_poly(110 + i * 172, 300, 282 + i * 172, 780) for i in range(5)]
_g11_cols = [hexc(225, 0.75, 0.45), hexc(240, 0.55, 0.6), hexc(285, 0.4, 0.72), hexc(330, 0.42, 0.85), hexc(22, 0.55, 0.98)]
_g11_hues = [(210, 245), (230, 265), (265, 305), (310, 350), (10, 40)]
_g11_regions = [region(f"g{i}", f"{i + 1}번 띠", b, c, hue=hue(*_g11_hues[i]), saturation=rng(0.25, 1.0))
                for i, (b, c) in enumerate(zip(_g11_bands, _g11_cols))]
_g11_rel = [rel("LIGHTER", f"g{i + 1}", f"g{i}", 0.04, 0.2) for i in range(4)] + [rel("HUE_DIFF", f"g{i}", f"g{i + 1}", 8, 60) for i in range(4)]
_pal11 = _g11_cols[2:] + [hexc(120, 0.6, 0.7)] + _g11_cols[:2]
_i11_bands = [rect_poly(200, 100 + i * 220, 880, 300 + i * 220) for i in range(4)]
_i11_cols = [hexc(232, 0.7, 0.42), hexc(222, 0.5, 0.62), hexc(205, 0.3, 0.82), hexc(38, 0.35, 0.98)]
_i11_rules = [dict(hue=hue(210, 255), saturation=rng(0.35, 1.0), lightness=rng(0.0, 0.5)),
              dict(hue=hue(200, 250), saturation=rng(0.25, 1.0)),
              dict(hue=hue(180, 245), saturation=rng(0.12, 0.7)),
              dict(hue=hue(15, 60), saturation=rng(0.15, 0.8))]
_i11_regions = [region(f"s{i}", ("맨 위 하늘", "위쪽 하늘", "아래쪽 하늘", "지평선 근처")[i], b, c, **_i11_rules[i])
                for i, (b, c) in enumerate(zip(_i11_bands, _i11_cols))]

LESSONS["F06-11"] = {
    "summary": "그라데이션은 색과 명도가 한 방향으로 고르게 변하는 것입니다. 단계 사이의 차이를 일정하게 유지하고, 경계를 부드럽게 할 곳과 선명하게 둘 곳을 구분합니다.",
    "skill": "고른 간격의 그라데이션을 만들고 경계의 단단함·부드러움을 의도적으로 조절하는 능력",
    "minutes": 20,
    "theory": (
        "### 그라데이션과 경계\n"
        "**그라데이션**은 색이 한 방향으로 서서히 변하는 것입니다. 하늘, 둥근 물체의 명암, 빛 번짐이 모두 그라데이션입니다.\n\n"
        "**고르게 변하게 하기**\n"
        "- 이웃 단계 사이의 **명도 차이를 비슷하게** 유지합니다. 한 곳만 차이가 크면 띠(밴딩)처럼 끊겨 보입니다.\n"
        "- 두 색 사이를 그라데이션할 때 중간색이 **탁해지는 구간**이 생기기 쉽습니다(특히 보색 사이). 중간에 색상환을 따라 이웃한 색을 한 단계 넣으면 깨끗하게 이어집니다(파랑 → 보라 → 분홍 → 주황).\n\n"
        "**경계의 종류**\n"
        "- **단단한 경계**: 두 면이 꺾이는 모서리, 투영 그림자의 시작, 초점이 되는 곳.\n"
        "- **부드러운 경계**: 둥근 면의 명암, 멀리 있는 것, 초점 밖.\n"
        "경계가 모두 단단하면 딱딱하고, 모두 부드러우면 흐릿합니다. **초점이 되는 곳만 단단하게** 남기는 것이 보통입니다.\n\n"
        "**점검**: 단계마다 밝기 차이가 비슷한가? 중간에 탁한 회색 구간이 생기지 않았는가?"
    ),
    "why": "그라데이션과 경계 조절은 하늘, 피부, 금속, 빛 효과의 질감을 결정합니다. 디지털 채색의 매끄러움은 대부분 여기서 나옵니다.",
    "review": "노을 사진의 하늘을 다섯 띠로 나눠 각 띠의 대표 색을 찍어 보세요. 명도와 색상이 한 방향으로 고르게 변하는지 확인합니다.",
    "steps": [
        ("1단계: 시작 색(어두운 파랑)과 끝 색(밝은 주황)을 정합니다.",
         swatches([_g11_cols[0]], 160, 260, 100) + swatches([_g11_cols[-1]], 540, 260, 100) + [arrow(270, 310, 530, 310, ACCENT, 3)]),
        ("2단계: 그 사이를 색상환을 따라 이웃 색으로 채워 탁한 구간 없이 이어지게 합니다(파랑 → 보라 → 분홍 → 주황).",
         swatches(_g11_cols, 160, 260, 90, 6) + [line(160, 380, 634, 380, INK, 2)]),
        ("3단계: 다섯 띠의 명도 차이가 고르게 이어졌는지 흑백으로 확인합니다.",
         layout(_g11_regions, examples(_g11_regions)) + swatches(["#3D3D3D", "#5F5F5F", "#818181", "#A4A4A4", "#C9C9C9"], 160, 470, 60, 6)),
    ],
    "mistake": ("흔한 실수: 파랑과 주황을 바로 섞어 가운데가 탁한 회갈색이 되고, 한 단계만 갑자기 밝아진 그라데이션",
                layout(_g11_regions, {"g0": _g11_cols[0], "g1": hexc(225, 0.4, 0.5), "g2": hexc(30, 0.1, 0.55), "g3": hexc(25, 0.4, 0.95), "g4": _g11_cols[4]}) + cross(400, 330)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "다섯 띠를 왼쪽 어두운 파랑에서 오른쪽 밝은 주황까지 그라데이션으로 칠하세요. 이웃 띠끼리 명도 차이는 비슷하게, 색상은 보라와 분홍을 거쳐 이어집니다. 팔레트의 초록은 쓰지 않습니다. " + SCORING_NOTE,
        "spec": cspec(_g11_regions, palette=_pal11, brush=40, relations=_g11_rel),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색 선택기로 해 질 녘 하늘 네 띠를 칠하세요. 위가 가장 어둡고 푸르며, 아래로 갈수록 고르게 밝아지고, 지평선 근처는 따뜻한 빛을 띱니다. " + SCORING_NOTE,
        "spec": cspec(_i11_regions, free=True, brush=44,
                      relations=[rel("LIGHTER", f"s{i + 1}", f"s{i}", 0.05, 0.25) for i in range(3)] + [rel("WARMER", "s3", "s2", 0.3)]),
    },
    "demo": ["{n}번 띠"],
}

# =============================================================================================
# F06-12 환경광
_sph12 = (540, 500, 260)
_top12 = [(540 + 260 * math.cos(math.radians(a)), 500 + 260 * math.sin(math.radians(a))) for a in range(200, 341, 10)] + \
         [(540 + 150 * math.cos(math.radians(a)), 470 + 90 * math.sin(math.radians(a))) for a in range(340, 199, -10)]
_bot12 = [(540 + 260 * math.cos(math.radians(a)), 500 + 260 * math.sin(math.radians(a))) for a in range(20, 161, 10)] + \
         [(540 + 150 * math.cos(math.radians(a)), 560 + 100 * math.sin(math.radians(a))) for a in range(160, 19, -10)]
_g12_regions = [
    region("top", "위쪽(하늘빛)", _top12, hexc(210, 0.22, 0.88), hue=hue(185, 240), saturation=rng(0.1, 0.45)),
    region("bottom", "아래쪽(잔디 반사)", _bot12, hexc(105, 0.3, 0.55), hue=hue(75, 150), saturation=rng(0.12, 0.5)),
    region("grass", "잔디", [(60, 800), (1020, 800), (1020, 1020), (60, 1020)], hexc(110, 0.65, 0.6), hue=hue(80, 150)),
]
_pal12 = [hexc(210, 0.22, 0.88), hexc(105, 0.3, 0.55), hexc(110, 0.65, 0.6), hexc(0, 0.0, 0.7), hexc(30, 0.3, 0.8), hexc(280, 0.3, 0.6)]
_i12_regions = [
    region("cup_side", "컵 아래쪽(식탁보 반사)", _bot12, hexc(355, 0.3, 0.75), hue=hue(330, 20), saturation=rng(0.12, 0.5)),
    region("cup_top", "컵 위쪽(창문빛)", _top12, hexc(50, 0.12, 0.98), lightness=rng(0.85, 1.0), saturation=rng(0.0, 0.25)),
    region("cloth", "빨간 식탁보", [(60, 800), (1020, 800), (1020, 1020), (60, 1020)], hexc(355, 0.8, 0.75), hue=hue(335, 15)),
]

LESSONS["F06-12"] = {
    "summary": "물체는 광원뿐 아니라 하늘·바닥·주변 물체에서 튀어 온 빛(환경광)도 받습니다. 회색 공의 위는 하늘색, 아래는 바닥 색을 띠는 원리로 물체를 장면에 녹아들게 합니다.",
    "skill": "하늘·바닥·주변 색이 물체 표면에 비치는 환경광을 방향에 맞게 표현하는 능력",
    "minutes": 20,
    "theory": (
        "### 환경광 — 주변이 물체를 물들인다\n"
        "F05-09에서 반사광을 명도로 다뤘습니다. 색에서는 반사광이 **반사면의 색**을 가지고 옵니다.\n\n"
        "**방향이 색을 정한다**\n"
        "- **위를 향한 면**: 하늘을 봅니다. 맑은 날 야외에서는 **하늘색(차가운 파랑)** 기운.\n"
        "- **아래를 향한 면**: 바닥을 봅니다. 잔디 위라면 **초록**, 빨간 식탁보 위라면 **빨강** 기운.\n"
        "- **옆을 향한 면**: 옆에 있는 벽이나 물체의 색.\n\n"
        "**세기**: 환경광은 직접광보다 약하므로 채도를 **낮게**(원래 반사면 색보다 훨씬 탁하게) 씁니다. 너무 진하면 물체에 그 색을 칠한 것처럼 보입니다.\n\n"
        "**흰색·회색 물체에서 가장 잘 보인다**: 고유색이 약할수록 환경광 색이 잘 드러납니다. 그래서 흰 컵, 회색 공으로 연습합니다.\n\n"
        "**점검**: 위를 향한 면에 하늘(또는 천장, 창문)의 색이 있는가? 아래를 향한 면에 바닥 색이 비치는가? 그 색들이 반사면보다 탁하고 약한가?"
    ),
    "why": "환경광은 인물을 배경에 붙이고 장면을 한 공간으로 묶습니다. 합성한 것처럼 떠 보이는 그림은 대부분 환경광이 빠져 있습니다.",
    "review": "흰 컵을 빨간 천과 파란 천 위에 번갈아 올려 놓고, 컵 아래쪽 색이 어떻게 바뀌는지 관찰해 칠해 보세요.",
    "steps": [
        ("1단계: 회색 공 위에는 하늘, 아래에는 잔디가 있습니다. 면이 향한 방향을 확인합니다.",
         [fpoly(ellipse_poly(*_sph12[:2], _sph12[2], _sph12[2]), "#9A9A9A", INK, 2), fpoly([(60, 800), (1020, 800), (1020, 1020), (60, 1020)], hexc(110, 0.65, 0.6), GUIDE, 1),
          arrow(*D((540, 120)), *D((540, 230)), ACCENT, 3), arrow(*D((540, 820)), *D((540, 770)), ACCENT, 3)]),
        ("2단계: 위를 향한 부분은 탁한 하늘색, 아래를 향한 부분은 탁한 초록으로 물듭니다.",
         [fpoly(ellipse_poly(*_sph12[:2], _sph12[2], _sph12[2]), "#9A9A9A", INK, 2)] + layout(_g12_regions[:2], examples(_g12_regions), GUIDE, 1)),
        ("3단계: 잔디까지 칠하고, 공의 초록이 잔디보다 훨씬 약한지 확인합니다.",
         [fpoly(ellipse_poly(*_sph12[:2], _sph12[2], _sph12[2]), "#9A9A9A", INK, 2)] + layout(_g12_regions, examples(_g12_regions), GUIDE, 1) + check(700, 300)),
    ],
    "mistake": ("흔한 실수: 공 아래쪽에 잔디와 같은 진한 초록을 칠해 공이 초록색으로 물든 것처럼 보이는 예",
                [fpoly(ellipse_poly(*_sph12[:2], _sph12[2], _sph12[2]), "#9A9A9A", INK, 2)]
                + layout(_g12_regions, {"top": hexc(210, 0.22, 0.88), "bottom": hexc(110, 0.75, 0.6), "grass": hexc(110, 0.65, 0.6)}, GUIDE, 1) + cross(640, 420)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "맑은 날 잔디 위의 회색 공을 칠하세요: 공 위쪽은 탁한 하늘색, 공 아래쪽은 탁한 초록(잔디 반사), 바닥은 잔디의 초록입니다. 공 아래쪽의 초록은 잔디보다 훨씬 탁해야 합니다. " + SCORING_NOTE,
        "spec": cspec(_g12_regions, palette=_pal12, brush=36, relations=[rel("MORE_SATURATED", "grass", "bottom", 0.2), rel("LIGHTER", "top", "bottom", 0.1)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색 선택기로 빨간 식탁보 위의 흰 컵을 칠하세요. 컵 위쪽은 창문빛을 받은 거의 흰색, 아래쪽은 식탁보가 비친 탁한 분홍빛, 식탁보는 선명한 빨강입니다. " + SCORING_NOTE,
        "spec": cspec(_i12_regions, free=True, brush=36,
                      relations=[rel("MORE_SATURATED", "cloth", "cup_side", 0.25), rel("LIGHTER", "cup_top", "cup_side", 0.08)]),
    },
    "demo": ["{n}번 영역"],
}

# =============================================================================================
# F06-13 대기 원근과 색
# Ridgelines sampled at the same x positions; each range is the band between its ridge and the ridge in
# front of it, so no two regions overlap (a back-to-front painter never paints one range over another's area).
_xs13 = [60, 240, 300, 420, 480, 600, 640, 720, 860, 1020]


def _ridge(knots):
    def y_at(x):
        for (x0, y0), (x1, y1) in zip(knots, knots[1:]):
            if x0 <= x <= x1:
                return y0 + (y1 - y0) * (x - x0) / (x1 - x0)
        return knots[-1][1]
    return [(x, y_at(x)) for x in _xs13]


_rf13 = _ridge([(60, 520), (260, 300), (420, 400), (640, 250), (860, 380), (1020, 320)])
_rm13 = _ridge([(60, 660), (240, 480), (480, 600), (720, 450), (1020, 620)])
_rn13 = _ridge([(60, 820), (300, 640), (600, 780), (860, 660), (1020, 760)])
_far13 = _rf13 + _rm13[::-1]
_mid13 = _rm13 + _rn13[::-1]
_near13 = _rn13 + [(1020, 1020), (60, 1020)]
_g13_regions = [
    region("near", "가까운 산", _near13, hexc(130, 0.6, 0.38), hue=hue(85, 160), saturation=rng(0.4, 1.0), lightness=rng(0.2, 0.5)),
    region("mid", "중간 산", _mid13, hexc(170, 0.38, 0.55), hue=hue(145, 200), saturation=rng(0.2, 0.6)),
    region("far", "먼 산", _far13, hexc(215, 0.2, 0.78), hue=hue(185, 250), lightness=rng(0.65, 0.92)),
]
_pal13 = [hexc(130, 0.6, 0.38), hexc(215, 0.2, 0.78), hexc(170, 0.38, 0.55), hexc(30, 0.7, 0.8), hexc(130, 0.8, 0.2)]
_rel13 = [rel("LIGHTER", "far", "mid", 0.1), rel("LIGHTER", "mid", "near", 0.1), rel("MORE_SATURATED", "near", "mid", 0.1), rel("MORE_SATURATED", "mid", "far", 0.08)]
_i13_regions = [
    region("t_near", "가까운 나무", ellipse_poly(250, 700, 170, 260), hexc(100, 0.7, 0.45), hue=hue(70, 140)),
    region("t_mid", "중간 나무", ellipse_poly(600, 560, 100, 150), hexc(150, 0.4, 0.6), hue=hue(100, 195)),
    region("t_far", "먼 나무", ellipse_poly(860, 470, 60, 90), hexc(205, 0.2, 0.78), hue=hue(170, 240)),
]

LESSONS["F06-13"] = {
    "summary": "멀리 있는 것일수록 공기층 때문에 밝아지고, 채도가 낮아지고, 하늘색(푸른빛)에 가까워집니다. 세 거리의 색을 단계적으로 바꿔 깊이를 만듭니다.",
    "skill": "거리에 따라 명도·채도·색상을 단계적으로 바꿔 깊이를 만드는 능력",
    "minutes": 20,
    "theory": (
        "### 대기 원근 — 공기가 색을 바꾼다\n"
        "공기 속의 먼지와 수증기는 빛을 흩뜨립니다. 그래서 **멀리 있는 것일수록**:\n"
        "1. **밝아진다**: 공기층이 하늘빛을 더해 어두운 부분까지 밝아집니다.\n"
        "2. **채도가 낮아진다**: 선명한 색이 흐려집니다.\n"
        "3. **하늘색에 가까워진다**: 맑은 날에는 푸른빛, 노을에는 주황빛, 안개 낀 날에는 회색빛.\n"
        "4. **대비가 약해진다**: 가장 밝은 곳과 어두운 곳의 차이가 줄어듭니다.\n\n"
        "**세 겹으로 단순화**: 풍경을 가까운 곳·중간·먼 곳 세 겹으로 나누고, 각 겹에 하나의 명도·채도 단계를 줍니다. 가까운 겹이 가장 어둡고 선명하며, 먼 겹이 가장 밝고 흐리고 푸릅니다.\n\n"
        "**같은 나무라도**: 가까운 나무는 선명한 초록, 먼 나무는 청회색입니다. 고유색이 같아도 거리에 따라 다른 색으로 칠해야 합니다.\n\n"
        "**점검**: 멀어질수록 밝고 흐리고 푸르게 단계가 이어지는가? 먼 겹 안의 대비가 약한가?"
    ),
    "why": "대기 원근은 선 원근(F04) 없이도 깊이를 만드는 가장 강력한 방법입니다. 풍경과 배경 일러스트(S 트랙)의 기본입니다.",
    "review": "산이나 빌딩이 겹겹이 보이는 사진에서 가까운 곳·중간·먼 곳의 색을 하나씩 찍어 명도와 채도 숫자를 비교해 보세요.",
    "steps": [
        ("1단계: 풍경을 가까운·중간·먼 세 겹으로 나눕니다.",
         layout(_g13_regions) + [arrow(*D((980, 980)), *D((980, 300)), ACCENT, 3)]),
        ("2단계: 먼 겹은 밝고 흐린 청회색, 가까운 겹은 어둡고 선명한 초록으로 양 끝을 먼저 정합니다.",
         layout(_g13_regions, {"far": _g13_regions[2]["example"], "near": _g13_regions[0]["example"]})),
        ("3단계: 중간 겹은 두 색의 사이로 칠해 단계가 고르게 이어지게 합니다.",
         layout(_g13_regions, examples(_g13_regions)) + check(700, 120)),
    ],
    "mistake": ("흔한 실수: 세 겹을 모두 같은 진한 초록으로 칠해 산들이 한 덩어리로 붙어 깊이가 사라진 예",
                layout(_g13_regions, {"near": hexc(130, 0.6, 0.45), "mid": hexc(130, 0.6, 0.45), "far": hexc(130, 0.6, 0.45)}) + cross(400, 200)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "세 겹의 산을 칠하세요: 가까운 산은 어둡고 선명한 초록, 중간 산은 탁한 청록, 먼 산은 밝고 흐린 청회색입니다. 멀어질수록 밝고 흐려야 합니다. " + SCORING_NOTE,
        "spec": cspec(_g13_regions, palette=_pal13, brush=40, relations=_rel13),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색 선택기로 거리가 다른 세 나무를 칠하세요. 모두 같은 초록 나무지만, 멀수록 밝고 흐리고 푸르게 바꿉니다. " + SCORING_NOTE,
        "spec": cspec(_i13_regions, free=True, brush=36,
                      relations=[rel("LIGHTER", "t_far", "t_mid", 0.08), rel("LIGHTER", "t_mid", "t_near", 0.08),
                                 rel("MORE_SATURATED", "t_near", "t_mid", 0.1), rel("MORE_SATURATED", "t_mid", "t_far", 0.08)]),
    },
    "demo": ["{n}번 겹"],
}

# =============================================================================================
# F06-14 색 보정과 대비
_g14_regions = [
    region("hero", "주인공(우산)", [(420, 300), (660, 300), (720, 440), (360, 440)], hexc(5, 0.85, 0.9), hue=hue(345, 20), saturation=rng(0.6, 1.0)),
    region("crowd_l", "왼쪽 군중", rect_poly(80, 420, 330, 900), hexc(220, 0.15, 0.5), saturation=rng(0.0, 0.3)),
    region("crowd_r", "오른쪽 군중", rect_poly(750, 420, 1000, 900), hexc(200, 0.15, 0.55), saturation=rng(0.0, 0.3)),
    region("street", "거리", rect_poly(80, 920, 1000, 1010), hexc(230, 0.12, 0.35), saturation=rng(0.0, 0.3)),
]
_pal14 = [hexc(5, 0.85, 0.9), hexc(220, 0.15, 0.5), hexc(200, 0.15, 0.55), hexc(230, 0.12, 0.35), hexc(50, 0.85, 0.95), hexc(140, 0.75, 0.7)]
_i14_regions = [
    region("window", "창문(초점)", rect_poly(440, 300, 640, 520), hexc(45, 0.6, 1.0), lightness=rng(0.82, 1.0)),
    region("wall_l", "왼쪽 벽", rect_poly(100, 200, 400, 900), hexc(230, 0.35, 0.3), lightness=rng(0.0, 0.45)),
    region("wall_r", "오른쪽 벽", rect_poly(680, 200, 980, 900), hexc(230, 0.35, 0.32), lightness=rng(0.0, 0.45)),
    region("door", "문", rect_poly(440, 600, 640, 900), hexc(25, 0.4, 0.35), lightness=rng(0.0, 0.5)),
]

LESSONS["F06-14"] = {
    "summary": "그림 전체의 색을 정리할 때는 '어디를 가장 먼저 보게 할 것인가'를 정하고, 그곳에 채도·명도 대비를 모읍니다. 나머지는 의도적으로 낮춰 주인공을 띄웁니다.",
    "skill": "초점에 채도·명도 대비를 집중시키고 나머지를 낮춰 시선을 유도하는 능력",
    "minutes": 20,
    "theory": (
        "### 색 보정과 대비 — 시선은 대비를 따라간다\n"
        "사람의 눈은 화면에서 **대비가 가장 큰 곳**을 먼저 봅니다. 대비는 세 가지입니다.\n"
        "- **명도 대비**: 가장 밝은 곳 옆의 가장 어두운 곳(가장 강함).\n"
        "- **채도 대비**: 탁한 색들 사이의 선명한 색 하나.\n"
        "- **색상 대비**: 보색끼리 맞닿는 곳(F06-05).\n\n"
        "**초점에 모으고 나머지는 낮춘다**: 그림이 산만하다면 대부분 모든 곳의 대비가 강하기 때문입니다. 초점 하나를 정하고,\n"
        "1. 초점에 가장 선명한 색(또는 가장 밝은 빛)을 두고\n"
        "2. 주변은 채도를 낮추거나 명도 범위를 좁힙니다.\n\n"
        "**디지털 보정 도구**: 완성 후 '색조/채도' 조정으로 배경 레이어의 채도를 낮추고, '레벨/커브'로 초점의 명도 대비를 키웁니다. 이 실습은 그 결과를 직접 색으로 만드는 연습입니다.\n\n"
        "**점검**: 그림을 흐리게 보거나 작게 줄였을 때 가장 먼저 눈이 가는 곳이 의도한 초점인가?"
    ),
    "why": "시선 유도는 일러스트, 만화 컷, 표지 디자인에서 이야기를 전달하는 핵심입니다. 같은 그림도 대비 배치만으로 전혀 다른 장면이 됩니다.",
    "review": "스튜디오에서 완성한 그림을 흑백과 저채도로 각각 보며, 초점에 가장 큰 명도·채도 대비가 있는지 확인해 보세요.",
    "steps": [
        ("1단계: 초점(빨간 우산)을 하나 정합니다.",
         layout(_g14_regions) + [arrow(*D((540, 140)), *D((540, 280)), ACCENT, 3)]),
        ("2단계: 초점에는 가장 선명한 색, 군중과 거리는 채도를 낮춘 회청색을 둡니다.",
         layout(_g14_regions, {"hero": _g14_regions[0]["example"]}) + swatches([r["example"] for r in _g14_regions[1:]], 640, 60, 40, 8, vertical=True)),
        ("3단계: 완성 후 작게 줄여 봐도 우산이 먼저 보이는지 확인합니다.",
         layout(_g14_regions, examples(_g14_regions)) + check(700, 120)),
    ],
    "mistake": ("흔한 실수: 군중 옷까지 선명한 노랑·초록으로 칠해 시선이 흩어지고 우산이 묻힌 예",
                layout(_g14_regions, {"hero": hexc(5, 0.85, 0.9), "crowd_l": hexc(50, 0.85, 0.95), "crowd_r": hexc(140, 0.75, 0.7), "street": hexc(230, 0.12, 0.35)}) + cross(400, 200)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "비 오는 거리 장면에서 빨간 우산만 선명하게 칠하고, 양쪽 군중과 거리는 채도가 낮은 회청색으로 칠하세요. 팔레트의 노랑·초록은 시선을 빼앗는 색입니다. " + SCORING_NOTE,
        "spec": cspec(_g14_regions, palette=_pal14, brush=40,
                      relations=[rel("MORE_SATURATED", "hero", "crowd_l", 0.4), rel("MORE_SATURATED", "hero", "crowd_r", 0.4)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 자유 색 선택기로 밤의 골목을 칠하세요. 초점은 불 켜진 창문(가장 밝음)이고, 벽과 문은 어둡게 눌러 명도 대비를 창문에 모읍니다. " + SCORING_NOTE,
        "spec": cspec(_i14_regions, free=True, brush=44,
                      relations=[rel("LIGHTER", "window", "wall_l", 0.45), rel("LIGHTER", "window", "door", 0.4)]),
    },
    "demo": ["{n}번 영역"],
}

# =============================================================================================
# F06-15 컬러 일러스트 종합
_g15_regions = [
    region("lit", "과일 밝은 면", ellipse_poly(470, 560, 130, 110), hexc(28, 0.75, 1.0), hue=hue(15, 45), lightness=rng(0.68, 0.92)),
    region("shade", "과일 그림자 면", [(612, 520), (700, 600), (640, 760), (520, 790), (596, 676)], hexc(5, 0.65, 0.55), hue=hue(330, 25), lightness=rng(0.3, 0.6)),
    region("cast", "바닥 그림자", ellipse_poly(700, 830, 200, 50), hexc(250, 0.3, 0.42), hue=hue(220, 290), lightness=rng(0.2, 0.55)),
    region("bg", "배경", rect_poly(80, 80, 1000, 380), hexc(195, 0.2, 0.7), hue=hue(160, 225), saturation=rng(0.08, 0.35)),
]
_pal15 = [hexc(28, 0.75, 1.0), hexc(5, 0.65, 0.55), hexc(250, 0.3, 0.42), hexc(195, 0.2, 0.7), hexc(0, 0.0, 0.2), hexc(110, 0.8, 0.8), hexc(28, 0.9, 0.6)]
_rel15 = [rel("LIGHTER", "lit", "shade", 0.2), rel("WARMER", "lit", "cast", 0.5), rel("MORE_SATURATED", "lit", "bg", 0.4)]

LESSONS["F06-15"] = {
    "summary": "명암 지도 → 고유색 바탕 → 광원색·그림자색 → 환경광 → 초점 대비 순서로, F06 전체를 한 장의 컬러 정물로 완성합니다.",
    "skill": "명암 구조 위에 고유색·광원색·환경광·대비를 순서대로 쌓아 컬러 일러스트를 완성하는 능력",
    "minutes": 45,
    "theory": (
        "### 컬러 일러스트 종합 — F06을 한 장에\n"
        "**순서**\n"
        "1. **명암 지도**(F05-14): 빛과 그림자 두 덩어리를 먼저 정합니다. 색은 명도 구조 위에 얹습니다.\n"
        "2. **팔레트 계획**(F06-04~07): 주인공 색 하나, 배경은 유사색이나 보색 쪽의 낮은 채도로.\n"
        "3. **바탕 레이어**(F06-10): 물체마다 고유색을 깝니다.\n"
        "4. **광원색과 그림자색**(F06-08): 밝은 면은 광원색 쪽으로, 그림자는 반대 온도 쪽으로 이동합니다. 그림자에 검정을 섞지 않습니다.\n"
        "5. **환경광**(F06-12): 바닥·배경 색을 그림자 쪽에 약하게 비춥니다.\n"
        "6. **대비 정리**(F06-14): 초점에 채도·명도 대비를 모으고 배경을 낮춥니다.\n\n"
        "**점검**: 흑백으로 봐도 명암 지도가 살아 있는가? 빛과 그림자의 온도가 다른가? 초점이 먼저 보이는가?\n\n"
        "**평가 안내**: 가이드 실습은 각 영역의 색 조건과 관계를 자동으로 측정합니다. 실물 컬러 정물(독립 실습)은 체크리스트로 점검합니다."
    ),
    "why": "트랙 전체의 색채 지식을 쓰는 첫 컬러 완성작입니다. 이후 인체·장면 트랙의 채색이 모두 이 순서를 따릅니다.",
    "review": "오늘 완성한 그림을 흑백으로 바꿔 명암 지도가 유지되는지, 그리고 채도를 낮춰 초점이 여전히 먼저 보이는지 확인하세요.",
    "steps": [
        ("1단계: 명암 지도와 팔레트를 정합니다(주인공 주황, 배경 탁한 청록).",
         layout(_g15_regions, {"shade": "#555555", "cast": "#555555"}) + swatches([r["example"] for r in _g15_regions], 640, 60, 40, 8, vertical=True)),
        ("2단계: 밝은 면은 따뜻한 주황, 그림자 면은 붉은 쪽으로 어둡게, 바닥 그림자는 차가운 보라로 칠합니다.",
         layout(_g15_regions, {k: v for k, v in examples(_g15_regions).items() if k != "bg"})),
        ("3단계: 배경을 낮은 채도로 칠해 과일이 초점이 되게 마무리합니다.",
         layout(_g15_regions, examples(_g15_regions)) + check(700, 560)),
    ],
    "mistake": ("흔한 실수: 그림자를 검정으로 칠하고 배경을 선명한 초록으로 칠해 과일이 탁하고 시선이 분산된 예",
                layout(_g15_regions, {"lit": hexc(28, 0.75, 1.0), "shade": "#202020", "cast": "#202020", "bg": hexc(110, 0.8, 0.8)}) + cross(400, 120)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "주황 과일 정물을 칠하세요: 밝은 면은 따뜻한 주황, 그림자 면은 붉은 쪽으로 어둡게, 바닥 그림자는 차가운 보라, 배경은 낮은 채도의 청록입니다. 팔레트의 검정과 선명한 초록은 쓰지 않습니다. " + SCORING_NOTE,
        "spec": cspec(_g15_regions, palette=_pal15, brush=36, relations=_rel15),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "실물 컬러 정물: 색이 다른 물건 2~3개를 한 방향의 빛 아래 놓고 디지털 채색으로 완성하세요(약 40분, 스튜디오에서 레이어 사용). 체크리스트로 스스로 점검합니다.",
        "spec": {"targetType": "RUBRIC_COMPOSITION", "checklistKo": [
            "명암 지도부터 시작해, 흑백으로 봐도 빛과 그림자 덩어리가 유지되는가",
            "밝은 면은 광원색 쪽으로, 그림자는 반대 온도 쪽으로 이동했는가(검정을 섞지 않음)",
            "바닥·주변 색이 그림자 쪽에 약하게 비치는가(환경광)",
            "가장 선명한 색과 가장 큰 명도 대비가 초점에 모였는가",
            "바탕·그림자·빛을 레이어로 나눠 칠했는가",
        ]},
    },
    "demo": ["{n}번 영역"],
}
