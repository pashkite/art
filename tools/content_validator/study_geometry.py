"""관찰 과제의 100칸 좌표를 실습 및 단계 도해로 변환한다."""
from math import cos, sin, tau

from authored_h03 import R1, check_at, cross_at, dp, rubric, spec
from curriculum_geometry import GOOD, INK, WRONG


def path(*coords):
    assert len(coords) >= 4 and len(coords) % 2 == 0
    return list(zip(coords[::2], coords[1::2]))


def oval(x, y, a, b):
    return [(x + a*cos(i*tau/32), y + b*sin(i*tau/32)) for i in range(33)]


def box(x, y, u, v):
    return path(x,y, u,y, u,v, x,v, x,y)


def canvas(lines):
    return [R1([(40+10*x, 40+10*y) for x,y in line]) for line in lines]


def lesson(topic, principle, reason, first, second, third, error, assignment, checks, minutes=20):
    steps, target, labels = [], [], []
    for i, (label, instruction, *lines) in enumerate((first, second, third), 1):
        current = canvas(lines)
        picture = dp(target, INK, 3) + dp(current, GOOD, 4)
        steps.append((f"{i}단계: {instruction}", picture + (check_at(1000, 80) if i == 3 else [])))
        for j, line in enumerate(current, 1):
            name = label if len(lines) == 1 else f"{label} {j}"
            if target and target[-1][-1] == line[0]:
                labels[-1] += " · " + name
            else:
                labels.append(name)
            target.append(line)

    mistake, *wrong = error
    # Keep the base for comparison. The red example replaces the later construction.
    bad = dp(canvas(first[2:]), INK, 3) + dp(canvas(wrong), WRONG, 4) + cross_at(1000, 80)
    sequence = " → ".join(stage[0] for stage in (first, second, third))
    criteria = checks.split("/")
    assert len(criteria) == 4
    return {
        "summary": principle, "skill": topic, "minutes": minutes,
        "theory": f"### {topic}\n{principle}\n\n**관찰 순서**\n- {first[1]}\n- {second[1]}\n- {third[1]}\n\n**비교**\n{mistake}",
        "why": reason, "review": f"그림을 가리고 다시 살펴보세요. {criteria[-1]}",
        "steps": steps, "mistake": ("흔한 실수: " + mistake, bad),
        "G": {"policy": "OBJECTIVE", "guide": "FULL",
              "instructions": f"{topic} 연습입니다. 가이드 위에 {sequence} 순으로 그리세요. 목표선과의 거리와 그린 길이를 평가합니다.",
              "spec": spec(target, [])},
        "I": {"policy": "RUBRIC_ONLY", "instructions": assignment + " 네 항목으로 스스로 점검하세요.",
              "spec": rubric(criteria)},
        "demo": labels,
    }


def verify(lessons, track):
    assert set(lessons) == {f"{track}-{i:02}" for i in range(1, 16)}
    for key, entry in lessons.items():
        segments = entry["G"]["spec"]["segments"]
        assert segments
        for seg in segments:
            assert all(-5 <= seg[k] <= 1085 for k in ("x1", "y1", "x2", "y2")), key
        for _, diagram in [*entry["steps"], entry["mistake"]]:
            for shape in diagram:
                assert all(0 <= v <= (800 if i % 2 == 0 else 640)
                           for i, v in enumerate(shape.get("points", []))), key
