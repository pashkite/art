# ADR-0041: Bound vector redraws to committed dirty footprints

The experimental lineart viewport previously discarded all rendered tiles on
every store revision. Keep its document-aligned raster origin unchanged and
instead track a bounded, in-memory journal of the last 32 successful edits.
Append supplies conservative centerline + proven stamp margin. Replace includes
both the old footprint and the new footprint (including movement to another
layer); remove includes the old footprint. Old bounds use the prior conservative
layer maximum margin. Unknown bounds invalidate that entire layer. General
stores and readers that miss journal history fall back to full invalidation.
The journal is not serialized, does not replace undo, and does not change the
database schema or normal Studio renderer.

The native regression compares against an uncached renderer after every edit,
checks that only intersecting tiles are rendered, verifies unrelated-layer and
remote-wide-stroke reuse, and covers rollback, removals, and journal expiry.
Tile misses are instrumentation, not physical frame latency.

## Native post-edit probe (2026-12-28)

With 1,000,000 distinct two-point strokes distributed over a 40,000-square
single layer, API 35 Robolectric native SQLite/graphics, JVM -Xmx512m,
100 random 512-square requests were all nonempty: cold p50/p95
49.11/93.14 ms, immediate warm 3.75/6.68 ms. Next, at 100 tile-aligned
512-square views, a short stroke was appended wholly within one tile.
The commit itself measured 2.74/6.00 ms; incremental render 10.38/16.15 ms;
the same canonical renderer without cache 23.45/40.24 ms. Each edit
regenerated exactly 1 of 4 tiles; all 100 native premultiplied pixel arrays
matched the uncached reference. Four native JUnit tests passed (the three
viewport regression tests plus the opt-in probe; 90.714 seconds total).
The comparison is against a fully uncached render, not a separate app
benchmark. Timing excludes touch dispatch, display, GPU composition and
sampling brushes; no claim of a physical 10 ms pen latency. The cold and
post-edit p95 still exceed 10 ms. This is a synthetic short-stroke workload.
