# ADR-0070 — One bounded dirty proof per revision pair and render

A retained mixed frame's damage proof depends on old store revisions,
new store revisions and equal layer metadata/background. Collect the
relevant bounded raster/vector dirty rectangles once per old revision
pair, only within the current render while holding the existing raster
then vector locks. Reuse that proof for individual frame rectangle
intersection, preserving the preceding quarter-area patch limit and
unknown/expired/metadata/full fallback. Memo has at most the number
of examined old frames, has no cross-render persistence, and is never
consulted before metadata/background equality. The un-memoized path
uses the same proof algorithm for paired measurement. No format,
viewport cap or persistent document modification.

## Verification
Native API35 graphics+SQLite JVM (-Xmx512m): 51 regressions PASS,
including exact unchanged/partial/expired frame behavior; asserted
one proof computation for four frames sharing an old revision pair.
Actual Android parity and proof-count check added, CI pending.
Actual 40K / 4096 specs / 2048 populated vectors / 101352 distinct
24-point strokes, 4 disjoint 512 views, 36 actual vector edits, paired
40 requests twice (80/80 exact). Same rendered pixels 1,061,176, all
27 unaffected revisits exact no-render, same 4MiB packed budget;
proof computations 144→62 each.
- Run1 unaffected p50 1.79→1.12ms, p95 11.66→4.37; edited
  p50 22.45→14.90, p95 46.04→30.95. All p50 3.83→2.29,
  p95 287.02→291.39 (cold variation, no improvement).
- Run2 unaffected p50 1.14→0.77, p95 7.09→3.54; edited
  p50 18.29→20.84 and p95 34.15→46.72 regressed. All p50
  2.87→1.79, p95 277.23→278.03 (cold variation).
No uniform or real-input 10ms assertion. Dirty proof work reduced and
unaffected revisits consistently faster; edited-view tail is variable.
