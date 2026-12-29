# ADR-0068 — Exact-state disjoint mixed frame reuse

Extend the previous single retained mixed frame to a bounded LRU for
exactly matching viewport rectangles. Only the same raster journal
append length, vector revision, complete immutable ordered layer
metadata and background can hit. Store state once and share the same
immutable State reference across frames; previous is also the most
recent retained frame, not another copy. Keep packed byte payloads within
the existing maximum 1M-pixel = 4MiB current frame budget, at most 16
entries to bound metadata. A 512-square viewport fits four disjoint
frames. Each returned Bitmap remains detached; check cancellation before
publishing or updating previous. On a changed state no alternate frame
can hit; after successful rendering discard old-state frames. The prior
frame still supports the existing conservative dirty-patch/overlap
algorithm. No persistent cache, artwork change, or hardware assumption.
Keep the old single-frame path selectable for A/B comparisons.

## Verification
Native API35 graphics+SQLite JVM (-Xmx512m) 50 regressions PASS:
four distant same-state hits, raster and vector mutation, undo, layer
order/background invalidation, cancellation, frame capacity and exact
pixels. Actual Android parity added, CI pending.

Actual 40K private document, 4096 mixed specs, 2048 populated vectors,
101352 distinct 24-point strokes, 1000 layers with hotspot strokes in
four disjoint 512-square viewports; distributed strokes throughout.
Two 40-pair requests cycling four positions: all 80 raw premul arrays
identical, exactly 36/40 hits each, 4 frames totaling 4,194,304 packed
bytes (not RSS); rendered pixel count 10,485,760→1,048,576.
- Run1 all p50 14.59→0.44ms, p95 280.03→227.04.
  Warm disjoint revisits p50 13.96→0.42, p95 22.18→1.14ms.
  First 4 cold p50 280.03→227.04, p95 735.27→402.52.
- Run2 all p50 18.25→0.67ms, p95 255.77→220.73.
  Warm disjoint revisits p50 16.65→0.53, p95 32.30→1.58ms.
  First 4 cold p50 255.77→220.73, p95 800.22→376.29.
Four cold samples are noisy, not evidence of cold improvement.
Cache hit latency is not physical pen latency, and new/unseen views or
changed state still require rendering.
