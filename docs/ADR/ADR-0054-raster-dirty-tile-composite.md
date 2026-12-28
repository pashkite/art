# ADR-0054 — Raster tile changes participate in localized mixed redraw

Runtime-only bounded 32-entry journal retains at most 32x128 tile addresses,
not pixel arrays. After durable commit and in-memory publication, record file
length before and after, and changed tile keys. Tile undo/redo use the same
keys; metadata changes including history clear continuity. Failed commits do
not publish a change. Reopen starts with no runtime history; a missing or
expired contiguous length chain forces full redraw. The disk format is
unchanged. The caller's existing raster/vector locks cover both snapshots.

Same viewport, layer list and background: intersect dirty vector bounds and
changed raster tile rectangles with the viewport, including raster masks of
visible sources. Union covers both stores if both changed. An empty union
copies the unchanged frame, <=25% area rerenders only the union, otherwise
full redraw. Source visibility/opacity/blending/clipping/masks remain handled
by the same pixel-local compositor. Raster metadata or unproven history
continues to invalidate the entire frame. No cross-file transaction claim.

## Verification
Native API35 Robolectric SQLite/graphics, -Xmx512m: 35 regression tests plus
one independent performance probe passed. Raster paint, mask deletion,
hidden/offscreen tile, tile undo/redo, both stores edited, failed transaction,
metadata and journal expiry all match cold reference exactly. Android API36
raster mask erase/undo parity instrumentation added; CI pending.

Actual 40,000-square stores with 1,024 mixed specs, 512 globally populated
vector layers, 8,376 distinct 24-point existing vector strokes and one painted
raster layer: 120 committed 256-square raster tile edits; 512-square views,
full vs local composite p50 10.205 -> 4.761ms, p95 27.385 -> 14.270ms;
120/120 exact native premul arrays, 23,592,960 pixels reused across 120
composites. Commit p50 1.131/p95 5.417ms independently. Above 10ms target;
not physical input-to-display or dense full-document performance. Normal Studio
and product limits unchanged.
