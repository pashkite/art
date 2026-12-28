# Reuse exact overlapping mixed viewport pixels for small integer pans

Retain only one previous mixed composite in tightly packed native ARGB_8888
rows, up to 1Mi pixels / 4MiB. Caller receives a newly owned bitmap. No saved
whole-document bitmap or whole-layer copy. Native byte rows stay local to the
same device/config, never serialized; row padding is handled explicitly.
Same exact view can copy bytes directly. For >=75% overlapping integer-pixel
view, copy overlap and render only the four disjoint exposed strips using the
same mixed compositor and canonical vector tile sources. Less overlap
re-renders the whole viewport. Any vector revision, raster journal committed
append length, ordered layer spec, background change invalidates the previous
composite; raster journal never compacts in place and rollback restores prior
length. Closed vector store now rejects revision lookup. The two stores remain
locked in raster-then-vector order during validation/render/publication.
Cancelled/failed renders do not publish partial viewport buffers.

Reuse one conservative spatial vector admission set (up to 4096 IDs),
with same store revision and visible ID set, when its canonical union box
contains the requested box. A full new viewport precomputes the union for
narrow strips; an exact-box null fallback remains safe. No retained decoded
stroke payloads across edits. This cache is opt-in in the mixed pan wrapper;
normal Studio and existing .artium are untouched. No zoom, rotation, live
GPU/S Pen integration or cross-file transaction claimed.

Actual independent native API35 Kotlin2.1.21/Robolectric SQLite+graphics,
32 JUnit PASS: exact overlap and repeats across disjoint strips, dimensions,
mask/clipping/blend and both store edits/undo/redo, layer ordering/background,
cancel and subsequent correct output. Actual Android instrumentation adds
same comparison and edit invalidation, CI pending.

Opt-in tools/raster/MixedPanProbe.kt, same actual 40K document as ADR-0049,
1024 mixed specs including 512 globally populated vector layers and 8376
distinct 24-point records. 120 successive 2px diagonal pans of 512² after
one initial render; crosses canonical boundary. Own-cloud native JVM -Xmx512m.
Baseline stage14 whole-viewport vs optimized overlap+union reuse:
p50 32.434→1.954ms, p95 53.085→7.078ms. Full native premultiplied arrays
120/120 EXACT; each pan 260100/262144 pixels reused, 2044 redrawn, total
31,212,000 reused. Initial frame measured separately incl read 519.19/146.79ms
(no robust initial-frame comparison, both exceed 10ms). A previous overlap-only
implementation regressed (16-sample p95 41.64→50.75ms), so union reuse plus
native byte copying is essential. This meets 10ms only in this small-pan
cloud workload, not actual input-to-display, new dense views or edits.
