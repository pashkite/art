"""Authored content for track A05 (애니메이션과 독립 창작).

Animation principles are taught through motion computed from simple physics and kinematics, never
traced from an external picture: timing charts at a fixed frame rate, a bouncing ball under constant
gravity with a restitution factor, squash and stretch that keeps the area (rx * ry = r^2), a jump whose
flight is an exact parabola, a pendulum whose spacing follows simple harmonic motion (slow in / slow
out), in-betweens made by interpolating joint angles (arcs) instead of positions, follow-through as a
damped wave travelling down a chain, a walk cycle solved by two-link leg IK on the figure2d mannequin,
eyelids interpolated between open and closed curves, cloth as a wave travelling away from its
attachment, a shot timeline, thumbnail gestures, onion-skin clean-up, cel colours kept constant across
frames and the safe areas of a 16:9 frame. Objective exercises score those lines; a self-made animation
plan and the portfolio piece are self-checked (PRODUCT_SPEC §91). Exercise space 1080x1080, diagram
800x640.
"""

import math

import authored_a02 as A2
import authored_f06 as K
import figure2d as F
from authored_h03 import R1, check_at, cross_at, dots, dp, rubric, smooth, spec
from curriculum_geometry import ACCENT, GOOD, GUIDE, INK, WRONG

LINE_NOTE = "자동 평가: 목표선과의 편차와 길이 충족률(단원에서 정한 물리·타이밍 규칙으로 계산한 선 기준). 움직임의 연기와 매력은 자동 평가하지 않습니다."
rect = A2.rect


def oval(c, rx, ry, tilt=0.0, n=40):
    """Closed ellipse polyline; tilt in degrees (figure2d rotation)."""
    return F.ellipse(c, rx, ry, tilt, n)


def circle(c, r, n=36):
    return oval(c, r, r, 0.0, n)


def lerp(a, b, t):
    return (a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)


def tilt_along(v):
    """figure2d rotation that turns the ellipse's y axis to point along the velocity v."""
    return math.degrees(math.atan2(-v[0], v[1]))


LESSONS = {}

# ============================================================================================= A05-01 프레임과 타이밍
FPS = 24


def chart(x0, x1, y, n_draw, keys=(0, -1)):
    """A timing chart: the track line and one tick per drawing, evenly spaced (linear motion).
    Key ticks are long (above and below), in-between ticks short (below only)."""
    xs = [x0 + (x1 - x0) * i / (n_draw - 1) for i in range(n_draw)]
    keyset = {k % n_draw for k in keys}
    ticks = [R1([(x, y - 40), (x, y + 40)]) if i in keyset else R1([(x, y), (x, y + 30)]) for i, x in enumerate(xs)]
    return [R1([(x0, y), (x1, y)])] + ticks, xs


# 1/2 second on twos: 12 frames -> 7 drawings (frames 1,3,...,13); 1/4 second on twos -> 4 drawings
_slow01, _xs_slow01 = chart(160, 920, 330, 7)
_fast01, _xs_fast01 = chart(160, 920, 700, 4)
_slow01i, _ = chart(220, 860, 330, 5)     # 1/3 s on twos (8 frames -> 5 drawings)
_fast01i, _ = chart(120, 960, 700, 9)     # 2/3 s on twos (16 frames -> 9 drawings)
_balls01 = [circle((x, 250), 26) for x in _xs_slow01] + [circle((x, 620), 26) for x in _xs_fast01]
LESSONS["A05-01"] = {
    "summary": "애니메이션은 1초에 24장(24fps)을 보여 주는 착시입니다. 같은 거리를 몇 장으로 나누느냐(타이밍)가 속도를 정합니다. 장 수가 많으면 느리고, 적으면 빠릅니다. 타이밍 차트로 장 수와 간격을 미리 정합니다.",
    "skill": "프레임 수와 둘씩 찍기로 동작 시간을 계산해 타이밍 차트를 그리는 능력",
    "minutes": 20,
    "theory": (
        "### 프레임, 타이밍, 간격\n"
        "**프레임 속도**: 영화와 애니메이션은 보통 **24fps**(1초에 24장)입니다. 손그림 애니메이션은 같은 그림을 두 프레임씩 보여 주는 **둘씩 찍기(on twos)**를 많이 써서 1초에 12장만 그립니다.\n\n"
        "**타이밍 = 장 수**: 공이 왼쪽에서 오른쪽으로 가는 데 몇 프레임이 걸리는지가 타이밍입니다. 같은 거리라도\n"
        "- 12프레임(0.5초, 둘씩 찍기로 7장) → 차분한 이동\n"
        "- 6프레임(0.25초, 4장) → 빠른 이동\n\n"
        "**간격(spacing)**: 장과 장 사이의 거리입니다. 이 단원은 간격이 모두 같은 **등속 이동**만 다룹니다. 간격을 바꿔 속도 변화를 주는 법은 A05-05에서 배웁니다.\n\n"
        "**원화와 동화**: 동작의 시작과 끝처럼 중요한 장면이 **원화(키)**, 그 사이를 채우는 장이 **동화(인비트윈)**입니다.\n\n"
        "**타이밍 차트**: 원화 사이에 가로선을 긋고, 원화는 긴 눈금, 동화는 짧은 눈금으로 표시합니다. 차트만 보고도 장 수와 간격을 알 수 있습니다.\n\n"
        "**계산**: 장 수 = 프레임 수 ÷ 2 + 1 (둘씩 찍기, 시작과 끝 포함). 0.5초 = 12프레임 → 7장.\n\n"
        "**앱에서**: 스튜디오의 애니메이션 모드에서 FPS를 정하고 프레임을 추가하며, 이전·다음 프레임 겹쳐 보기(어니언스킨)로 간격을 확인합니다."
    ),
    "why": "타이밍은 움직임의 무게와 감정을 정합니다. 같은 그림도 장 수만 바꾸면 굼뜬 동작이 되거나 날랜 동작이 됩니다.",
    "review": "좋아하는 애니메이션의 짧은 동작(손 흔들기 등)을 프레임 단위로 넘겨 보며 몇 장으로 그려졌는지 세어 보세요.",
    "steps": [
        ("1단계: 원화 두 장(시작·끝) 사이에 가로선을 긋고 긴 눈금으로 원화를 표시합니다.", dp([_slow01[0], _slow01[1], _slow01[-1]], GOOD, 4)),
        ("2단계: 0.5초(12프레임, 둘씩 찍기)는 7장이므로 동화 눈금 5개를 같은 간격으로 넣습니다.", dp(_slow01, GOOD, 4) + dp(_balls01[:7], GUIDE, 2)),
        ("3단계: 같은 거리를 0.25초에 가면 4장뿐이라 간격이 넓어지고 빨라 보입니다.", dp(_slow01, INK, 3) + dp(_fast01, GOOD, 4) + dp(_balls01, GUIDE, 2) + check_at(1000, 120)),
    ],
    "mistake": ("흔한 실수: 빠른 동작인데 장 수를 많이 넣어 간격이 촘촘해져 느리게 보이는 예",
                dp([R1([(160, 700), (920, 700)])] + [R1([(160 + 760 * i / 15, 700), (160 + 760 * i / 15, 730)]) for i in range(16)], WRONG, 3)
                + dp([circle((160 + 760 * i / 15, 620), 26) for i in range(16)], GUIDE, 1) + cross_at(1000, 120)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "타이밍 차트 두 개를 그으세요. 위: 0.5초(12프레임, 둘씩 찍기 = 7장) — 가로선과 같은 간격의 눈금 7개(양 끝 원화는 길게). 아래: 같은 거리를 0.25초(4장) — 가로선과 눈금 4개. " + LINE_NOTE,
        "spec": spec(_slow01 + _fast01, [], tol=20.0, key_points=[(160, 330), (920, 330), (160, 700), (920, 700)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 위에는 1/3초(8프레임, 둘씩 찍기 = 5장) 차트를 x 220~860에, 아래에는 2/3초(16프레임 = 9장) 차트를 x 120~960에 그리세요(회색 점이 각 차트의 양 끝). 원화 눈금은 길게, 동화 눈금은 짧게. " + LINE_NOTE,
        "spec": spec(_slow01i + _fast01i, [R1([(220, 330), (221, 330)]), R1([(860, 330), (861, 330)]), R1([(120, 700), (121, 700)]), R1([(960, 700), (961, 700)])], tol=22.0),
    },
    "demo": ["느린 차트 선"] + [f"느린 차트 {i + 1}장" for i in range(7)] + ["빠른 차트 선"] + [f"빠른 차트 {i + 1}장" for i in range(4)],
}

# ============================================================================================= A05-02 공 튀기기


def bounce(x0, apex_y, ground_y, r, e, fall_frames, vx, n_bounces, dense=6):
    """A ball dropped from rest at apex_y (centre) moving with constant vx; restitution e per contact.
    Returns (path, frames, apexes, contacts): the centre path, centre positions at every frame,
    apex points and contact points. Gravity is chosen so the first fall takes fall_frames frames."""
    h0 = (ground_y - r) - apex_y
    g = 2 * h0 / fall_frames ** 2
    contact_y = ground_y - r
    segs = [(0.0, 0.0, fall_frames)]   # (t_start, v_up at start, duration)
    t, v = fall_frames, g * fall_frames
    for _ in range(n_bounces):
        v *= e
        dur = 2 * v / g
        segs.append((t, v, dur))
        t += dur
    total = t

    def pos(tt):
        for k, (ts, vu, dur) in enumerate(segs):
            if tt <= ts + dur + 1e-9 or k == len(segs) - 1:
                s = tt - ts
                if k == 0:
                    return (x0 + vx * tt, apex_y + 0.5 * g * s * s)
                return (x0 + vx * tt, contact_y - (vu * s - 0.5 * g * s * s))
        return None

    path = [pos(total * i / (int(total) * dense)) for i in range(int(total) * dense + 1)]
    frames = [pos(float(f)) for f in range(0, int(total) + 1)]
    apexes = [(x0, apex_y)] + [(x0 + vx * (ts + vu / g), contact_y - vu * vu / (2 * g)) for ts, vu, dur in segs[1:]]
    contacts = [(x0 + vx * (ts + dur), contact_y) for ts, vu, dur in segs[:-1]]
    return path, frames, apexes, contacts, g


_G02 = 900
_path02, _frames02, _apex02, _cont02, _g02 = bounce(120, 180, _G02, 36, 0.7, 7.0, 30.0, 2)
_path02i, _frames02i, _apex02i, _cont02i, _ = bounce(960, 300, 880, 30, 0.82, 6.0, -26.0, 2)
_ground02 = R1([(40, _G02), (1040, _G02)])
_ground02i = R1([(40, 880), (1040, 880)])
LESSONS["A05-02"] = {
    "summary": "공 튀기기는 애니메이션의 첫 과제입니다. 공은 포물선을 그리며 떨어지고, 바닥에 닿을 때마다 에너지를 잃어 다음 높이가 낮아집니다. 위에서는 간격이 촘촘하고(느림), 바닥 근처에서는 넓습니다(빠름).",
    "skill": "튈 때마다 낮아지는 포물선 경로와 높이에 따른 간격 변화를 그리는 능력",
    "minutes": 25,
    "theory": (
        "### 중력이 만드는 경로와 간격\n"
        "**포물선**: 공중의 공은 중력만 받으므로 경로가 **포물선**입니다. 옆으로 가는 속도는 일정하고, 위아래 속도만 바뀝니다.\n\n"
        "**바닥에서는 뾰족하게**: 공은 바닥에서 순간적으로 방향을 바꿉니다. 경로의 아래쪽은 둥글지 않고 **뾰족한 꼭짓점**입니다. 위쪽(정점)은 둥급니다.\n\n"
        "**높이가 줄어든다**: 튈 때마다 에너지를 잃습니다. 튀어 오르는 속도가 70%로 줄면 높이는 약 **절반(0.7² ≈ 0.49)**으로 줄고, 공중에 있는 시간도 70%로 줄어듭니다. 그래서 다음 포물선은 낮고 **좁습니다**.\n\n"
        "**간격**: 정점 근처에서는 공이 느려 프레임 간격이 촘촘하고, 바닥 근처에서는 빨라 간격이 넓습니다. 정점에 장을 더 넣고 바닥 근처는 적게 넣는 것이 이 원리입니다.\n\n"
        "**재질**: 탱탱볼은 많이 튀고(높이 감소 적음), 볼링공은 거의 튀지 않습니다. 높이 감소율로 무게와 재질을 표현합니다."
    ),
    "why": "공 튀기기에는 타이밍, 간격, 호, 무게가 모두 들어 있습니다. 이것을 정확히 그리면 다른 모든 동작의 기초가 됩니다.",
    "review": "실제 공을 떨어뜨려 휴대폰으로 슬로 모션 촬영하고, 정점과 바닥에서 공이 얼마나 다르게 움직이는지 프레임으로 확인하세요.",
    "steps": [
        ("1단계: 바닥선과 시작 위치를 정하고 첫 포물선(떨어지는 반쪽)을 그립니다.", dp([_ground02], INK, 3) + dp([_path02[:43]], GOOD, 4) + dp([circle(_apex02[0], 36)], GUIDE, 2)),
        ("2단계: 튈 때마다 높이가 약 절반으로 줄고 폭도 좁아지는 포물선을 잇습니다. 바닥은 뾰족하게.", dp([_ground02], INK, 3) + dp([_path02], GOOD, 4) + dots(_cont02)),
        ("3단계: 프레임마다 공을 놓아 정점은 촘촘하고 바닥 근처는 넓은 간격을 확인합니다.", dp([_ground02], INK, 3) + dp([_path02], GUIDE, 2) + dp([circle(p, 36) for p in _frames02], GOOD, 2) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 바닥에서 경로가 둥글게 돌고 높이가 줄지 않아 공이 영원히 같은 높이로 튀는 예",
                dp([_ground02], INK, 3) + dp([R1([(120 + 8 * i, 522 - 342 * math.cos(2 * math.pi * i / 40)) for i in range(106)])], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "공 튀기기 경로를 그으세요: 시작 위치에서 떨어져 바닥에서 뾰족하게 꺾이고, 튈 때마다 높이가 약 절반으로 줄어드는 포물선 세 개. 그리고 시작 위치와 두 정점에 공(원)을 그리세요. " + LINE_NOTE,
        "spec": spec([_path02] + [circle(p, 36) for p in _apex02], [_ground02], tol=24.0, key_points=[_apex02[0]] + _cont02),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 더 잘 튀는 탱탱볼(튀는 속도 82% 유지)이 오른쪽 회색 점에서 왼쪽으로 튀는 경로를 그리세요. 높이는 매번 약 2/3로 줄어듭니다. 시작과 두 정점에 공을 그리세요. " + LINE_NOTE,
        "spec": spec([_path02i] + [circle(p, 30) for p in _apex02i], [_ground02i, R1([_apex02i[0], (_apex02i[0][0] + 1, _apex02i[0][1])])], tol=26.0),
    },
    "demo": ["튀는 경로", "시작 공", "두 번째 정점 공", "세 번째 정점 공"],
}

# ============================================================================================= A05-03 늘이기와 찌그러뜨리기


def squash_ball(c, r, k, v=(0.0, 1.0)):
    """A ball stretched by k along v (k > 1 stretch, k < 1 squash); area kept: rx * ry = r^2."""
    return oval(c, r / k, r * k, tilt_along(v))


_G03, _r03 = 900, 60
_st03 = 1.35   # falling stretch
_sq03 = 1 / 1.5   # contact squash (wider by 1.5)
_shapes03 = [
    circle((200, 220), _r03),
    squash_ball((420, 560), _r03, _st03, (220, 340)),
    oval((640, _G03 - _r03 * _sq03), _r03 / _sq03, _r03 * _sq03),
    squash_ball((860, 560), _r03, 1.25, (220, -290)),
]
_path03 = R1([(200, 220), (420, 560), (640, _G03 - _r03 * _sq03), (860, 560), (980, 330)])
_G03i, _r03i = 880, 72
_shapes03i = [
    circle((880, 210), _r03i),
    squash_ball((650, 520), _r03i, 1.5, (-230, 310)),
    oval((430, _G03i - _r03i / 1.8), _r03i * 1.8, _r03i / 1.8),
    squash_ball((210, 520), _r03i, 1.35, (-220, -290)),
]
LESSONS["A05-03"] = {
    "summary": "빠르게 움직이는 공은 움직이는 방향으로 늘어나고, 바닥에 부딪히는 순간 납작하게 찌그러집니다. 이때 부피(면적)는 그대로 유지해야 합니다. 늘어나면 가늘어지고, 찌그러지면 넓어집니다.",
    "skill": "면적을 유지하며 속도 방향으로 늘이고 충돌 순간 찌그러뜨리는 능력",
    "minutes": 20,
    "theory": (
        "### 늘이기와 찌그러뜨리기 (Squash & Stretch)\n"
        "**늘이기**: 빠르게 떨어지는 공은 **움직이는 방향으로 길쭉하게** 그립니다. 실제로 사람 눈과 카메라에는 빠른 물체가 번져 보이는데, 이것을 형태로 표현한 것입니다.\n\n"
        "**찌그러뜨리기**: 바닥에 닿는 순간 공은 **납작하고 넓게** 됩니다. 충격과 탄력이 느껴집니다.\n\n"
        "**부피 유지가 핵심**: 늘어난 만큼 가늘어지고, 납작해진 만큼 넓어집니다. 타원의 가로 반지름 × 세로 반지름 = 원래 반지름²으로 계산하면 정확합니다. 1.5배 넓어지면 높이는 1/1.5입니다. 부피가 변하면 공이 부풀거나 쪼그라드는 것처럼 보입니다.\n\n"
        "**방향**: 늘이는 축은 **속도 방향**(경로의 접선)입니다. 비스듬히 떨어지면 비스듬히 늘어납니다.\n\n"
        "**정점에서는 원래 모양**: 가장 느린 정점에서는 늘이지 않습니다.\n\n"
        "**재질에 따라 정도를 조절**: 물풍선은 크게, 볼링공은 거의 변하지 않습니다. 얼굴·몸에도 같은 원리를 씁니다(놀람에 늘어나고 착지에 찌그러짐)."
    ),
    "why": "늘이기와 찌그러뜨리기는 딱딱한 그림에 탄력과 무게를 줍니다. 디즈니의 12원칙 중 가장 먼저 배우는 원리입니다.",
    "review": "물을 넣은 풍선이나 말랑한 공을 바닥에 떨어뜨려 슬로 모션으로 찍고, 찌그러질 때 옆으로 얼마나 퍼지는지 관찰하세요.",
    "steps": [
        ("1단계: 정점의 공은 원래 원입니다. 경로를 따라 떨어지는 위치를 정합니다.", dp([_path03], GUIDE, 2) + dp([_shapes03[0]], GOOD, 4)),
        ("2단계: 떨어지는 공은 속도 방향으로 1.35배 늘이고 그만큼 가늘게 합니다.", dp([_path03], GUIDE, 2) + dp(_shapes03[:2], GOOD, 4)),
        ("3단계: 바닥에 닿는 순간 1.5배 넓고 1/1.5 높이로 찌그러뜨린 뒤, 튀어 오를 때 다시 늘입니다.",
         dp([_path03, R1([(40, _G03), (1040, _G03)])], GUIDE, 2) + dp(_shapes03, GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 찌그러뜨릴 때 넓히지 않고 높이만 줄여 공이 쪼그라들어(부피 감소) 보이는 예",
                dp([R1([(40, _G03), (1040, _G03)])], GUIDE, 2) + dp([oval((640, _G03 - 30), 60, 30), circle((200, 220), 60)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 경로를 따라 공 네 장을 그으세요: 정점의 원, 떨어지며 진행 방향(비스듬히)으로 1.35배 늘어난 공, 바닥에서 1.5배 넓고 납작해진 공, 튀어 오르며 다시 늘어난 공. 늘이고 찌그러뜨려도 면적은 같게. " + LINE_NOTE,
        "spec": spec(_shapes03, [_path03, R1([(40, _G03), (1040, _G03)])], tol=20.0, key_points=[(200, 220), (420, 560), (640, _G03 - _r03 * _sq03), (860, 560)]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 더 말랑한 큰 공(반지름 72)이 오른쪽에서 왼쪽으로 튀는 네 장을 그리세요: 정점 원(880, 210), 떨어지며 진행 방향으로 1.5배 늘어난 공(650, 520), 바닥에서 1.8배 넓어진 공(x 430), 튀어 오르며 진행 방향으로 1.35배 늘어난 공(210, 520). 면적은 같게. " + LINE_NOTE,
        "spec": spec(_shapes03i, [R1([(40, _G03i), (1040, _G03i)])], tol=22.0),
    },
    "demo": ["정점의 공", "늘어난 공", "찌그러진 공", "다시 늘어난 공"],
}

# ============================================================================================= A05-04 예비 동작


def sack(c, w, h, base_y=None):
    """A flour-sack character body: a rounded box of half-width w, half-height h (area kept by the caller)."""
    cx, cy = c
    if base_y is not None:
        cy = base_y - h
    pts = [(cx - w, cy + h), (cx + w, cy + h), (cx + w * 0.92, cy - h * 0.55), (cx + w * 0.5, cy - h), (cx - w * 0.5, cy - h), (cx - w * 0.92, cy - h * 0.55)]
    return R1(smooth(pts + [pts[0]], 6))


_G04, _W04, _H04 = 860, 70, 80     # ground, rest half-width and half-height of the sack
_take04, _land04 = (380, _G04 - _H04 * 1.3), (790, _G04 - _H04 * 1.3)   # body centre when the stretched sack leaves / meets the ground
_apex04 = (560, 250)


def jump_path(start, crouch, take, apex, land, absorb, end):
    """Body-centre path: a smooth dip (anticipation), an exact parabola from take-off to landing through
    the apex, then a smooth landing dip that settles."""
    a = (take[1] - apex[1]) / ((take[0] - apex[0]) ** 2)
    b = (land[1] - apex[1]) / ((land[0] - apex[0]) ** 2)
    up = [(take[0] + (apex[0] - take[0]) * i / 20, apex[1] + a * (take[0] + (apex[0] - take[0]) * i / 20 - apex[0]) ** 2) for i in range(21)]
    down = [(apex[0] + (land[0] - apex[0]) * i / 20, apex[1] + b * (apex[0] + (land[0] - apex[0]) * i / 20 - apex[0]) ** 2) for i in range(1, 21)]
    pre = smooth([start, crouch, take], 8)[:-1]
    post = smooth([land, absorb, end], 8)[1:]
    return R1(pre + up + down + post)


_path04 = jump_path((120, _G04 - _H04), (220, _G04 - _H04 / 1.3), _take04, _apex04, _land04, (880, _G04 - _H04 / 1.25), (960, _G04 - _H04))
_crouch04 = sack((220, 0), _W04 * 1.3, _H04 / 1.3, _G04)     # anticipation: squashed, area kept
_stretch04 = sack(_take04, _W04 / 1.3, _H04 * 1.3)            # take-off: stretched
_rest04 = sack((120, 0), _W04, _H04, _G04)
_land04s = sack((880, 0), _W04 * 1.25, _H04 / 1.25, _G04)
# I: an overhand throw — hand path around the shoulder: pulled back (anticipation, arm bent), then a long forward arc
_sh04i = (560, 520)


def arc_pts(c, r, a0, a1, n=30):
    """Arc in figure2d angles (0 down, 90 +x, 180 up)."""
    return [F.add(c, a0 + (a1 - a0) * i / n, r) for i in range(n + 1)]


_back04i = R1(arc_pts(_sh04i, 230, 20, -150, 30))     # from the hand hanging forward, back and up behind (anticipation)
_throw04i = R1(arc_pts(_sh04i, 330, -150, -300, 40))   # big forward arc over the top to the front
LESSONS["A05-04"] = {
    "summary": "큰 동작 앞에는 반대 방향의 작은 동작(예비 동작)이 있습니다. 뛰기 전에 웅크리고, 던지기 전에 팔을 뒤로 젖힙니다. 예비 동작은 힘을 모으는 모습을 보여 주고, 관객이 다음 동작을 미리 알게 합니다.",
    "skill": "주 동작 반대 방향으로 힘을 모으는 예비 동작과 경로를 설계하는 능력",
    "minutes": 25,
    "theory": (
        "### 예비 동작 (Anticipation)\n"
        "**반대로 먼저**: 위로 뛰려면 먼저 **아래로** 웅크립니다. 앞으로 던지려면 먼저 **뒤로** 젖힙니다. 실제로 근육이 힘을 모으는 과정이고, 관객에게는 '곧 무언가 한다'는 신호입니다.\n\n"
        "**밀가루 자루 연습**: 팔다리 없는 자루로 연습하면 원리만 보입니다.\n"
        "- **서 있음**: 원래 모양.\n"
        "- **예비(웅크림)**: 낮고 넓게 찌그러짐(A05-03처럼 면적 유지).\n"
        "- **도약**: 위로 길게 늘어남.\n"
        "- **공중**: 몸의 중심은 **정확한 포물선**을 그립니다(A05-02).\n"
        "- **착지**: 다시 찌그러지며 충격을 흡수하고(후속 동작) 원래대로.\n\n"
        "**크기와 시간**: 예비 동작이 클수록 다음 동작이 강해 보입니다. 예비 동작은 주 동작보다 **천천히**(장 수 많게), 주 동작은 **빠르게** 합니다.\n\n"
        "**경로로 확인**: 몸 중심의 경로를 그리면 예비 동작은 주 경로 앞의 **반대 방향 작은 굴곡**으로 보입니다."
    ),
    "why": "예비 동작이 없으면 움직임이 갑자기 튀어나와 힘이 없어 보이고, 관객이 동작을 놓칩니다.",
    "review": "제자리 뛰기를 휴대폰으로 찍고, 뛰기 직전에 몸이 얼마나 내려가는지 프레임 단위로 확인하세요.",
    "steps": [
        ("1단계: 서 있는 자루에서 시작해, 뛰기 전에 낮고 넓게 웅크립니다(예비 동작).", dp([R1([(40, _G04), (1040, _G04)])], INK, 3) + dp([_rest04], GUIDE, 2) + dp([_crouch04], GOOD, 4)),
        ("2단계: 위로 길게 늘어나며 도약하고, 몸 중심은 포물선을 그립니다.", dp([R1([(40, _G04), (1040, _G04)]), _rest04, _crouch04], GUIDE, 2) + dp([_stretch04, _path04], GOOD, 4)),
        ("3단계: 착지에서 다시 찌그러져 충격을 받고 원래대로 섭니다. 경로 앞의 아래 굴곡이 예비 동작입니다.",
         dp([R1([(40, _G04), (1040, _G04)]), _rest04, _stretch04], GUIDE, 2) + dp([_path04, _crouch04, _land04s], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 웅크림 없이 서 있는 자세에서 바로 솟아올라 힘이 없고 갑작스러운 점프",
                dp([R1([(40, _G04), (1040, _G04)]), _rest04], GUIDE, 2) + dp([R1(smooth([(140, 780), (330, 420), (560, 250), (790, 560), (960, 780)], 8))], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "자루 점프를 그으세요: 몸 중심 경로(앞쪽의 아래 굴곡 → 포물선 → 착지 굴곡), 웅크린 자루(낮고 넓게), 도약하는 자루(위로 길게). " + LINE_NOTE,
        "spec": spec([_path04, _crouch04, _stretch04], [R1([(40, _G04), (1040, _G04)]), _rest04], tol=24.0, key_points=[(220, _G04 - _H04 / 1.3), _take04, _apex04, _land04]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 위에서 던지기의 손 경로를 그리세요. 회색 몸의 어깨(몸통 선 위 끝)가 중심입니다. 앞에 내린 손이 예비 동작으로 뒤로 젖혀 올라가는 작은 호(반지름 약 230), 이어서 머리 위를 지나 앞 아래로 크게 휘두르는 호(반지름 약 330). " + LINE_NOTE,
        "spec": spec([_back04i, _throw04i], [R1([_sh04i, (_sh04i[0] - 20, _sh04i[1] + 330)]), circle((_sh04i[0] + 10, _sh04i[1] - 110), 70)], tol=26.0),
    },
    "demo": ["몸 중심 경로", "웅크린 자루", "도약하는 자루"],
}

# ============================================================================================= A05-05 느려짐과 빨라짐


def pendulum(pivot, length, amp, n):
    """Simple harmonic swing from -amp to +amp over n intervals: theta = -amp * cos(pi * i / n).
    Returns rods (pivot -> bob) and the bob arc. Angles measured from straight down."""
    rods, bobs = [], []
    for i in range(n + 1):
        th = -amp * math.cos(math.pi * i / n)
        b = F.add(pivot, th, length)
        rods.append(R1([pivot, b]))
        bobs.append(b)
    arc = R1([F.add(pivot, -amp + 2 * amp * k / 40, length) for k in range(41)])
    return rods, bobs, arc


_piv05 = (540, 120)
_rods05, _bobs05, _arc05 = pendulum(_piv05, 640, 42, 6)
_piv05i = (560, 160)
_rods05i, _bobs05i, _arc05i = pendulum(_piv05i, 520, 50, 4)
LESSONS["A05-05"] = {
    "summary": "물체는 갑자기 출발하거나 멈추지 않습니다. 출발할 때 천천히 빨라지고(느리게 시작), 멈출 때 천천히 느려집니다(느리게 끝). 시계추는 양 끝에서 촘촘하고 가운데에서 넓은 간격으로 이 원리를 보여 줍니다.",
    "skill": "양 끝은 촘촘하고 가운데는 넓은 간격으로 느려짐·빨라짐을 배치하는 능력",
    "minutes": 20,
    "theory": (
        "### 느리게 시작, 느리게 끝 (Slow in & Slow out)\n"
        "**간격이 속도**: 같은 시간 간격(프레임)마다 그린 장 사이가 넓으면 빠르고, 좁으면 느립니다(A05-01).\n\n"
        "**시계추**: 추는 양 끝에서 잠깐 멈췄다가 가운데(가장 낮은 곳)에서 가장 빠릅니다. 그래서 프레임 간격이 **양 끝은 촘촘, 가운데는 넓게** 됩니다. 각도는 cos 곡선을 따릅니다: 6칸으로 나누면 끝 칸은 가운데 칸의 약 4분의 1입니다.\n\n"
        "**동화 넣는 법**: 원화 두 장의 **가운데**가 아니라 **원화 쪽으로 치우쳐서** 동화를 넣습니다. 이것을 '원화 쪽으로 몰기(favoring)'라 합니다. 타이밍 차트에서는 눈금이 원화 쪽으로 모입니다.\n\n"
        "**언제 쓰나**: 대부분의 자연스러운 움직임(고개 돌리기, 팔 들기)은 양쪽 모두 느리게. 떨어지는 물체는 시작만 느리고 끝은 빠르며(충돌), 튕겨 나가는 물체는 시작이 빠르고 끝만 느립니다.\n\n"
        "**같은 간격은 기계적**: 모든 간격이 같으면 로봇처럼 보입니다. 기계를 표현할 때만 일부러 씁니다."
    ),
    "why": "간격 조절만으로 같은 원화가 부드럽게도, 딱딱하게도 됩니다. 움직임에 생명을 주는 가장 쉬운 방법입니다.",
    "review": "줄에 열쇠를 매달아 흔들고, 끝에서 멈추는 순간과 가운데를 지나는 순간의 속도 차이를 눈으로 느껴 보세요.",
    "steps": [
        ("1단계: 받침점에서 추가 흔들리는 호와 양 끝(원화) 두 줄을 그립니다.", dp([_arc05], GUIDE, 2) + dp([_rods05[0], _rods05[-1]], GOOD, 4) + dots([_piv05])),
        ("2단계: 가장 낮은 가운데 줄(중간 원화)을 넣습니다.", dp([_arc05], GUIDE, 2) + dp([_rods05[0], _rods05[3], _rods05[-1]], GOOD, 4) + dots([_piv05])),
        ("3단계: 동화는 양 끝 쪽으로 몰아 촘촘하게, 가운데는 넓게 넣습니다.", dp([_arc05], GUIDE, 2) + dp(_rods05, GOOD, 3) + dp([circle(b, 22) for b in _bobs05], GOOD, 2) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 동화를 같은 각도 간격으로 넣어 추가 기계처럼 일정한 속도로 움직이는 예",
                dp([_arc05], GUIDE, 2) + dp([R1([_piv05, F.add(_piv05, -42 + 14 * i, 640)]) for i in range(7)], WRONG, 3) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "시계추 한 번 흔들림을 6칸으로 그으세요: 추가 지나는 호, 그리고 받침점에서 뻗은 줄 7개. 양 끝(원화) 근처는 촘촘하게, 가운데는 넓게. " + LINE_NOTE,
        "spec": spec([_arc05] + _rods05, [], tol=20.0, key_points=[_piv05, _bobs05[0], _bobs05[-1]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 회색 점에 매단 더 짧은 램프(길이 520)가 50° 양쪽으로 흔들리는 한 번을 4칸으로 그리세요: 호와 줄 5개, 양 끝 촘촘·가운데 넓게. " + LINE_NOTE,
        "spec": spec([_arc05i] + _rods05i, [R1([_piv05i, (_piv05i[0] + 1, _piv05i[1])])], tol=22.0),
    },
    "demo": ["추의 호"] + [f"{i + 1}번 프레임 줄" for i in range(7)],
}

# ============================================================================================= A05-06 호를 그리는 움직임


def two_link(base, a_len, b_len, a_ang, b_ang):
    mid = F.add(base, a_ang, a_len)
    return [base, mid, F.add(mid, b_ang, b_len)]


def swing(base, a_len, b_len, a0, a1, b0, b1, ts):
    """In-betweens made by interpolating the joint angles (not the positions): the end point moves on arcs.
    a0 -> a1 and b0 -> b1 are interpolated linearly as written, so the caller picks the way round."""
    arms = [two_link(base, a_len, b_len, a0 + (a1 - a0) * t, b0 + (b1 - b0) * t) for t in ts]
    path = [two_link(base, a_len, b_len, a0 + (a1 - a0) * k / 40, b0 + (b1 - b0) * k / 40)[2] for k in range(41)]
    return arms, R1(path)


_S06 = (540, 700)
_keys06, _ = swing(_S06, 230, 210, -115, -245, -140, -220, (0.0, 1.0))
_mids06, _arc06 = swing(_S06, 230, 210, -115, -245, -140, -220, (0.25, 0.5, 0.75))
_body06 = [rect(430, 700, 650, 1000), circle((540, 600), 70)]
_Hip06i = (360, 420)
_keys06i, _ = swing(_Hip06i, 240, 230, -30, 110, -45, 100, (0.0, 1.0))
_mids06i, _arc06i = swing(_Hip06i, 240, 230, -30, 110, -45, 100, (0.5,))
_wrong06 = lerp(_keys06[0][2], _keys06[1][2], 0.5)
LESSONS["A05-06"] = {
    "summary": "살아 있는 것의 움직임은 직선이 아니라 호를 그립니다. 팔은 어깨를 중심으로 돌기 때문에 손끝이 원호를 따라갑니다. 동화를 두 원화의 위치 가운데에 찍지 말고, 관절 각도를 나눠 호 위에 놓습니다.",
    "skill": "관절 각도를 나눠 동화를 만들어 끝점이 호를 따라가게 하는 능력",
    "minutes": 20,
    "theory": (
        "### 호 (Arcs)\n"
        "**관절은 회전한다**: 팔·다리·고개는 관절을 중심으로 **회전**합니다. 그래서 손끝, 발끝, 코끝은 직선이 아니라 **호**를 그립니다.\n\n"
        "**흔한 함정 — 위치의 가운데**: 원화 A의 손과 원화 B의 손 **위치의 가운데**에 동화의 손을 찍으면, 손이 직선으로 움직여 팔이 짧아지거나 꺾여 보입니다.\n\n"
        "**올바른 방법 — 각도의 가운데**: 어깨 각도와 팔꿈치 각도를 각각 반씩 돌립니다. 그러면 팔 길이가 유지되고 손은 자연스럽게 호 위에 놓입니다.\n\n"
        "**호를 먼저 그린다**: 원화 두 장의 손끝을 잇는 **호를 연하게 먼저 그리고**, 동화를 그 위에 배치합니다(A05-05의 간격 조절도 이 호 위에서).\n\n"
        "**경로 점검**: 어니언스킨(이전·다음 프레임 겹쳐 보기)으로 손끝, 코끝 같은 한 점을 프레임마다 따라가 보세요. 매끄러운 호가 아니면 튀어 보입니다."
    ),
    "why": "호를 벗어난 동화는 움직임을 떨리고 기계적으로 만듭니다. 호만 지켜도 동작이 부드러워집니다.",
    "review": "팔을 크게 흔드는 모습을 촬영해 손끝 위치를 프레임마다 점으로 찍고, 점들이 호를 이루는지 확인하세요.",
    "steps": [
        ("1단계: 원화 두 장 — 왼쪽 위로 든 팔과 오른쪽 위로 든 팔. 어깨는 고정입니다.", dp(_body06, GUIDE, 2) + dp(_keys06, GOOD, 4) + dots([_S06])),
        ("2단계: 어깨·팔꿈치 각도를 반씩 돌린 중간 동화 — 팔이 똑바로 위를 향하고 길이는 그대로입니다.", dp(_body06, GUIDE, 2) + dp(_keys06, INK, 3) + dp([_mids06[1]], GOOD, 4)),
        ("3단계: 손끝이 지나는 호를 그리고 나머지 동화도 호 위에 놓습니다.", dp(_body06, GUIDE, 2) + dp(_keys06, INK, 3) + dp(_mids06 + [_arc06], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 두 손 위치의 가운데에 손을 찍어 손이 직선으로 움직이고 팔이 짧아진 동화",
                dp(_body06, GUIDE, 2) + dp(_keys06, INK, 3) + dp([R1([_keys06[0][2], _keys06[1][2]]), R1([_S06, _wrong06])], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 원화 두 장(어깨 고정) 사이에 손끝이 지나는 호를 긋고, 관절 각도를 1/4, 1/2, 3/4만큼 돌린 동화 팔 세 개(어깨-팔꿈치-손)를 그리세요. 팔 길이는 원화와 같게. " + LINE_NOTE,
        "spec": spec([_arc06] + _mids06, _keys06 + _body06, tol=22.0, key_points=[_S06, _keys06[0][2], _keys06[1][2]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 회색 원화 두 장(뒤로 뺀 다리 → 앞으로 높이 찬 다리, 엉덩이 고정) 사이에 발목이 지나는 호와 가운데 동화 다리(엉덩이-무릎-발목) 하나를 그리세요. " + LINE_NOTE,
        "spec": spec([_arc06i] + _mids06i, _keys06i, tol=24.0),
    },
    "demo": ["손끝의 호", "1/4 동화 팔", "가운데 동화 팔", "3/4 동화 팔"],
}

# ============================================================================================= A05-07 후속 동작


def lag_chain(base, n, seg, rest, swing_dir, amp, t, lag=1.5, omega=math.pi / 6, tau=7.0, grow=0.25):
    """Follow-through after a sudden stop at t = 0: segment k starts swinging lag*k frames after the one
    before it (the stop travels down the chain), as a damped oscillation; before that it keeps its
    rest (trailing) angle. Angles in figure2d convention; swing_dir = +1 or -1."""
    pts, p = [base], base
    for k in range(n):
        tk = t - lag * k
        a = rest + (swing_dir * amp * (1 + grow * k) * math.exp(-tk / tau) * math.sin(omega * tk) if tk > 0 else 0.0)
        p = F.add(p, a, seg)
        pts.append(p)
    return R1(pts)


_G07 = 860
_X07 = (200, 540, 880)
_T07 = (2.0, 5.0, 8.0)
_blocks07 = [rect(x - 90, _G07 - 130, x + 90, _G07) for x in _X07]
_ant07 = [lag_chain((x, _G07 - 130), 4, 80, 192, -1, 55, t) for x, t in zip(_X07, _T07)]
_moving07 = [lag_chain((x, _G07 - 130), 4, 80, 192, -1, 55, 0.0) for x in _X07]
_heads07i = [(x, y) for x, y in ((600, 200), (600, 540), (600, 880))]
_pony07i = [lag_chain((x + 70, y - 30), 4, 70, 60, -1, 60, t) for (x, y), t in zip(_heads07i, (2.0, 5.0, 8.0))]
LESSONS["A05-07"] = {
    "summary": "몸이 멈춰도 붙어 있는 부분(더듬이, 머리카락, 꼬리)은 바로 멈추지 않습니다. 멈춤은 뿌리에서 끝으로 늦게 전달되어, 끝이 앞으로 넘어갔다가 돌아오며 천천히 가라앉습니다.",
    "skill": "멈춘 몸에 붙은 부분이 뿌리부터 늦게 흔들리며 가라앉는 후속 동작을 그리는 능력",
    "minutes": 25,
    "theory": (
        "### 후속 동작과 겹치는 동작 (Follow-through & Overlapping action)\n"
        "**관성**: 움직이던 물체는 계속 움직이려 합니다. 몸통이 멈춰도 붙어 있는 부분은 **관성 때문에 앞으로 계속 갑니다**.\n\n"
        "**뿌리에서 끝으로, 늦게**: 멈춤은 **뿌리 → 끝** 순서로 전달됩니다. 각 마디는 앞 마디보다 조금씩 늦게 움직이기 시작합니다. 그래서\n"
        "- 멈춘 직후: 뿌리는 앞으로 기울었는데 끝은 아직 뒤에 남아 휘어 있음\n"
        "- 조금 뒤: 끝이 채찍처럼 앞으로 크게 넘어감(넘침)\n"
        "- 그 뒤: 뿌리는 이미 돌아오는데 끝은 아직 앞에 있음 → 점점 작게 흔들리다 멈춤\n\n"
        "**끝이 더 크게**: 끝으로 갈수록 흔들림이 큽니다.\n\n"
        "**겹치는 동작**: 몸의 각 부분이 **동시에 멈추지 않고 시간 차를 두고** 움직이는 것. 몸통 → 팔 → 손 → 손가락 순으로 늦습니다.\n\n"
        "**한꺼번에 멈추면**: 모든 부분이 같은 프레임에 멈추면 딱딱한 인형처럼 보입니다."
    ),
    "why": "후속 동작은 무게와 재질(뻣뻣한지, 부드러운지)을 보여 주고, 동작 끝을 자연스럽게 마무리합니다.",
    "review": "강아지 꼬리나 포니테일이 멈출 때 끝이 얼마나 늦게 따라오는지 영상으로 관찰하세요.",
    "steps": [
        ("1단계: 달리는 동안 더듬이는 뒤로 기울어 끌려옵니다. 상자가 멈춘 직후, 뿌리는 앞으로 기울고 끝은 아직 뒤에 남습니다.",
         dp(_blocks07, GUIDE, 2) + dp(_moving07[1:], GUIDE, 2) + dp([_ant07[0]], GOOD, 4)),
        ("2단계: 조금 뒤 끝이 채찍처럼 앞으로 크게 넘어갑니다.", dp(_blocks07, GUIDE, 2) + dp(_ant07[:2], GOOD, 4)),
        ("3단계: 뿌리는 이미 돌아오는데 끝은 아직 앞에 남아 흔들리다 가라앉습니다.", dp(_blocks07, GUIDE, 2) + dp(_ant07, GOOD, 4) + dots([a[-1] for a in _ant07]) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 상자가 멈추자 더듬이도 같은 프레임에 곧게 멈춰 딱딱한 인형처럼 보이는 예",
                dp(_blocks07, GUIDE, 2) + dp([R1([(x, _G07 - 130), (x, _G07 - 450)]) for x in _X07], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "오른쪽으로 달리던 상자가 멈춘 뒤 세 장면의 더듬이(4마디)를 그으세요: 멈춘 직후(뿌리는 앞으로, 끝은 아직 뒤), 끝이 앞으로 크게 넘어간 장면, 뿌리는 돌아오고 끝만 앞에 남은 장면. " + LINE_NOTE,
        "spec": spec(_ant07, _blocks07 + [R1([(40, _G07), (1040, _G07)])], tol=26.0, key_points=[(x, _G07 - 130) for x in _X07]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽으로 뛰다 멈춘 인물의 포니테일(4마디, 머리 뒤에서 아래 오른쪽으로 늘어짐) 세 장면을 위에서 아래로 그리세요: 멈춘 직후, 끝이 앞(왼쪽)으로 넘어간 장면, 뿌리가 돌아오고 끝만 남은 장면. " + LINE_NOTE,
        "spec": spec(_pony07i, [circle(h, 90) for h in _heads07i], tol=28.0),
    },
    "demo": ["멈춘 직후 더듬이", "넘어간 더듬이", "가라앉는 더듬이"],
}

# ============================================================================================= A05-08 걷기 사이클


def leg_ik(hip, ankle, H, facing):
    """Two-link leg IK on the mannequin's thigh and shin; the knee bends toward the facing side."""
    T, S = F.L["thigh"] * H, F.L["shin"] * H
    dx, dy = ankle[0] - hip[0], ankle[1] - hip[1]
    d = math.hypot(dx, dy)
    assert d <= 0.997 * (T + S), f"foot out of reach: {d / (T + S):.3f}"
    phi = math.degrees(math.atan2(dx, dy))
    alpha = math.degrees(math.acos((T * T + d * d - S * S) / (2 * T * d)))
    th = phi + facing * alpha
    knee = F.add(hip, th, T)
    sh = math.degrees(math.atan2(ankle[0] - knee[0], ankle[1] - knee[1]))
    return th, sh


def toe_angle(ankle_y, ground, H, facing):
    """Foot angle when the heel is lifted and the toe rests on the ground ahead of the ankle."""
    f = F.L["foot"] * H
    dy = min(ground - ankle_y, 0.95 * f)
    return facing * math.degrees(math.atan2(math.sqrt(f * f - dy * dy), dy))


def walk_key(cx, ground, H, facing, l, r, reach, arms, spine=176):
    """A side-view walk key. l, r: (dx in H, positive = forward; ankle height in H; foot angle or "toe" when the
    toe rests on the ground) for the left and right leg; reach: how straight the left leg is (fraction of
    its full length) — it sets the pelvis height. Arm angles are given as for facing right and mirrored."""
    hip_w = F.L["hip"] * H * 0.25
    feet = {k: (cx + facing * v[0] * H, ground - v[1] * H) for k, v in (("l", l), ("r", r))}
    full = (F.L["thigh"] + F.L["shin"]) * H
    py = feet["l"][1] - math.sqrt((reach * full) ** 2 - (feet["l"][0] - (cx + hip_w)) ** 2)
    legs = {}
    for side, v in (("l", l), ("r", r)):
        hip = (cx + (hip_w if side == "l" else -hip_w), py)
        th, sh = leg_ik(hip, feet[side], H, facing)
        foot = toe_angle(feet[side][1], ground, H, facing) if v[2] == "toe" else facing * v[2]
        legs[side] = (th, sh, foot)
    sp = 180 - facing * (180 - spine)
    mirror = [(facing * u, facing * f) for u, f in arms]
    return F.Pose((cx, py), H, spine=(sp, sp, sp), neck=sp, l_arm=mirror[0], r_arm=mirror[1], l_leg=legs["l"], r_leg=legs["r"],
                  view="side", facing=facing)


def legs_of(p):
    j = p.j
    return [R1([j[f"{s}_hip"], j[f"{s}_knee"], j[f"{s}_ankle"], j[f"{s}_toe"]]) for s in ("l", "r")]


def upper_of(p):
    j = p.j
    out = p.masses() + [R1([j["neck"], j["chin"]])]
    out += [R1([j[f"{s}_shoulder"], j[f"{s}_elbow"], j[f"{s}_wrist"], j[f"{s}_hand"]]) for s in ("l", "r")]
    return out


_G08, _H08 = 940, 58
# contact (left heel strikes, right toe pushes) -> down (lowest) -> passing -> up (highest), arms opposite to legs
_KEYS08 = [
    ((1.15, 0.12, 115), (-1.25, 0.25, "toe"), 0.99, ((-30, -15), (30, 55))),
    ((0.6, 0.1, "toe"), (-1.25, 0.5, "toe"), 0.955, ((-20, -10), (22, 45))),
    ((0.05, 0.1, "toe"), (-0.2, 0.75, 45), 0.985, ((-5, 5), (6, 20))),
    ((-0.45, 0.35, "toe"), (0.7, 0.55, 105), 0.997, ((18, 40), (-22, -10))),
]
_walk08 = [walk_key(x, _G08, _H08, 1, *k) for x, k in zip((150, 410, 670, 930), _KEYS08)]
_pelvis08 = [p.j["pelvis"] for p in _walk08]
_wave08 = R1(_pelvis08)
_legs08 = [leg for p in _walk08 for leg in legs_of(p)]
_upper08 = [u for p in _walk08 for u in upper_of(p)]
_G08i, _H08i = 920, 62
_KEYS08i = [((1.2, 0.12, 112), (-1.3, 0.25, "toe"), 0.99, ((-30, -15), (30, 55))), _KEYS08[2], ((-0.5, 0.35, "toe"), (0.75, 0.55, 105), 0.997, ((18, 40), (-22, -10)))]
_walk08i = [walk_key(x, _G08i, _H08i, -1, *k) for x, k in zip((860, 540, 220), _KEYS08i)]
_names08 = ("접촉", "내려감", "지나감", "올라감")
LESSONS["A05-08"] = {
    "summary": "걷기 한 걸음은 접촉 → 내려감 → 지나감 → 올라감의 네 원화로 만듭니다. 몸은 다리를 내디딜 때 가장 낮아지고, 지지 다리로 밀어 올릴 때 가장 높아져서 골반이 물결처럼 오르내립니다.",
    "skill": "접촉·내려감·지나감·올라감 원화와 골반 높이의 물결로 걷기 사이클을 구성하는 능력",
    "minutes": 35,
    "theory": (
        "### 걷기 사이클의 네 원화\n"
        "걷기는 앞으로 넘어지다 다리로 받기를 반복합니다(H01). 한 걸음을 네 원화로 나눕니다.\n\n"
        "1. **접촉(Contact)**: 앞발 뒤꿈치가 땅에 닿고(발끝은 들림) 뒷발은 발끝으로 땅을 밉니다. 두 다리가 가장 벌어진 순간입니다.\n"
        "2. **내려감(Down)**: 앞발 전체가 땅에 닿고 무릎이 굽어 체중을 받습니다. **몸이 가장 낮습니다.**\n"
        "3. **지나감(Passing)**: 지지 다리가 몸 바로 아래에 곧게 서고, 뒤 다리가 들려 지나갑니다.\n"
        "4. **올라감(Up)**: 지지 다리가 발끝으로 밀어 올립니다. **몸이 가장 높습니다.** 그다음 반대 다리로 다시 접촉.\n\n"
        "**골반의 물결**: 골반 높이를 이으면 내려감에서 가장 낮고 올라감에서 가장 높은 물결이 됩니다. 이 물결이 없으면 미끄러지듯 걷습니다.\n\n"
        "**발은 땅에 고정**: 땅에 닿아 있는 발은 미끄러지지 않습니다. 발 길이와 다리 길이는 원화마다 같아야 합니다(이 단원의 도해는 마네킹 다리 길이로 계산).\n\n"
        "**팔은 반대로**: 왼다리가 앞이면 오른팔이 앞입니다.\n\n"
        "**타이밍**: 보통 한 걸음 12프레임(0.5초), 두 걸음이 한 사이클(24프레임)입니다. 느긋하면 16프레임, 서두르면 8프레임."
    ),
    "why": "걷기는 거의 모든 캐릭터가 하는 동작이고, 성격(당당함, 피곤함, 신남)을 가장 잘 보여 주는 동작입니다. 네 원화 구조를 알면 어떤 걷기든 설계할 수 있습니다.",
    "review": "자신이 걷는 모습을 옆에서 촬영해 네 원화를 찾아 멈추고, 머리 높이가 어디서 가장 낮고 높은지 확인하세요.",
    "steps": [
        ("1단계: 접촉 — 앞발 뒤꿈치가 닿고 뒷발은 발끝으로 밉니다. 다리가 가장 벌어집니다.", dp([R1([(40, _G08), (1040, _G08)])] + upper_of(_walk08[0]), GUIDE, 2) + dp(legs_of(_walk08[0]), GOOD, 4)),
        ("2단계: 내려감(가장 낮음)과 지나감 — 앞다리 무릎이 굽어 체중을 받고, 이어 지지 다리가 몸 아래로 옵니다.",
         dp([R1([(40, _G08), (1040, _G08)])] + _upper08, GUIDE, 2) + dp(_legs08[:6], GOOD, 4)),
        ("3단계: 올라감(가장 높음)을 더하고 골반 높이를 이어 물결을 확인합니다.", dp([R1([(40, _G08), (1040, _G08)])] + _upper08, GUIDE, 2) + dp(_legs08 + [_wave08], GOOD, 4) + dots(_pelvis08) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 네 원화의 골반 높이가 모두 같아 몸이 오르내리지 않고 미끄러지듯 걷는 예",
                dp([R1([(40, _G08), (1040, _G08)])] + _upper08, GUIDE, 2) + dp([R1([(150, _pelvis08[0][1]), (930, _pelvis08[0][1])])], WRONG, 5) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 상체에 맞춰 걷기 네 원화(접촉·내려감·지나감·올라감)의 두 다리(엉덩이-무릎-발목-발끝)를 그으세요. 발은 바닥선에, 다리 길이는 모두 같게. 마지막으로 네 골반을 잇는 높이선(내려감이 가장 낮고 올라감이 가장 높음)을 그으세요. " + LINE_NOTE,
        "spec": spec(_legs08 + [_wave08], [R1([(40, _G08), (1040, _G08)])] + _upper08, tol=24.0, key_points=_pelvis08),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 왼쪽으로 걷는 더 큰 인물의 접촉·지나감·올라감 세 원화 다리를 그리고 골반 높이선을 이으세요(회색 상체 참고, 올라감이 가장 높음). " + LINE_NOTE,
        "spec": spec([leg for p in _walk08i for leg in legs_of(p)] + [R1([p.j["pelvis"] for p in _walk08i])],
                     [R1([(40, _G08i), (1040, _G08i)])] + [u for p in _walk08i for u in upper_of(p)], tol=26.0),
    },
    "demo": [f"{n} {s}" for n in _names08 for s in ("왼다리", "오른다리")] + ["골반 높이선"],
}

# ============================================================================================= A05-09 표정 변화


def resample(pl, n=24):
    """n+1 points evenly spaced along a polyline, so two curves can be blended point by point."""
    d = [0.0]
    for a, b in zip(pl, pl[1:]):
        d.append(d[-1] + math.dist(a, b))
    out, j = [], 0
    for i in range(n + 1):
        t = d[-1] * i / n
        while j < len(d) - 2 and d[j + 1] < t:
            j += 1
        seg = d[j + 1] - d[j] or 1.0
        out.append(lerp(pl[j], pl[j + 1], (t - d[j]) / seg))
    return out


def blend(a, b, t):
    return R1([lerp(p, q, t) for p, q in zip(resample(a), resample(b))])


def eye09(cx, cy, s=1.0):
    """Upper lid open, lower lid, and the closed lid (a line bowed slightly down, just below the middle)."""
    def P(pts):
        return [(cx + x * s, cy + y * s) for x, y in pts]
    ic, oc = (-105, 8), (105, -2)
    upper = smooth(P([ic, (-65, -40), (-10, -58), (55, -44), oc]), 6)
    lower = smooth(P([ic, (-50, 30), (15, 38), (68, 24), oc]), 6)
    closed = smooth(P([ic, (-55, 20), (10, 27), (62, 16), oc]), 6)
    return upper, lower, closed


_X09 = (150, 410, 670, 930)
_F09 = (0.0, 0.6, 1.0, 0.45)   # open -> mostly closed -> closed -> half open again (opening is slower)
_eyes09 = [eye09(x, 540, 1.05) for x in _X09]
_lids09 = [blend(u, c, f) for (u, lo, c), f in zip(_eyes09, _F09)]
_lowers09 = [R1(lo) for u, lo, c in _eyes09]
_iris09 = [circle((x, 535), 36) for x in _X09]
_brow09 = [R1(smooth([(x - 100, 430), (x - 10, 408), (x + 95, 425)], 5)) for x in _X09]
# I: surprise in three keys — neutral, anticipation (squint: brows down and pinched, mouth tight), surprise
_C09i = ((190, 520), (540, 520), (890, 520))


def face09(c, brow_lift, pinch, mouth):
    cx, cy = c
    brows = [R1(smooth([(cx + sg * 105, cy - 60 - brow_lift * 0.6), (cx + sg * 65, cy - 75 - brow_lift), (cx + sg * 25, cy - 62 - brow_lift + pinch)], 5))
             for sg in (-1, 1)]
    if mouth[0] == "line":
        m = R1(smooth([(cx - mouth[1], cy + 75), (cx, cy + 78), (cx + mouth[1], cy + 75)], 4))
    else:
        m = oval((cx, cy + 82), mouth[1], mouth[2], 0, 28)
    return brows + [m]


_faces09i = [face09(_C09i[0], 0, 0, ("line", 34)), face09(_C09i[1], -14, 14, ("line", 22)), face09(_C09i[2], 40, -6, ("oval", 22, 34))]
_ref09i = [circle(c, 150) for c in _C09i] + [circle((c[0] + sg * 55, c[1] - 15), 16) for c in _C09i for sg in (-1, 1)]
LESSONS["A05-09"] = {
    "summary": "표정의 변화도 원화와 동화로 만듭니다. 눈 깜빡임은 위 눈꺼풀이 빠르게 내려왔다가 조금 더 천천히 올라가는 3~4장의 동작이고, 눈꺼풀의 동화는 열린 곡선과 감은 곡선을 섞어 만듭니다.",
    "skill": "눈 깜빡임과 표정 전환을 원화·동화로 나눠 그리는 능력",
    "minutes": 25,
    "theory": (
        "### 깜빡임과 표정 전환\n"
        "**눈 깜빡임**: 사람은 몇 초마다 깜빡이고, 깜빡임이 있어야 캐릭터가 살아 보입니다. 24fps에서 보통\n"
        "- 열림 → **거의 감김** → **감김** → **반쯤 열림** → 열림\n"
        "- 내려올 때는 빠르고(1~2장), 올라갈 때는 조금 느립니다(2~3장).\n\n"
        "**눈꺼풀 동화 만들기**: 위 눈꺼풀이 **열린 곡선**에서 **감은 곡선**(가운데보다 조금 아래로 처진 선)으로 바뀝니다. 동화는 두 곡선을 같은 개수의 점으로 나누고 점마다 비율로 섞어 그립니다(60% 감김 = 열린 위치에서 감은 위치로 60% 이동). 아래 눈꺼풀은 거의 움직이지 않습니다.\n\n"
        "**눈썹도 살짝**: 깜빡일 때 눈썹이 조금 내려가면 더 자연스럽습니다.\n\n"
        "**표정 전환에도 예비 동작**: 놀람으로 바뀔 때 바로 바꾸지 말고 **반대로 먼저**(A05-04) — 눈을 살짝 찡그리고 눈썹을 내렸다가 → 눈썹을 크게 올리고 입을 엽니다. 변화가 더 크게 느껴집니다.\n\n"
        "**부분마다 시간 차**: 눈썹 → 눈 → 입 순으로 한두 프레임씩 늦게 바꾸면 겹치는 동작(A05-07)이 되어 부드럽습니다."
    ),
    "why": "얼굴은 관객이 가장 오래 보는 곳입니다. 깜빡임 하나, 표정 전환 하나가 캐릭터가 생각하고 느낀다는 인상을 만듭니다.",
    "review": "거울 앞에서 놀라는 표정을 지어 보며, 눈썹이 올라가기 직전에 무엇이 먼저 움직이는지 관찰하세요.",
    "steps": [
        ("1단계: 열린 눈과 감은 눈 원화 — 감은 눈꺼풀은 가운데보다 조금 아래로 처진 곡선입니다.",
         dp(_lowers09 + [_brow09[0], _brow09[2]], GUIDE, 2) + dp([_lids09[0], _lids09[2], _iris09[0]], GOOD, 4)),
        ("2단계: 내려오는 동화(60% 감김)를 두 곡선의 비율로 섞어 그립니다.", dp(_lowers09 + _brow09, GUIDE, 2) + dp(_lids09[:3] + [_iris09[0]], GOOD, 4)),
        ("3단계: 올라가는 동화(45% 감김)를 더합니다. 올라갈 때는 장을 더 써서 천천히 엽니다.",
         dp(_lowers09 + _brow09, GUIDE, 2) + dp(_lids09 + [_iris09[0]], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 감은 눈꺼풀을 위로 볼록한 곡선으로 그려 눈을 감은 게 아니라 웃는 눈처럼 보이는 예",
                dp(_lowers09 + _brow09, GUIDE, 2) + dp([R1(smooth([(x - 105, 548), (x, 505), (x + 105, 538)], 6)) for x in _X09[1:3]], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "깜빡임 네 장의 위 눈꺼풀을 그으세요(회색 아래 눈꺼풀·눈썹 참고): 열림, 60% 감김, 감김(가운데보다 조금 아래로 처진 선), 45% 감김. " + LINE_NOTE,
        "spec": spec(_lids09, _lowers09 + _brow09, tol=18.0, key_points=[(x - 110, 548) for x in _X09]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 회색 얼굴 세 장에 놀람으로 바뀌는 눈썹과 입을 그리세요: 보통(평평한 눈썹, 작은 일자 입) → 예비 동작(눈썹을 내리고 미간을 모음, 입은 더 작게 다묾) → 놀람(눈썹을 크게 올리고 입을 세로로 둥글게 엶). " + LINE_NOTE,
        "spec": spec([x for f in _faces09i for x in f], _ref09i, tol=20.0),
    },
    "demo": ["열린 눈꺼풀", "내려오는 눈꺼풀", "감은 눈꺼풀", "올라가는 눈꺼풀"],
}

# ============================================================================================= A05-10 머리카락과 옷 움직임


def flag(pole_x, top_y, length, height, phase, amp=48.0, wavelength=0.75, n=40):
    """A flag in the wind: the wave travels away from the pole (sin(k*u - phase), crest moves outward as
    the phase grows) and its amplitude grows from zero at the pole. Returns the closed outline and the
    crest x of the top edge."""
    k = 2 * math.pi / wavelength

    def dy(u):
        return amp * u * math.sin(k * u - phase)
    top = [(pole_x + length * i / n, top_y + dy(i / n)) for i in range(n + 1)]
    bot = [(pole_x + length * i / n, top_y + height + dy(i / n) * 0.85) for i in range(n, -1, -1)]
    crest_u = ((math.pi / 2 + phase) / k) % wavelength
    return R1(top + bot + [top[0]]), pole_x + length * crest_u


_PH10 = (0.0, math.pi / 2, math.pi)
_TOP10 = (110, 440, 770)
_flagc10 = [flag(170, y, 700, 150, ph) for y, ph in zip(_TOP10, _PH10)]
_flags10 = [f for f, _ in _flagc10]
_crest10 = [(x, y + 48 * (x - 170) / 700) for (_, x), y in zip(_flagc10, _TOP10)]
_poles10 = [R1([(170, y - 40), (170, y + 250)]) for y in _TOP10]


def ribbon(neck, length, w0, w1, phase, amp=40.0, wavelength=0.8, droop=70.0, n=36):
    """A scarf streaming back (to -x) from the neck of a figure running to +x: a travelling wave from the
    neck to the tip with amplitude growing along it, a little droop under gravity and a tapering width."""
    k = 2 * math.pi / wavelength
    c = [(neck[0] - length * i / n, neck[1] + droop * (i / n) ** 2 + amp * (i / n) * math.sin(k * i / n - phase)) for i in range(n + 1)]
    up, lo = [], []
    for i, p in enumerate(c):
        q = c[min(i + 1, n)] if i < n else c[i]
        r = c[max(i - 1, 0)] if i == n else c[i]
        tx, ty = q[0] - r[0], q[1] - r[1]
        L = math.hypot(tx, ty) or 1.0
        nx, ny = -ty / L, tx / L
        w = (w0 + (w1 - w0) * i / n) / 2
        up.append((p[0] + nx * w, p[1] + ny * w))
        lo.append((p[0] - nx * w, p[1] - ny * w))
    return R1(up + lo[::-1] + [up[0]])


_N10i = ((820, 230), (820, 560), (820, 890))
_rib10i = [ribbon(n, 600, 60, 22, ph) for n, ph in zip(_N10i, _PH10)]
_heads10i = [circle((n[0] + 20, n[1] - 95), 70) for n in _N10i]
LESSONS["A05-10"] = {
    "summary": "깃발, 망토, 머리카락은 붙은 곳에서 끝 쪽으로 물결이 전해지며 움직입니다. 물결의 마루가 프레임마다 붙은 곳에서 멀어지고, 끝으로 갈수록 흔들림이 커집니다.",
    "skill": "붙은 곳에서 끝으로 전해지는 물결로 천과 머리카락의 움직임을 그리는 능력",
    "minutes": 25,
    "theory": (
        "### 천과 머리카락: 끝으로 전해지는 물결\n"
        "**붙은 곳은 고정**: 깃발은 깃대에, 망토는 어깨에, 머리카락은 두피에 붙어 있습니다. 그곳은 거의 움직이지 않습니다.\n\n"
        "**물결이 끝으로 이동**: 바람이나 몸의 움직임이 만든 굴곡은 **붙은 곳 → 끝**으로 전해집니다. 프레임마다 물결의 **마루(가장 튀어나온 곳)**가 끝 쪽으로 조금씩 이동합니다. 깃발을 위아래로 흔드는 것이 아닙니다.\n\n"
        "**끝으로 갈수록 크게**: 붙은 곳에서는 흔들림이 0이고 끝으로 갈수록 커집니다.\n\n"
        "**한 주기를 나눠 그리기**: 물결 한 주기를 4장으로 나누면 마루가 1/4 파장씩 이동합니다. 4장을 반복하면 끝없이 펄럭이는 반복 동작(루프)이 됩니다.\n\n"
        "**달리는 인물의 목도리·머리카락**: 움직이는 반대쪽으로 끌려가고(후속 동작 A05-07), 중력 때문에 끝이 조금 처지며, 물결이 목에서 끝으로 흐릅니다. 끝이 가늘어지면 더 가볍게 보입니다.\n\n"
        "**재질**: 무거운 천은 물결이 길고 느리며, 가벼운 천과 머리카락은 짧고 빠릅니다."
    ),
    "why": "천과 머리카락의 움직임은 장면에 바람, 속도, 분위기를 더하는 2차 동작입니다. 원리를 알면 반복 루프로 적은 장 수에 큰 효과를 냅니다.",
    "review": "바람 부는 날 깃발이나 빨래를 촬영해, 물결의 마루가 어느 방향으로 이동하는지 프레임으로 확인하세요.",
    "steps": [
        ("1단계: 깃대에 붙은 깃발 — 깃대 쪽은 곧고 끝으로 갈수록 크게 물결칩니다.", dp(_poles10[:1], INK, 4) + dp(_flags10[:1], GOOD, 4) + dots(_crest10[:1])),
        ("2단계: 다음 장은 물결의 마루를 1/4 파장만큼 끝 쪽으로 옮깁니다.", dp(_poles10[:2], INK, 4) + dp(_flags10[:2], GOOD, 4) + dots(_crest10[:2])),
        ("3단계: 셋째 장도 마루가 더 이동합니다. 이 장들을 반복하면 계속 펄럭입니다.", dp(_poles10, INK, 4) + dp(_flags10, GOOD, 4) + dots(_crest10) + check_at(1000, 60)),
    ],
    "mistake": ("흔한 실수: 깃발 전체를 같은 모양으로 위아래로만 옮겨 물결이 흐르지 않고 판자처럼 들썩이는 예",
                dp(_poles10, INK, 4) + dp([R1([(170, y + d), (870, y + d), (870, y + d + 150), (170, y + d + 150), (170, y + d)]) for y, d in zip(_TOP10, (0, 40, -40))], WRONG, 4) + cross_at(1000, 60)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "깃대(회색)에 붙은 깃발 세 장의 외곽을 위에서 아래로 그으세요. 깃대 쪽은 거의 곧고 끝으로 갈수록 크게 물결치며, 장마다 물결의 마루가 1/4 파장씩 끝 쪽으로 이동합니다. " + LINE_NOTE,
        "spec": spec(_flags10, _poles10, tol=24.0, key_points=[(170, y) for y in _TOP10]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽으로 달리는 인물(회색 머리)의 목도리 세 장을 위에서 아래로 그리세요: 목에서 왼쪽 뒤로 끌려가며 끝이 조금 처지고 가늘어지며, 물결이 목에서 끝으로 1/4 파장씩 흐릅니다. " + LINE_NOTE,
        "spec": spec(_rib10i, _heads10i, tol=26.0),
    },
    "demo": ["첫째 장 깃발", "둘째 장 깃발", "셋째 장 깃발"],
}

# ============================================================================================= A05-11 참조 수집과 기획
_X0_11, _X1_11, _SEC11 = 80, 1000, 6.0
_shots11 = (("설정", 1.5), ("예비 동작", 0.5), ("액션", 1.0), ("반응", 2.0), ("여운", 1.0))


def timeline(x0, x1, y0, y1, seconds, shots):
    px = (x1 - x0) / seconds
    cuts, t = [], 0.0
    for _, dur in shots[:-1]:
        t += dur
        cuts.append(x0 + t * px)
    ticks = [R1([(x0 + s * px, y0 - 45), (x0 + s * px, y0 - 10)]) for s in range(int(seconds) + 1)]
    return rect(x0, y0, x1, y1), [R1([(x, y0), (x, y1)]) for x in cuts], ticks


_bar11, _cuts11, _ticks11 = timeline(_X0_11, _X1_11, 470, 590, _SEC11, _shots11)
LESSONS["A05-11"] = {
    "summary": "애니메이션은 그리기 전에 계획합니다. 무엇을 보여 줄지 한 문장으로 정하고, 실제 동작을 촬영하거나 영상 자료를 모아 프레임을 세고, 장면마다 몇 초(몇 프레임)를 쓸지 타임라인에 나눕니다.",
    "skill": "참고 자료로 시간을 재고 장면별 길이를 타임라인에 배분해 계획하는 능력",
    "minutes": 30,
    "theory": (
        "### 그리기 전에 계획\n"
        "**한 문장 아이디어**: \"고양이가 상자에 뛰어들려다 미끄러진다\"처럼 시작·사건·결말이 있는 한 문장으로 정합니다. 짧을수록 완성하기 쉽습니다(첫 작품은 3~6초).\n\n"
        "**참고 자료 모으기**\n"
        "- **직접 촬영**: 자신이 연기하거나 주변 사물을 휴대폰으로 찍는 것이 가장 좋습니다. 저작권 문제도 없습니다.\n"
        "- **영상 자료**: 다른 영상을 볼 때는 **출처를 기록**하고 동작의 원리만 참고합니다. 장면을 그대로 베끼지 않습니다.\n"
        "- **프레임 세기**: 영상을 한 프레임씩 넘겨 동작이 몇 프레임 걸리는지 셉니다. 24fps라면 24프레임 = 1초. 감으로 정한 타이밍보다 훨씬 정확합니다.\n\n"
        "**타임라인 배분**: 전체 길이를 정하고 장면(설정 → 예비 동작 → 액션 → 반응 → 여운)마다 시간을 나눕니다. 예: 6초 = 설정 1.5초, 예비 0.5초, 액션 1초, 반응 2초, 여운 1초.\n"
        "- **액션은 짧게, 반응은 길게**: 관객은 사건 자체보다 캐릭터의 반응을 오래 봅니다.\n"
        "- 초를 프레임으로 바꿔 적습니다(1.5초 = 36프레임).\n\n"
        "**계획표**: 장면 이름, 길이(프레임), 원화 수, 참고 자료 출처를 표로 정리합니다."
    ),
    "why": "계획 없이 그리기 시작하면 앞부분만 공들이다 끝내지 못합니다. 시간 배분을 먼저 정하면 작업량을 예측하고 완성할 수 있습니다.",
    "review": "좋아하는 짧은 애니메이션 장면 하나의 각 컷 길이를 프레임 단위로 재서 타임라인으로 옮겨 보세요.",
    "steps": [
        ("1단계: 6초짜리 타임라인 막대를 긋고 위에 1초 눈금 7개를 표시합니다.", dp(_ticks11, GUIDE, 2) + dp([_bar11], GOOD, 4)),
        ("2단계: 설정 1.5초(36프레임)와 예비 동작 0.5초(12프레임)의 경계를 긋습니다.", dp(_ticks11, GUIDE, 2) + dp([_bar11] + _cuts11[:2], GOOD, 4)),
        ("3단계: 액션 1초, 반응 2초, 여운 1초의 경계를 마저 긋습니다. 반응이 가장 깁니다.", dp(_ticks11, GUIDE, 2) + dp([_bar11] + _cuts11, GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 장면 길이를 생각하지 않고 똑같이 나눠 액션이 길고 반응이 짧아진 계획",
                dp(_ticks11, GUIDE, 2) + dp([_bar11] + [R1([(80 + 184 * i, 470), (80 + 184 * i, 590)]) for i in range(1, 5)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 1초 눈금에 맞춰 6초 타임라인 막대를 긋고, 장면 경계 네 개를 그으세요: 설정 1.5초 | 예비 동작 0.5초 | 액션 1초 | 반응 2초 | 여운 1초. " + LINE_NOTE,
        "spec": spec([_bar11] + _cuts11, _ticks11, tol=16.0, key_points=[(_X0_11, 470), (_X1_11, 590)]),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "자신의 3~6초 애니메이션 아이디어를 계획하세요: 한 문장 아이디어, 참고 자료(직접 촬영 또는 출처를 적은 영상), 장면별 길이(프레임)를 적은 타임라인. 체크리스트로 스스로 점검합니다.",
        "spec": rubric([
            "시작·사건·결말이 있는 한 문장 아이디어를 적었는가",
            "직접 촬영했거나 출처를 기록한 참고 자료가 있는가",
            "참고 자료에서 주요 동작이 몇 프레임 걸리는지 실제로 세었는가",
            "장면별 길이를 초와 프레임으로 적고 합이 전체 길이와 맞는가",
            "액션보다 반응에 충분한 시간을 주었는가",
        ]),
    },
    "demo": ["타임라인 막대", "설정 | 예비 동작", "예비 동작 | 액션", "액션 | 반응", "반응 | 여운"],
}

# ============================================================================================= A05-12 썸네일과 초안
_PANELS12 = [rect(x, 280, x + 300, 800) for x in (60, 390, 720)]


def gesture_of(p, support):
    return R1(F.bezier(p.gesture(support=support)))


_throw12 = [
    (F.Pose((215, 600), 46, spine=(190, 198, 200), neck=196, l_arm=(50, 80), r_arm=(-125, -160), l_leg=(28, 10, 90), r_leg=(-18, -20, 90),
            view="side", facing=1), "r"),
    (F.Pose((545, 600), 46, spine=(170, 160, 152), neck=150, l_arm=(-30, -10), r_arm=(130, 105), l_leg=(25, 5, 90), r_leg=(-25, -40, 70),
            view="side", facing=1), "l"),
    (F.Pose((875, 610), 46, spine=(158, 140, 128), neck=128, l_arm=(-60, -40), r_arm=(20, -10), l_leg=(28, 0, 90), r_leg=(-30, -55, 40),
            view="side", facing=1), "l"),
]
_gest12 = [gesture_of(p, s) for p, s in _throw12]
_jump12i = [
    (F.Pose((215, 650), 46, spine=(152, 155, 162), neck=165, l_arm=(-55, -40), r_arm=(-60, -45), l_leg=(75, -10, 90), r_leg=(70, -15, 90),
            view="side", facing=1), "l"),
    (F.Pose((545, 600), 46, spine=(172, 176, 178), neck=178, l_arm=(160, 170), r_arm=(150, 165), l_leg=(-12, -20, 30), r_leg=(-5, -10, 35),
            view="side", facing=1), "l"),
    (F.Pose((875, 640), 46, spine=(160, 158, 165), neck=168, l_arm=(60, 80), r_arm=(55, 75), l_leg=(60, -5, 90), r_leg=(50, -10, 90),
            view="side", facing=1), "l"),
]
_gest12i = [gesture_of(p, s) for p, s in _jump12i]
LESSONS["A05-12"] = {
    "summary": "계획한 동작을 작은 칸(썸네일)에 빠르게 그려 원화를 정합니다. 세부는 그리지 않고 동세선 하나와 간단한 마네킹으로 자세의 힘과 방향만 잡습니다. 썸네일이 좋아야 원화가 좋습니다.",
    "skill": "동작의 원화를 작은 칸에 동세선과 마네킹으로 빠르게 정하는 능력",
    "minutes": 25,
    "theory": (
        "### 썸네일에서 원화를 정한다\n"
        "**왜 작게**: 큰 그림은 고치기 어렵고 세부에 빠집니다. 손바닥만 한 칸에 1~2분씩 여러 안을 그려 가장 좋은 자세를 고릅니다.\n\n"
        "**동세선 먼저**: 자세마다 머리에서 지지 다리까지 하나의 곡선(동세선, H01)을 먼저 긋고, 그 위에 세 덩어리 마네킹을 얹습니다.\n\n"
        "**원화 고르기**: 동작을 설명하는 **극단 자세**를 원화로 고릅니다. 던지기라면\n"
        "1. **예비(젖힘)**: 몸이 뒤로 젖혀져 동세선이 뒤로 휩니다.\n"
        "2. **던짐**: 몸이 앞으로 기울며 팔이 앞으로 나옵니다.\n"
        "3. **후속**: 몸이 더 앞으로 숙여지고 팔이 반대쪽 아래로 내려갑니다.\n\n"
        "**동세선이 서로 달라야**: 연속된 원화의 동세선 방향이 뚜렷이 달라야 움직임이 큽니다. 비슷하면 동작이 작고 밋밋합니다.\n\n"
        "**실루엣 점검**: 썸네일을 검게 칠해도 동작이 읽히는지 확인합니다(A04-02).\n\n"
        "**초안(러프)**: 고른 썸네일을 실제 크기 원화로 옮길 때도 동세선 → 마네킹 → 형태 순서를 지킵니다."
    ),
    "why": "애니메이션의 질은 원화에서 대부분 정해집니다. 썸네일 단계에서 여러 안을 비교하면 나중에 수십 장을 다시 그리는 일을 막습니다.",
    "review": "던지기, 차기, 들어 올리기 중 하나를 골라 원화 썸네일을 세 가지 다른 연기로 그려 비교해 보세요.",
    "steps": [
        ("1단계: 세로 칸 세 개를 나누고, 첫 칸에 뒤로 젖힌 예비 자세의 동세선과 마네킹을 그립니다.",
         dp(_PANELS12, INK, 3) + dp(_throw12[0][0].mannequin(), GUIDE, 2) + dp([_gest12[0]], GOOD, 5)),
        ("2단계: 둘째 칸 — 앞으로 기울며 던지는 자세. 동세선이 반대로 휩니다.", dp(_PANELS12, INK, 3) + dp(_throw12[0][0].mannequin() + _throw12[1][0].mannequin(), GUIDE, 2) + dp(_gest12[:2], GOOD, 5)),
        ("3단계: 셋째 칸 — 더 숙인 후속 자세로 동작을 마무리합니다.",
         dp(_PANELS12, INK, 3) + dp([m for p, _ in _throw12 for m in p.mannequin()], GUIDE, 2) + dp(_gest12, GOOD, 5) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 세 원화의 동세선이 모두 거의 곧게 서 있어 무엇을 하는지 알 수 없는 밋밋한 썸네일",
                dp(_PANELS12, INK, 3) + dp([R1([(x + 150, 330), (x + 145, 560), (x + 150, 780)]) for x in (60, 390, 720)], WRONG, 5) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "썸네일 칸 세 개를 긋고, 회색 마네킹마다 머리 꼭대기에서 지지 다리까지 동세선을 그으세요: 뒤로 젖힌 예비, 앞으로 기운 던짐, 더 숙인 후속. " + LINE_NOTE,
        "spec": spec(_PANELS12 + _gest12, [m for p, _ in _throw12 for m in p.mannequin()], tol=22.0, key_points=[r[0] for r in _PANELS12]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 점프 원화 세 장(웅크림 → 뻗음 → 착지)의 썸네일 칸 세 개와 회색 마네킹의 동세선을 그리세요. " + LINE_NOTE,
        "spec": spec(_PANELS12 + _gest12i, [m for p, _ in _jump12i for m in p.mannequin()], tol=24.0),
    },
    "demo": ["첫째 칸", "둘째 칸", "셋째 칸", "예비 동세선", "던짐 동세선", "후속 동세선"],
}

# ============================================================================================= A05-13 스케치 수정


def eased_arc(c, R, a0, a1, n, r):
    """n+1 frames on an arc around c from angle a0 to a1 (figure2d angles), slow in and slow out."""
    cs = [F.add(c, a0 + (a1 - a0) * (1 - math.cos(math.pi * i / n)) / 2, R) for i in range(n + 1)]
    arc = R1([F.add(c, a0 + (a1 - a0) * k / 40, R) for k in range(41)])
    return cs, [circle(p, r) for p in cs], arc


_c13, _balls13, _arc13 = eased_arc((540, 1000), 620, -132, -228, 4, 62)
_rough13 = [circle((x + dx, y + dy), r) for (x, y), (dx, dy, r) in zip(_c13, ((0, 0, 62), (18, 40, 52), (-10, -45, 74), (30, 35, 50), (0, 0, 62)))]
_c13i, _balls13i, _arc13i = eased_arc((300, 160), 560, -2, 64, 3, 54)
_rough13i = [circle((x + dx, y + dy), r) for (x, y), (dx, dy, r) in zip(_c13i, ((0, 0, 54), (-35, 30, 66), (30, -30, 44), (0, 0, 54)))]
LESSONS["A05-13"] = {
    "summary": "초안 동화는 크기가 들쭉날쭉하고 경로에서 벗어나기 쉽습니다. 어니언스킨으로 앞뒤 장을 겹쳐 보면서 호를 다시 긋고, 모든 장의 크기를 원화와 같게 맞추며, 간격을 원화 쪽으로 몰아 바로잡습니다.",
    "skill": "어니언스킨으로 동화의 경로·크기·간격 오류를 찾아 바로잡는 능력",
    "minutes": 25,
    "theory": (
        "### 초안을 바로잡는 세 가지 점검\n"
        "**어니언스킨**: 앞뒤 프레임을 연하게 겹쳐 보는 기능입니다. 한 장만 보면 멀쩡해 보여도 겹치면 오류가 보입니다. 스튜디오 애니메이션 모드의 이전·다음 프레임 표시를 켭니다.\n\n"
        "**1. 경로(호)**: 원화 두 장의 같은 점(머리 중심, 코끝)을 잇는 호를 연하게 긋습니다(A05-06). 동화의 그 점이 호에서 벗어나 있으면 옮깁니다. 벗어난 장은 재생할 때 **덜컹거립니다**.\n\n"
        "**2. 크기(부피)**: 늘이기·찌그러뜨리기를 의도한 장이 아니라면 모든 장의 크기가 원화와 같아야 합니다. 크기가 들쭉날쭉하면 **꿈틀거리며 숨 쉬는 것처럼** 보입니다. 원화를 겹쳐 놓고 지름을 비교합니다.\n\n"
        "**3. 간격**: 타이밍 차트대로 원화 쪽으로 몰렸는지(A05-05) 확인합니다.\n\n"
        "**순서**: 경로 → 크기 → 간격 → 세부. 형태가 맞기 전에 선을 다듬지 않습니다.\n\n"
        "**뒤집어 보기와 재생**: 좌우 반전해 보거나 빠르게 재생하면 한 장씩 볼 때 놓친 떨림이 드러납니다."
    ),
    "why": "애니메이션의 떨림과 꿈틀거림은 대부분 동화의 작은 경로·크기 오차에서 옵니다. 고치는 순서를 알면 빨리 깨끗해집니다.",
    "review": "공이 호를 따라 넘어가는 다섯 장을 빠르게 그린 뒤, 어니언스킨으로 겹쳐 보고 크기와 경로 오차를 찾아보세요.",
    "steps": [
        ("1단계: 어니언스킨으로 초안 다섯 장을 겹쳐 봅니다. 가운데 세 장의 크기와 위치가 들쭉날쭉합니다.", dp(_rough13, WRONG, 2, dashed=True) + dp([_balls13[0], _balls13[-1]], INK, 3)),
        ("2단계: 원화 두 장의 중심을 잇는 호를 연하게 다시 긋습니다.", dp(_rough13[1:4], GUIDE, 2, dashed=True) + dp([_balls13[0], _balls13[-1]], INK, 3) + dp([_arc13], GOOD, 3) + dots([_c13[0], _c13[-1]])),
        ("3단계: 동화를 호 위에, 원화와 같은 크기로, 원화 쪽으로 몰린 간격에 다시 그립니다.",
         dp(_rough13[1:4], GUIDE, 2, dashed=True) + dp([_arc13], GUIDE, 2) + dp(_balls13, GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 경로만 고치고 크기는 그대로 두어 공이 호를 따라가며 부풀었다 줄어드는 예",
                dp([_arc13], GUIDE, 2) + dp([circle(p, r) for p, r in zip(_c13, (62, 50, 76, 48, 62))], WRONG, 3) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 점선은 초안입니다. 원화(양 끝 공) 중심을 잇는 호를 긋고, 공 다섯 장을 호 위에 원화와 같은 크기(반지름 62)로 다시 그리세요. 동화 간격은 양 끝 쪽으로 몰고 가운데를 넓게. " + LINE_NOTE,
        "spec": spec([_arc13] + _balls13, _rough13, tol=20.0, key_points=[_c13[0], _c13[-1]]),
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 회색 초안 네 장을 바로잡으세요: 양 끝 원화의 중심을 잇는 아래로 휜 호(중심이 왼쪽 위에 있는 원의 일부)를 긋고, 네 공을 원화와 같은 크기(반지름 54)로 호 위에 다시 그립니다. " + LINE_NOTE,
        "spec": spec([_arc13i] + _balls13i, _rough13i, tol=22.0),
    },
    "demo": ["호", "1번 원화", "2번 동화", "3번 동화", "4번 동화", "5번 원화"],
}

# ============================================================================================= A05-14 채색과 최종 점검


def cel_split(c, rx, ry, light=(-0.45, -0.45), rho=1.12, n=48):
    """Cel shading of a ball (or a squashed/stretched ball): the lit part is the ball inside a circle of
    radius rho shifted toward the light; the shadow is the rest. Built on the unit circle and scaled, so
    the same split follows the squash. Returns (lit polygon, shadow polygon)."""
    cx, cy = light
    d = math.hypot(cx, cy)
    t = (1 + d * d - rho * rho) / (2 * d)
    h = math.sqrt(1 - t * t)
    ux, uy = cx / d, cy / d
    vx, vy = -uy, ux
    p1, p2 = (t * ux + h * vx, t * uy + h * vy), (t * ux - h * vx, t * uy - h * vy)

    def arc(center, radius, a, b, toward):
        """Points on the circle from a to b, going the way that passes nearest to the point `toward`."""
        aa = math.atan2(a[1] - center[1], a[0] - center[0])
        bb = math.atan2(b[1] - center[1], b[0] - center[0])
        out = []
        for sweep in ((bb - aa) % (2 * math.pi), (bb - aa) % (2 * math.pi) - 2 * math.pi):
            pts = [(center[0] + radius * math.cos(aa + sweep * i / n), center[1] + radius * math.sin(aa + sweep * i / n)) for i in range(n + 1)]
            mid = pts[n // 2]
            out.append((math.dist(mid, toward), pts))
        return min(out)[1]

    lit_rim = arc((0, 0), 1.0, p1, p2, (ux, uy))            # the ball's edge on the light side
    term = arc((cx, cy), rho, p2, p1, (0, 0))[1:-1]         # the terminator, inside the ball
    dark_rim = arc((0, 0), 1.0, p2, p1, (-ux, -uy))         # the ball's edge on the shadow side

    def S(pts):
        return [(c[0] + x * rx, c[1] + y * ry) for x, y in pts]
    return S(lit_rim + term), S(dark_rim + term[::-1])


_lit14 = K.hexc(28, 0.78, 0.96)
_shd14 = K.hexc(14, 0.82, 0.62)
_f1_14 = cel_split((300, 400), 170, 170)
_f2_14 = cel_split((760, 760), 220, 170 * 170 / 220)


def _cel_regions(f1, f2, lit, shd, lit_hue, shd_hue, labels=("1장", "2장")):
    out = []
    for tag, (lp, sp) in zip(("f1", "f2"), (f1, f2)):
        lab = labels[0] if tag == "f1" else labels[1]
        out.append(K.region(f"{tag}_lit", f"{lab} 밝은 면", lp, lit, hue=lit_hue, saturation=K.rng(0.4, 1.0)))
        out.append(K.region(f"{tag}_shd", f"{lab} 그림자", sp, shd, hue=shd_hue, saturation=K.rng(0.4, 1.0)))
    return out


def _cel_relations():
    return [K.rel("LIGHTER", "f1_lit", "f1_shd", 0.15), K.rel("LIGHTER", "f2_lit", "f2_shd", 0.15),
            K.rel("SIMILAR_LIGHTNESS", "f1_lit", "f2_lit", hi=0.04), K.rel("HUE_DIFF", "f1_lit", "f2_lit", hi=8),
            K.rel("SIMILAR_LIGHTNESS", "f1_shd", "f2_shd", hi=0.04), K.rel("HUE_DIFF", "f1_shd", "f2_shd", hi=8)]


_regions14 = _cel_regions(_f1_14, _f2_14, _lit14, _shd14, K.hue(15, 45), K.hue(0, 30))
_spec14 = K.cspec(_regions14, _cel_relations(), free=True)
_f1_14i = cel_split((300, 470), 140, 170 * 170 / 140, light=(0.45, -0.45))
_f2_14i = cel_split((770, 560), 170, 170, light=(0.45, -0.45))
_regions14i = _cel_regions(_f1_14i, _f2_14i, K.hexc(225, 0.35, 0.82), K.hexc(245, 0.5, 0.5), K.hue(205, 250), K.hue(225, 270))
_spec14i = K.cspec(_regions14i, _cel_relations(), free=True)
LESSONS["A05-14"] = {
    "summary": "애니메이션 채색은 모든 장에서 같은 부분이 똑같은 색이어야 합니다. 밝은 면 하나, 그림자 하나의 셀 채색으로 색을 정하고, 공이 찌그러져도 같은 두 색을 그대로 씁니다. 마지막에 재생하며 색이 깜빡이지 않는지 점검합니다.",
    "skill": "프레임마다 같은 색을 유지하는 셀 채색과 최종 재생 점검 능력",
    "minutes": 25,
    "theory": (
        "### 모든 장에 같은 색\n"
        "**셀 채색**: 애니메이션은 장 수가 많아 보통 **밝은 면 + 그림자** 두세 가지 색의 경계가 분명한 채색을 씁니다(A01 셀 채색).\n\n"
        "**색 지정표**: 캐릭터마다 부분별 색(피부, 머리, 옷)과 그 그림자 색을 표로 정하고 모든 장에서 **스포이트로 같은 색**을 씁니다. 눈대중으로 매번 고르면 재생할 때 색이 **깜빡입니다**.\n\n"
        "**그림자 색**: 밝은 면보다 확실히 어둡고, 회색을 섞지 말고 색상을 조금 옮깁니다(주황 → 붉은 주황). 밝기 차이가 너무 작으면 셀 경계가 흐려 보입니다.\n\n"
        "**빛 방향 고정**: 한 장면에서 빛은 한 방향입니다. 공이 찌그러져도 그림자는 같은 쪽에 생기고, 경계선도 형태를 따라 같이 찌그러집니다.\n\n"
        "**조명이 바뀌면 표를 새로**: 밤 장면은 밝은 면도 푸르고 채도가 낮은 별도 색 지정표를 만들되, 그 장면 안에서는 다시 모든 장이 같은 색입니다.\n\n"
        "**최종 점검 목록**: 재생하며 ① 색 깜빡임 ② 칠 빠진 틈 ③ 선 떨림 ④ 타이밍(계획표와 프레임 수) ⑤ 반복 이음새(루프)를 확인합니다."
    ),
    "why": "한 장씩 보면 모르는 작은 색 차이도 1초에 12~24장 지나가면 깜빡임으로 크게 보입니다. 색 지정은 애니메이션 완성도의 기본입니다.",
    "review": "좋아하는 애니메이션 한 장면을 두 프레임 캡처해, 같은 부분의 색을 스포이트로 찍어 정말 같은지 비교해 보세요.",
    "steps": [
        ("1단계: 공 두 장(둥근 공, 찌그러진 공)을 빛 쪽 밝은 면과 그림자로 나눕니다. 경계는 형태를 따라 함께 찌그러집니다.", K.layout(_regions14)),
        ("2단계: 1장을 색 지정표의 밝은 면 색과 그림자 색으로 칠합니다.", K.layout(_regions14, {"f1_lit": _lit14, "f1_shd": _shd14})),
        ("3단계: 2장도 스포이트로 똑같은 두 색을 찍어 칠합니다.", K.layout(_regions14, K.examples(_regions14)) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 2장을 눈대중으로 비슷한 색을 다시 골라 칠해 재생하면 공의 색이 깜빡이는 예",
                K.layout(_regions14, {"f1_lit": _lit14, "f1_shd": _shd14, "f2_lit": K.hexc(40, 0.6, 0.85), "f2_shd": K.hexc(5, 0.7, 0.75)}) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "FULL",
        "instructions": "공 두 장을 셀 채색하세요: 밝은 면은 주황, 그림자는 확실히 더 어두운 붉은 주황. 두 장의 밝은 면끼리, 그림자끼리 같은 색(스포이트로 같은 색)이어야 합니다. " + K.SCORING_NOTE,
        "spec": _spec14,
    },
    "I": {
        "policy": "OBJECTIVE",
        "instructions": "가이드 없이, 오른쪽 위 달빛을 받는 밤 장면의 공 두 장(늘어난 공, 둥근 공)을 칠하세요: 밝은 면은 채도 낮은 푸른색, 그림자는 더 어둡고 보랏빛이 도는 푸른색. 두 장의 같은 부분은 같은 색. " + K.SCORING_NOTE,
        "spec": _spec14i,
    },
    "demo": ["{n}"],
}

# ============================================================================================= A05-15 자유 주제 포트폴리오 작품


def safe_frame(x0, y0, w, h, action=0.9, title=0.8, cross=40):
    cx, cy = x0 + w / 2, y0 + h / 2
    out = [rect(x0, y0, x0 + w, y0 + h)]
    for k in (action, title):
        out.append(rect(cx - w * k / 2, cy - h * k / 2, cx + w * k / 2, cy + h * k / 2))
    out += [R1([(cx - cross, cy), (cx + cross, cy)]), R1([(cx, cy - cross), (cx, cy + cross)])]
    return out


_safe15 = safe_frame(60, 270, 960, 540)
LESSONS["A05-15"] = {
    "summary": "자유 주제 작품을 완성해 포트폴리오에 넣습니다. 16:9 화면의 안전 영역 안에 중요한 동작과 글자를 두고, 기획부터 채색까지 배운 절차를 따라 3~6초 작품을 끝까지 만든 뒤 영상으로 내보냅니다.",
    "skill": "안전 영역을 지킨 화면에 기획부터 내보내기까지 짧은 작품을 완성하는 능력",
    "minutes": 90,
    "theory": (
        "### 끝까지 완성하기\n"
        "**작게, 끝까지**: 포트폴리오에는 긴 미완성보다 **짧고 완성된** 작품이 낫습니다. 3~6초, 인물 하나, 동작 하나로 시작합니다.\n\n"
        "**제작 순서(이 트랙 전체)**: 기획·참고 자료(A05-11) → 썸네일 원화(12) → 타이밍 차트(01, 05) → 원화·동화(02~10의 원리) → 어니언스킨 수정(13) → 채색·점검(14) → 내보내기.\n\n"
        "**화면과 안전 영역**: 영상은 보통 16:9입니다. 화면 가장자리는 기기마다 잘리거나 가려질 수 있어서\n"
        "- **동작 안전 영역(90%)**: 중요한 움직임은 이 안에.\n"
        "- **글자 안전 영역(80%)**: 제목·자막·이름은 이 안에.\n"
        "- **중심 십자**: 화면 중앙 확인용.\n\n"
        "**내보내기**: 스튜디오 애니메이션 모드에서 FPS를 확인하고 MP4(720p/1080p)·GIF·PNG 시퀀스로 내보냅니다. 앞뒤에 제목 카드와 이름 카드를 1~2초 붙이면 포트폴리오 영상이 됩니다. 제작 과정 타임랩스는 별도 파일로 저장되어 과정을 보여 줄 때 씁니다.\n\n"
        "**자기 평가**: 타이밍, 호, 부피, 후속 동작, 색 일관성을 체크리스트로 점검하고, 다른 사람에게 보여 주어 무엇을 하는 장면인지 설명 없이 알아보는지 확인합니다.\n\n"
        "**평가 안내**: 가이드 실습은 화면 안전 영역 배치를 자동 평가합니다. 자신의 작품(독립 실습)은 체크리스트로 점검합니다."
    ),
    "why": "완성한 작품 하나가 원리를 아는 것보다 실력을 더 잘 보여 줍니다. 끝까지 만드는 과정에서 모든 원리가 한 번에 연결됩니다.",
    "review": "완성한 작품을 이틀 뒤 다시 재생해 보고, 가장 먼저 눈에 걸리는 부분 하나를 골라 고쳐 보세요.",
    "steps": [
        ("1단계: 16:9 화면 테두리와 중심 십자를 긋습니다.", dp([_safe15[0]] + _safe15[3:], GOOD, 4)),
        ("2단계: 가로·세로 90% 크기의 동작 안전 영역을 그립니다. 중요한 움직임은 이 안에 둡니다.", dp([_safe15[0]] + _safe15[3:], INK, 3) + dp([_safe15[1]], GOOD, 4)),
        ("3단계: 80% 크기의 글자 안전 영역을 그립니다. 제목과 이름은 이 안에 씁니다.", dp([_safe15[0]] + _safe15[3:], INK, 3) + dp(_safe15[1:3], GOOD, 4) + check_at(1000, 80)),
    ],
    "mistake": ("흔한 실수: 제목 글자 상자를 화면 가장자리에 붙여 기기에서 잘릴 수 있는 배치",
                dp([_safe15[0]], INK, 3) + dp(_safe15[1:3], GUIDE, 2) + dp([rect(70, 280, 520, 340)], WRONG, 4) + cross_at(1000, 80)),
    "G": {
        "policy": "OBJECTIVE", "guide": "KEY_POINTS",
        "instructions": "회색 점(화면 네 모서리)을 이어 16:9 화면 테두리를 긋고, 가로·세로 90% 크기의 동작 안전 영역, 80% 크기의 글자 안전 영역(모두 화면 가운데 기준), 중심 십자를 그으세요. " + LINE_NOTE,
        "spec": spec(_safe15, [], tol=16.0, key_points=[(60, 270), (1020, 270), (1020, 810), (60, 810)]),
    },
    "I": {
        "policy": "RUBRIC_ONLY",
        "instructions": "자유 주제로 3~6초 애니메이션 한 편을 완성해 MP4로 내보내세요. 제목 카드와 이름 카드를 붙여 포트폴리오에 넣습니다. 체크리스트로 스스로 점검합니다.",
        "spec": rubric([
            "기획(한 문장·참고 자료·타임라인)대로 장면 길이가 지켜졌는가",
            "동작에 예비 동작·느려짐과 빨라짐·호가 적용되었는가",
            "동화의 크기(부피)와 경로가 어니언스킨으로 점검되어 떨리지 않는가",
            "붙은 부분(머리카락·옷 등)에 후속 동작이 있는가",
            "모든 장의 색이 같고 칠 빠진 틈이 없는가",
            "중요한 동작과 글자가 안전 영역 안에 있고 MP4로 내보냈는가",
        ]),
    },
    "demo": ["화면 테두리", "동작 안전 영역", "글자 안전 영역", "중심 가로선", "중심 세로선"],
}


# ---------------------------------------------------------------------------------------------- self-checks
assert len(_xs_slow01) == 12 // 2 + 1 and len(_xs_fast01) == 6 // 2 + 1, "drawings on twos = frames / 2 + 1"
assert _apex02[1][1] > _apex02[0][1] and _apex02[2][1] > _apex02[1][1], "every bounce is lower than the one before"
_h = [(_G02 - 36) - a[1] for a in _apex02]
assert abs(_h[1] / _h[0] - 0.49) < 0.01 and abs(_h[2] / _h[1] - 0.49) < 0.01, "height ratio = restitution^2"
for _r, _k in ((_r03, _st03), (_r03, 1 / _sq03)):
    assert abs((_r / _k) * (_r * _k) - _r * _r) < 1e-6, "squash and stretch keep the area"
_steps05 = [math.dist(a, b) for a, b in zip(_bobs05, _bobs05[1:])]
assert _steps05[0] < 0.3 * _steps05[2] and abs(_steps05[0] - _steps05[-1]) < 0.5, "slow in/out: end spacing is much tighter than the middle"
for _arm in _mids06 + _keys06:
    assert abs(math.dist(_arm[0], _arm[1]) - 230) < 1e-6 and abs(math.dist(_arm[1], _arm[2]) - 210) < 1e-6, "in-betweens keep the arm length"
assert math.dist(_S06, _wrong06) < 0.8 * math.dist(_S06, _mids06[1][2]), "the positional in-between would shorten the arm"
assert _ant07[0][1][0] > _ant07[0][0][0] and _ant07[0][-1][0] - _ant07[0][-2][0] < 0, "just after the stop the root leans forward while the tip still trails"
assert max(p[0] - _X07[1] for p in _ant07[1]) > max(p[0] - _X07[0] for p in _ant07[0]), "the tip swings further forward later"
_py = [p.j["pelvis"][1] for p in _walk08]
assert _py[1] == max(_py) and _py[3] == min(_py), "walk: the down key is the lowest, the up key the highest"
for _p in _walk08 + _walk08i:
    _grounded = [_p.j[f"{s}_toe"][1] for s in ("l", "r")]
    assert all(y <= _G08 + 1 if _p in _walk08 else y <= _G08i + 1 for y in _grounded), "no foot sinks below the ground"
assert _crest10[0][0] < _crest10[1][0] < _crest10[2][0], "the flag's wave travels away from the pole"
_cx11 = [c[0][0] for c in _cuts11]
assert _cx11[0] < _cx11[1] < _cx11[2] < _cx11[3] and abs((_cx11[3] - _cx11[2]) - 2 * (_cx11[2] - _cx11[1])) < 0.5, "reaction (2 s) is twice the action (1 s)"
_g13 = [math.dist(a, b) for a, b in zip(_c13, _c13[1:])]
assert _g13[0] < _g13[1] and abs(_g13[0] - _g13[3]) < 0.5, "clean-up in-betweens favour the keys"
for _lesson in LESSONS.values():
    for _kind in ("G", "I"):
        for _seg in _lesson[_kind]["spec"].get("segments", []):
            for _k in ("x1", "y1", "x2", "y2"):
                assert -5 <= _seg[_k] <= 1085, f"target point outside the 1080 canvas: {_seg}"
