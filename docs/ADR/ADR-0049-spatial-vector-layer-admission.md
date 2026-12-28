# Batched viewport admission of globally nonempty, offscreen vector layers

Previously a vector layer containing any stroke anywhere incurred its complete
viewport render even when all content was elsewhere. Reuse the existing
hierarchical centerline grid and exact candidate bounding filter. The query
covers the ENTIRE canonical-tile union of the viewport inflated by the
maximum admitted brush reach; use the same typed numeric binds, UNKNOWN
cell and bounds test as the per-layer page query. Batch 64 requested layer
IDs at a time, EXISTS stops at the first candidate and reads no payloads.
CASE short-circuits globally empty layers using the existing layer/seq
index. If cell enumeration exceeds the existing budget, fall back to global
existence and the original renderer rather than dropping content. Cancellation
is checked between batches and at completion. No schema change or
cross-render cache. False positives are safe; the same canonical renderer
still handles actual pixels. Empty clipping-base and mask semantics remain.

Native API35 Kotlin 2.1.21/Robolectric native SQLite and graphics, 28 tests
PASS. Batched candidate sets equal per-layer paged reads across 147 requested
IDs, quote/Unicode, negative/edge/long records, replace/remove/undo/redo,
oversize fallback and cancellation. Mixed actual 40K edge viewport checks
outside-centerline thick stroke, long crossing, nonempty remote clipping
base, moving record into view, undo/redo and large region. Device test adds
actual Android batched query/clip parity, execution pending.

Opt-in tools/raster/MixedOffscreenLayersProbe.kt, own cloud native JVM
-Xmx512m, 40K real sparse raster and disk vector stores, eight 512² views.
1024 layer specs (512 raster IDs, 512 populated vector IDs), one raster
tile, 8376 distinct 24-point vector records (200 near + 16 on each of 511
remote layers). Reference is stage13 global existence skip; optimized uses
spatial admission. 4096 blank-heavy specs contain only one populated raster
and one vector layer (200 records). No physical pen or dense-onscreen claim.

| workload | stage13 p50/p95 ms | spatial p50/p95 ms |
|---|---:|---:|
| 1024 specs, 512 globally populated vector layers | 2765.97 / 3592.88 | 32.77 / 165.93 |
| 4096 specs, only 2 populated layers | 67.15 / 908.30 | 22.69 / 150.01 |

Exact full premultiplied pixels 8/8 in each run; 1024 source renders
513→2, 4096 both 2 (batched empty admission). p95 nearest rank equals max
for n=8; first-view initialization and environment affect timings.
Neither this nor the 40K lab establishes physical S Pen 10ms or thousands
of simultaneously dense on-screen layers.
