# Bounded per-render memo of decoded vector records

Many canonical tiles within one viewport read the same long record from SQLite.
Instead of inflating JSON and rebuilding immutable geometry for each tile, share
only within that synchronized store read revision. Stable seq, store session
and revision identify the record; a stale memo is rejected, even after an
identical-length edit. SQL still selects exact candidates in stable order and
the page limit still counts every record's raw length regardless of memo hits.
The source data, brush, tile order, canonical apron and cancellation are unchanged.

Default retention is 4 MiB summed raw JSON lengths and at most 1024 entries.
The optional 0–8 MiB budget is for bounded experiments, not a device RAM
guarantee: object overhead differs from serialized bytes. Once full, new entries
are decoded but not retained; the entire memo is discarded at request end,
including cancelled requests. Existing per-page 8 MiB decoded-length and
32/64 tile cache budgets stay unchanged. No cross-render or cross-edit reuse.

Native API35 Robolectric on own cloud JVM -Xmx512m, identical deterministic
10,000 distinct 48-point records/480,000 raw points on 40K per ADR-0045.
Separate sequential JVM runs (memo=0 vs 4MiB), 16 cold and immediate warm
512² views each region, nearest-rank p95 equals max for n=16.

| workload | no memo | 4MiB memo |
|---|---:|---:|
| dense cold decoded/reused | 9353 / 0 | 5053 / 4300 |
| dense cold p50/p95 ms | 256.90 / 327.50 | 220.12 / 285.07 |
| dense warm p95 ms | 8.32 | 4.08 |
| distributed cold p95 ms | 88.26 | 101.33 |
| distributed warm p95 ms | 11.18 | 6.10 |

All 32 view hashes equal between builds and ADR-0045; cached+uncached
and repeated view pixels exact. Dense decode count reduced 46%; dense cold
p95 reduced 13% in this run, distributed cold did not improve. No physical
S Pen latency guarantee. The actual 18 native tests passed plus a separate
8-test suite including the new >1024 entries limit scenario; stale/cross-store,
byte budget, page order, undo and exact viewport parity checks pass.
The remaining cold cost requires further architectural improvement.
