# ADR-0059 — Metadata-admitted cold tile union

A completely uncached contiguous 2–4 canonical-tile viewport may use the
union of those crop bounds plus the layer's proven brush margin. The store
shares the exact typed spatial-query construction with existing paging:
ordered stable seq, centerline bounds and unknown inclusion. First a
metadata-only bounded cursor checks total raw lengths and the stricter
256-record threshold (max 257 rows examined). If over budget, no payload
is decoded for the union; fall back to ordinary paged per-tile queries.
Otherwise one ordered payload cursor decodes the complete union, verifying
the admitted count and raw sum in the same synchronized revision. Compute
brush reach/bounds once per record; each tile still paints only overlapping
candidates in original sequence, fixed canonical apron, RNG and native
pixels unchanged. No union on partial warm view, append replay, disabled
budget or >4 tiles. No retention across renders or new disk schema.

## Verification
Native API35 graphics/SQLite JVM -Xmx512m: 40 regressions PASS; includes
250+boundary records, complete union exact, raw-budget fallback, entry-
count overflow fallback, warm cache skip, old tests. Android actual
bounded union/fallback pixel test added; CI pending.
100K actual distinct 48-point records, 4.8M points, 1000 hotspot and 100
long, 20 distinct/repeated uncached 512-square views per distribution,
paired alternating order, 20/20 exact pixel arrays per region.
Final stricter 256 admission: dense all 20 fallback, decode count
8241→8241, p50 279.279→276.450ms and p95 325.200→319.600ms (no meaningful
dense gain claimed); distributed all 20 admitted, 343 decoded on each,
p50 23.900→17.375ms, p95 34.929→28.697ms. Previous broader prototype had
dense p95 regression in one run, so do not enable large-union prefetch.
Cold dense, high layer counts and physical input targets remain open;
ordinary Studio and product caps unchanged. No universal speed promise.
