# Skip provably empty sources in bounded mixed viewports

For each mixed viewport, raster candidate IDs come from tile occupancy
restricted to supplied raster/mask IDs, independently of stored opacity and
visibility. Edge-tile false positives are allowed; a missing ID means no
pixels. Vector emptiness means **no records anywhere in that layer**, using
the existing layer/seq SQLite index; memoize existence only inside this request.
Nonempty-but-offscreen vector layers still use canonical rendering. No fit-to-
view approximations, malformed-record suppression or user-data changes.

Transparent source and an absent clipping base are distinct states. A
visible empty or fully-masked nonclipping layer establishes an empty base; an
orphan clipped layer can also establish it. Subsequent clipping into a
provably transparent base is skipped without altering that base. Existing
zero-opacity base semantics and hidden-layer behavior are preserved; avoid
skipping an opacity-zero base when later clipping may need its pixels. A
transparent source-over has no effect in all supported blend modes. Raw
raster/SQLite locks, file formats and normal Studio calls unchanged.
Optional skipEmptySources=false is a same-code reference path only.

Native API35 Kotlin 2.1.21, Robolectric native graphics/SQLite, JVM -Xmx512m:
26 regression tests passed, including all 17 blend modes with mixed empty
sources, empty masks, hidden-store metadata, empty/orphan clipping bases,
and occupancy changes following actual delete/paint; old mixed comparisons
and sparse journal tests remain. Added Android instrumented empty-base
comparison, execution pending.

Opt-in `tools/raster/MixedSparseLayersProbe.kt`: actual 40K raster/vector
stores, 200 distinct 24-point strokes on one visible vector layer and one
painted raster tile on one raster layer; all other specified layers empty.
Eight 512² views, nearest-rank p95 = max. Times are native cloud render work,
not a physical pen latency or all-layer-dense performance guarantee.

| actual mixed layer specs | reference | reference p50/p95 ms | optimized p50/p95 ms |
|---|---|---|---|
| 1024 (512 raster + 512 vector) | render all 1024 | 5048.10 / 6365.91 | 20.23 / 193.82 |
| 4096 (2048 raster + 2048 vector) | compact equivalent 2 populated layers | 11.11 / 551.75 | 52.55 / 538.24 |

Exact premultiplied arrays 8/8 for each scenario. 1024 full reference calls
1024 layer sources per view, vs 2; 4096 only two sources in both compact
reference and optimized, 4094 skipped. The 4096 test does NOT compare
unoptimized 4096-source rendering. Sparse metadata/SQL admission still costs
time and p95 exceeds 10ms; real dense many-layer work, mixed document metadata
and global undo/redo, S Pen/GPU/thermal checks are subsequent gates.
