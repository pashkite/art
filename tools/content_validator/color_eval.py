"""Python mirror of the app's COLOR_REGIONS evaluator (ColorScience.kt + ColorRegionEvaluator.kt).

Used when authoring colour exercises: every region's example answer colour is painted with a zig-zag
fill and scored, so a spec that its own answer cannot satisfy is caught before it ships. Keep the
constants and formulas identical to the Kotlin implementation.
"""

import math

SAMPLE_STEP = 18.0
MIN_PAINTED = 0.05
NEUTRAL_SATURATION = 0.08
WARM_POLE_DEG = 30.0


def parse_hex(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def to_linear(rgb):
    def ch(c):
        c /= 255.0
        return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4
    return tuple(ch(c) for c in rgb)


def _encode(c):
    c = min(1.0, max(0.0, c))
    return c * 12.92 if c <= 0.0031308 else 1.055 * c ** (1 / 2.4) - 0.055


def measure(lin):
    r, g, b = lin
    l_ = (0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b) ** (1 / 3)
    m_ = (0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b) ** (1 / 3)
    s_ = (0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b) ** (1 / 3)
    L = 0.2104542553 * l_ + 0.7936177850 * m_ - 0.0040720468 * s_
    A = 1.9779984951 * l_ - 2.4285922050 * m_ + 0.4505937099 * s_
    B = 0.0259040371 * l_ + 0.7827717662 * m_ - 0.8086757660 * s_
    R, G, Bl = _encode(r), _encode(g), _encode(b)
    mx, mn = max(R, G, Bl), min(R, G, Bl)
    d = mx - mn
    if d < 1e-9:
        hue = 0.0
    elif mx == R:
        hue = 60.0 * (((G - Bl) / d) % 6.0)
    elif mx == G:
        hue = 60.0 * ((Bl - R) / d + 2.0)
    else:
        hue = 60.0 * ((R - G) / d + 4.0)
    sat = 0.0 if mx <= 1e-9 else d / mx
    neutral = sat < NEUTRAL_SATURATION or mx < 0.06
    warmth = 0.0 if neutral else math.cos(math.radians(hue - WARM_POLE_DEG)) * sat
    return {"hue": (hue + 360) % 360, "sat": sat, "value": mx, "light": L, "a": A, "b": B, "neutral": neutral, "warmth": warmth}


def measure_hex(h):
    return measure(to_linear(parse_hex(h)))


def hue_distance(a, b):
    d = abs(a - b) % 360
    return 360 - d if d > 180 else d


def hue_distance_to_range(h, lo, hi):
    span = ((hi - lo) % 360 + 360) % 360
    off = ((h - lo) % 360 + 360) % 360
    if off <= span:
        return 0.0
    return min(hue_distance(h, lo), hue_distance(h, hi))


def delta_e(a, b):
    return math.sqrt((a["light"] - b["light"]) ** 2 + (a["a"] - b["a"]) ** 2 + (a["b"] - b["b"]) ** 2) * 100


def inside(poly, x, y):
    c = False
    j = len(poly) - 1
    for i in range(len(poly)):
        xi, yi = poly[i]
        xj, yj = poly[j]
        if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi:
            c = not c
        j = i
    return c


def _covers(stroke, x, y):
    r = max(stroke["size"] / 2, 4)
    pts = stroke["points"]
    for (ax, ay), (bx, by) in zip(pts, pts[1:]):
        if x < min(ax, bx) - r or x > max(ax, bx) + r or y < min(ay, by) - r or y > max(ay, by) + r:
            continue
        dx, dy = bx - ax, by - ay
        l2 = dx * dx + dy * dy
        t = 0.0 if l2 < 1e-6 else min(1.0, max(0.0, ((x - ax) * dx + (y - ay) * dy) / l2))
        px, py = ax + t * dx - x, ay + t * dy - y
        if px * px + py * py <= r * r:
            return True
    return False


def region_contains(region):
    """Point test for a spec region: inside its polygon and outside every hole."""
    poly = list(zip(region["polygon"][0::2], region["polygon"][1::2]))
    holes = [list(zip(h[0::2], h[1::2])) for h in region.get("holes", [])]
    return lambda x, y: inside(poly, x, y) and not any(inside(h, x, y) for h in holes)


def _measure_region(poly, strokes, contains=None):
    contains = contains or (lambda x, y: inside(poly, x, y))
    xs, ys = [p[0] for p in poly], [p[1] for p in poly]
    samples = []
    y = min(ys) + SAMPLE_STEP / 2
    while y < max(ys):
        x = min(xs) + SAMPLE_STEP / 2
        while x < max(xs):
            if contains(x, y):
                samples.append((x, y))
            x += SAMPLE_STEP
        y += SAMPLE_STEP
    if not samples:
        return 0.0, None
    painted = []
    for sx, sy in samples:
        for s in reversed(strokes):
            if _covers(s, sx, sy):
                painted.append(s["hex"].upper())
                break
    if not painted:
        return 0.0, None
    # Dominant colour (as in the app): spill from a neighbouring region's marker is brushwork, not colour.
    dominant = max(set(painted), key=painted.count)
    return len(painted) / len(samples), measure_hex(dominant)


def _falloff(d, tol):
    return max(0.0, 1.0 - d / tol)


def _range_credit(v, rng, tol):
    lo, hi = rng.get("min", 0.0), rng.get("max", 1.0)
    return _falloff(max(lo - v, v - hi, 0.0), tol)


def evaluate(spec, strokes):
    """strokes: [{"points": [(x, y)...], "size": px, "hex": "#RRGGBB"}] in paint order. Returns (score, details)."""
    strokes = [dict(s, lin=to_linear(parse_hex(s["hex"]))) for s in strokes]
    min_cov = spec.get("minCoverage", 0.6)
    regions = spec["regions"]
    measured = {}
    for r in regions:
        poly = list(zip(r["polygon"][0::2], r["polygon"][1::2]))
        measured[r["id"]] = _measure_region(poly, strokes, region_contains(r))
    details, items = [], []

    def cf(rid):
        cov, c = measured[rid]
        return 0.0 if c is None or cov < MIN_PAINTED else min(1.0, cov / min_cov)

    for r in regions:
        cov, c = measured[r["id"]]
        if cov < MIN_PAINTED or c is None:
            items += [0.0] * sum(1 for k in ("hue", "saturation", "lightness", "matchColor") if k in r)
            details.append(f"{r['id']}: unpainted")
            continue
        credits = []
        if "hue" in r:
            credits.append(0.0 if c["neutral"] else _falloff(hue_distance_to_range(c["hue"], r["hue"]["from"], r["hue"]["to"]), 30))
        if "saturation" in r:
            credits.append(_range_credit(c["sat"], r["saturation"], 0.15))
        if "lightness" in r:
            credits.append(_range_credit(c["light"], r["lightness"], 0.1))
        if "matchColor" in r:
            de = delta_e(c, measure_hex(r["matchColor"]))
            mx = r.get("maxDeltaE", 8.0)
            credits.append(1.0 if de <= mx else _falloff(de - mx, 15))
        items += [x * cf(r["id"]) for x in credits]
        details.append(f"{r['id']}: cov {cov:.2f} hue {c['hue']:.0f} sat {c['sat']:.2f} L {c['light']:.2f} credits {[round(x, 2) for x in credits]}")
    for o in spec.get("relations", []):
        ca, cb = measured[o["a"]][1], measured[o["b"]][1]
        if ca is None or cb is None:
            items.append(0.0)
            continue
        t = o["type"]
        if t == "LIGHTER":
            v, tol = ca["light"] - cb["light"], 0.1
        elif t == "MORE_SATURATED":
            v, tol = ca["sat"] - cb["sat"], 0.15
        elif t == "WARMER":
            v, tol = ca["warmth"] - cb["warmth"], 0.15
        elif t == "HUE_DIFF":
            if ca["neutral"] or cb["neutral"]:
                items.append(0.0)
                continue
            v, tol = hue_distance(ca["hue"], cb["hue"]), 30
        elif t == "SIMILAR_LIGHTNESS":
            v, tol = abs(ca["light"] - cb["light"]), 0.1
        else:
            continue
        below = _falloff(o["min"] - v, max(min(tol, o["min"]), tol * 0.25)) if "min" in o and v < o["min"] else 1.0
        above = _falloff(v - o["max"], tol) if "max" in o and v > o["max"] else 1.0
        items.append(min(below, above) * min(cf(o["a"]), cf(o["b"])))
        details.append(f"rel {t} {o['a']}-{o['b']}: {v:.2f} -> {items[-1]:.2f}")
    coverage = sum(cf(r["id"]) for r in regions) / len(regions)
    total = coverage if not items else 0.15 * coverage + 0.85 * sum(items) / len(items)
    return max(0, min(100, round(total * 100))), details


def zigzag_fill(poly, brush, step_ratio=0.8, contains=None):
    """A learner-like fill of a polygon: horizontal passes one brush apart, clipped to the polygon.
    Returns a list of paths: rows with a single inside run join into one zig-zag; a row that the polygon
    splits (concave shapes) starts separate paths, so no pass crosses outside the region."""
    ys = [p[1] for p in poly]
    xs = [p[0] for p in poly]
    paths, current = [], None
    y = min(ys) + brush / 2
    flip = False
    while y <= max(ys) - brush / 2 + 1:
        test = contains or (lambda px, py: inside(poly, px, py))
        inside_xs = [x for x in _frange(min(xs), max(xs), 4) if test(x, y)]
        runs = []
        for x in inside_xs:
            if runs and x - runs[-1][1] <= 4.01:
                runs[-1][1] = x
            else:
                runs.append([x, x])
        if len(runs) == 1:
            a, b = runs[0]
            seg = [(b, y), (a, y)] if flip else [(a, y), (b, y)]
            if current is None:
                current = list(seg)
                paths.append(current)
            else:
                current += seg
            flip = not flip
        else:
            current = None
            for a, b in runs:
                paths.append([(a, y), (b, y)])
        y += brush * step_ratio
    return [p for p in paths if len(p) >= 2]


def _frange(a, b, step):
    x = a
    while x <= b:
        yield x
        x += step
