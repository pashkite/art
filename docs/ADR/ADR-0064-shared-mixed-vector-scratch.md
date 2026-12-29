# ADR-0064 — Share canonical scratch across sources within one mixed render

Instead of allocating one tile scratch bitmap and native-transfer byte array
for every visible vector source, the mixed compositor lends a single
render-scoped scratch to the same sequential DiskVectorViewport. Normal
standalone vector rendering still owns and closes its own scratch. Shared
scratch clears before every actual tile paint, preserves the original
canonical dimensions, AA, apron, seed and crop. Resize recycles prior scratch;
transfer buffer only grows to the existing maximum canonical bitmap byte
count. No resource lives beyond mixed render; finally releases it even on
cancellation/error, and no scratch is shared across threads or documents.
Current/historical immutable tile cache and exact output unchanged. A test
option disables scratch sharing for paired testing.

## Verification
Native API35 graphics+SQLite JVM -Xmx512m: 46 regressions passed, including
multiple independent source layers with transparent pixels, mask/clipping
fallback, document edge shapes, pan and cancellation recovery. Added
actual Android shared-scratch pixel isolation comparison; CI pending.
Actual 40K/4096 specs/2048 populated vector layers/101303 distinct 24-point
strokes, 40 paired cold near/far 512-square views twice, 40/40 exact each.
Both runs same 809 canonical tile renders and 8,509,838 attempted source
region pixels; scratch bitmap allocations 543→60 (89.0% fewer), not a
claim of process RSS or native heap peak.
- Run1 full p50 118.70→115.48ms, p95 340.91→153.61; near p95 253.41→170.90,
  far p50 56.93→27.77 and p95 340.91→77.83ms.
- Run2 full p50 121.83→115.32ms, p95 234.12→155.64; near p95 234.12→158.40,
  far p50 54.89→25.69 and p95 175.16→61.40ms.
Still above cold 10ms; no real S Pen claim, no app limits changed.
