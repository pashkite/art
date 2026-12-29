# ADR-0062 — Tight pixel-proven vector source composition

Canonical tile pixels remain identical. Each immutable tile content lazily
scans its alpha extent only when requested by tight source rendering; known
empty tiles need no scan. The extent is shared with exact revision/history
aliases, not a guess from stroke geometry. Intersect with requested viewport
and union nonempty tile extents, retain only the bounded mixed viewport's
selected tile references, copy the union into a smaller native premultiplied
bitmap with document offset. Blank source returns no bitmap. The regular
full-viewport renderer remains the same path without the extra scan.

Mixed composition draws this crop at a pixel-integer translation for vector
layers only when the entire visible stack requires no clipping base and the
individual source has no mask. All source-over artistic modes preserve
transparent outside extent. Masks/clipping retain full source/base semantics
and the existing exact composition path. Cancellation, source opacity,
metadata, tile/revision and history invalidation remain unchanged. No schema,
bounds, normal Studio, or crop of stored user artwork changes. Source-pixel
counter counts cumulative allocated output pixels, not process RSS/memory.

## Verification
Native API35 Robolectric graphics/SQLite JVM -Xmx512m: 44 regressions PASS; actual 40K private
stores, 4096 specs (2048 populated vector layers), 101303 distinct 24-point
vector strokes, 40 paired alternating near/far cold 512-square mixed views.
40/40 exact premultiplied arrays. Vector source bitmap cumulative output
pixels 767,295,488→1,486,417 (99.81% reduction; not tile-cache bytes or RSS).
Full cold p50 148.07→124.59ms, p95 329.63→255.48ms.
Near p95 249.58→183.25; far p95 329.63→255.48ms. Native regressions include
all 17 blend modes, edge/pan, history, mask/clipping fallback. Android pixel
test added; CI pending. Dense cold and physical pen target remain unmet.
