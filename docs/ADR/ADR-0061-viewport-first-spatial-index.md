# ADR-0061 — Optional viewport-first spatial index for large layer sets

The existing cells primary key is layer-first, so every large cold mixed
view loops over many offscreen layers. New isolated lineart vector stores
create a supplementary covering index (level,x,y,layer,seq); exact optional
index definition is detected on open, with no migration or write to an old
store. Non-lineart and explicit legacy creation remain unchanged. Same
schema/version and record/history transactions; older readers can ignore
the additional index. SQLite's current disk budget remains in force.

For at least 128 requested vector layer IDs, query grid cells first with
the typed coordinates including UNKNOWN, then join primary stroke rows
(metadata only). Filter requested IDs and exact centerline bounds, including
unknown bounds. Bound raw result rows at 16,384 (plus one overflow sentinel),
not distinct layers. An overflow falls back to existing layer-first
existence queries, never drops candidates. No additional retained stroke
payload, same monitor/revision, cancel checks. Smaller sets, legacy stores,
and grid-budget failures keep previous behavior. Index maintained
transactionally by SQLite on append/replace/remove/history replay.

## Evidence
Native API35 graphics/SQLite JVM -Xmx512m: 43 regressions passed, including
220 IDs, negative/long geometry, branch, undo/redo, reopen, legacy fallback,
cancellation and deliberately 16,400 matching candidate rows overflow. An
initial invalid out-of-range test was corrected to admitted long geometry;
no production bound was loosened. Actual Android >128-ID candidate parity
and mixed pixel comparison added; CI pending.
Two paired actual 40K stores, 4,096 mixed specs, 2,048 populated vector
layers, 101,303 distinct 24-point strokes (2,431,272 points, 1000 hotspot).
Alternating write order; both files closed before size measurement.
- 20 views: admission p50 52.78→1.84ms, p95 80.07→6.23ms. Full cold
  p50 229.92→168.40ms, p95 370.63→473.94ms (regression tail); 20/20 exact.
  Write 10,323→10,503ms, main DB 97,247,232→99,696,640 bytes.
- 40 views: admission p50 50.94→1.77ms, p95 75.56→5.43ms. Full cold
  p50 222.98→157.28ms, p95 298.59→301.80ms; near p95 261.25→171.74,
  far p95 298.59→380.73 (regression tail). 40/40 exact candidate sets and
  premultiplied pixel arrays; fast used all 40. Write 9,769→10,007ms;
  same sizes (~2.5% extra disk).
Clear metadata lookup gain, small extra write/disk cost, no claim of
improved full cold p95. Next optimize per-source rasterization/compositing
for sparse visible strokes. Normal Studio and physical S Pen unverified.
