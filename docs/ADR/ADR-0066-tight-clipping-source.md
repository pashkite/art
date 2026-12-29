# ADR-0066 — Clipping base crop and exact document-space offset

For visible clipping chains retain the last non-clipped (or orphan
clipping) layer's raw masked bitmap and its integer document coordinates.
A fully transparent real base differs from an absent base. Opacity affects
draw but not clipping base. Crop vector sources by conservative painted
bounds when proven, then by actual alpha extent; unproven coverage falls
back to canonical viewport rendering. Intersect clipped vector or raster
source requests with the clipping base rectangle before rendering or
reading. A masked crop uses the prior exact mask path. Draw DST_IN with a
negative integer base offset onto a source entirely contained by the base
rectangle. Pixels outside that rectangle are necessarily transparent.
Original full-viewport clipping implementation remains as an A/B option.
Ownership of base/temporary bitmaps remains render scoped, recycled on
success, error or cancellation. No format, brush semantics or normal
Studio cap change.

## Verification

Native API35 graphics+SQLite JVM (-Xmx512m) 48 regressions passed; added
all 17 blend modes, masks, zero base opacity, raster/vector base and source,
orphan, hidden, absent/empty bases, pan, edge, undo/redo equality. Actual
Android parity added; CI pending.

Actual 40K document, 4096 mixed specs, 2048 populated vector layers,
100862 distinct 24-point strokes including 10 overlapping hotspot layers.
Alternate vector clipping groups, actual raster paint and shared
nontrivial raster mask. Forty paired cold 512-square views twice, raw
premultiplied pixels 40/40 exact each. Compared with previous full clipping:
- canonical renders 7890 -> 786, cumulative source requested pixel count
  467927040 -> 15701266; mask read pixels 467927040 -> 11881837 (not RSS).
- Run 1 full p50 183.89 -> 71.35ms, p95 429.44 -> 201.21;
  near p95 272.93 -> 211.87, far p95 429.44 -> 64.14.
- Run 2 full p50 185.06 -> 66.05ms, p95 560.34 -> 198.53;
  near p95 416.95 -> 235.12, far p95 560.34 -> 57.55.
Dense 10ms target not achieved; no physical S Pen or all-layer-density claim.
