# ADR-0101 — Bounded opt-in parallel canonical cold tiles

Cold dense rendering remains the major latency bottleneck. The private
viewport can explicitly elect two cold-tile workers, not an unrestricted
thread per tile. The store owner reads sequential database pages, with
a 1MiB raw page cap (default ordinary reads unchanged at 8MiB), validates
each candidate, and hands immutable pages to two helpers with one queued
page each. A prefetched union is already immutable and may be shared.
Per-tile origin, candidate filter, order, brush, native transfer, crop
and cache packing are identical to sequential. Each helper owns its
native scratch; neither can touch SQLite, cache, mutable metrics or the
caller cancellation callback. Owner polls cancellation, interrupts/joins
both workers and publishes the two completed tiles in canonical order.
Warm, history-restored or otherwise noncold tiles take the ordinary path.
The option is exposed in bound mixed create/open but default OFF; no
on-disk format change or ordinary Studio integration.

At most two helper scratches and five 1MiB-raw in-flight/queued/owner
pages, in addition to existing decode memo/viewport caches; decoded heap
and native process RSS are not equal to raw bytes. Cancellation is checked
per page/record, not within an individual native stroke. Parallel is
opt-in because CPU availability and memory may differ on real devices.

Actual cold 10,000 distinct 24-point records (1,000 hotspot), 12 paired
512² frames x3 pixel identical: p50 200.48→173.59/218.16→163.24/
202.29→154.65ms; p95 547.29→223.09/522.83→192.87/477.51→217.75ms
(first run had overlapping checkout IO; subsequent runs independently confirm).
Actual 100,000 distinct 24-point records (10,000 hotspot), 8 paired
frames x2 exact: p50 1716.72→1125.63/1713.97→1185.77ms, p95
2693.35→1452.18/2683.15→1366.64ms. Owner-thread allocations are
not total allocations; do not infer overall memory reduction.
Physical pen input latency, GPU/capacity and device speed remain unverified.

Rejected previous isolated endpoint-value reuse experiment (native 103
tests pixel exact): 3x240 actual brush edits had all p95 regressions;
100K/10K hotspot 8 frames x3 p50 1831→1660/1633→1742/1748→1840ms,
p95 2690→2753/2734→2838/2847→2799ms. Reverted; do not reintroduce
without new high-scale proof.

Final combined native API35 regression suite: 105 tests PASS, including
cold page pipeline and cancellation. Explicitly admitted 180-record
prefetched union, both compact/noncompact results, warm reuse, bound
mixed opt-in reopen exact. Direct AndroidTest Kotlin compilation PASS;
device execution pending.
