# ADR-0065 — Exact tight vector source masks

When there is no visible clipping layer, an actual vector source alpha
crop may use the same integer document-space mask crop. A DST_IN mask
cannot create source pixels beyond the source alpha extent. Read only the
necessary mask pixels from SparseTileJournal, using the existing native
premultiplied transfer and the original applyMask implementation, then
draw the same result at the original offset. No resampling, no change to
blend/opacity or mask semantics. Transparent masks retain existing skip
semantics. Visible clipping keeps the full source and base path. Unknown
painted coverage still falls back to canonical rendering. No new persistent
format or normal Studio limit changes. All temporaries recycled on error
or cancellation; separate exact-sized buffers for cropped mask reads.
Toggle isolates the previous full-mask path for paired testing.

## Verification
Native API35 graphics+SQLite JVM (-Xmx512m): 47 regressions passed,
including all 17 blend modes, varying opacity and background, mask
absence/empty mask, clipping fallback, pan, document edge and undo/redo.
Actual Android parity added, CI pending.
40K private document: 4096 specs, 2048 populated vector layers, 101303
distinct 24-point strokes, one actual raster paint and a shared
nontrivial alpha mask covering each sampled view. 40 paired cold
512-square views twice, raw premultiplied output 40/40 exact both times.
Compared with prior full masked source path:
- mask pixel reads 767,295,488 -> 1,486,417 (99.81% fewer cumulative
  pixels across samples, not process memory); attempted vector region
  pixels 767,295,488 -> 8,509,838; canonical renders 11,783 -> 809.
- run1 overall p50 232.36 -> 116.96ms, p95 611.51 -> 176.66ms;
  near p95 206.04 -> 200.19, far p95 611.51 -> 66.33.
- run2 overall p50 233.37 -> 104.31ms, p95 635.69 -> 181.37ms;
  near p95 227.70 -> 206.71, far p95 635.69 -> 88.44.
Dense hotspot still exceeds 10ms. Results apply to this masked workload,
not physical pen latency, not all layer configurations.

## Rejected experiment before this stage
Exact native Canvas SRC crop/seed transfer reused a 256-square bitmap and
avoided copying the full canonical apron. 48 native regressions and two
40-pair actual runs were pixel exact. But full median 88.996 -> 95.160ms
and 80.940 -> 111.491ms regressed; far median 30.13 -> 38.44 and
38.31 -> 42.29ms, far p95 76.04 -> 64.92 and 54.96 -> 83.76ms.
Full p95 169.96 -> 165.58 and 208.85 -> 146.95ms was variable.
Rejected and reverted before this change; do not reintroduce without
new evidence of balanced improvement.
