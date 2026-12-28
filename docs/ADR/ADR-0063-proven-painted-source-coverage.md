# ADR-0063 — Conservative painted coverage from spatial-first admission

The optional viewport-first metadata query can provide more than the exact
candidate ID set. When requested, scan every raw candidate row (including
duplicates, subject to the existing 16,384 row cap), join the layer's durable
maximum admitted brush reach, and union outward-inflated centerline bounds per
candidate. Never stop early just because all IDs were found when coverage is
requested. Unknown geometry/missing or invalid reach leaves that layer without
a proof. Overflow discards all partial proof and returns the original
layer-first candidate set (empty coverage). Legacy stores and small changed
layer sets retain the existing path. No payload read or new schema.

For unmasked vectors in stacks without any clipping base, intersect the
proven rectangle with requested viewport before invoking identical canonical
tile/tight source rendering. An empty intersection is provably transparent.
Absent proof uses full requested extent. Admission cache retains bounds only
for covered original union and exact revision; changed-source refresh
removes all old proofs for touched IDs, restores only newly proven ones.
Containment, history/undo/redo and layer membership checks remain conservative.
All masked/clipped layers retain previous full semantics.

## Verification
Native API35 Robolectric graphics/SQLite JVM -Xmx512m: 45 regression tests
passed, including long and overlapping strokes per layer, pan/edge, changed
layer invalidation/undo/redo, masked/clipping behavior, raw-row overflow
returns full candidates but no coverage. Actual Android unmasked coverage
crop and cache pan pixel comparison added; CI pending.
Two paired actual 40K cold mixed probes, 4096 specs, 2048 populated vector
layers, 101303 distinct 24-point records, identical indexed store/tight output
both paths; only conservative view crop toggled. 40/40 exact each.
Both runs total attempted vector region pixels 767,295,488→8,509,838 and
canonical tile renders 11,783→809 (93.13% fewer). Not resident memory or
actual painted pixels. Run 1 cold p50 118.76→117.60ms, p95 452.56→295.90;
far p50 83.83→49.74ms, p95 452.56→382.88; near p95 296.81→163.05.
Run 2 cold p50 125.42→121.54ms, p95 190.55→193.12 (no gain);
far p50 84.93→57.73 and p95 190.55→119.25; near p95 178.85→193.12.
Far improvement and reduced tile work consistent; dense p95 variable.
No physical or ordinary Studio/canvas cap changes.
