# ADR-0105: Million-record experimental vector scale validation

Status: evidence from native API35 cloud, not normal Studio, not public release.

Tested using the private opt-in derived-tile engine at PR #115's source
tree (before the next codec optimization). Every generated stroke has
24 actual raw samples and 24 rendered coordinates, distinct record ID
and random location/direction. SQLite COUNT and quick_check verified
after close. Source files are disposable synthetic documents.

## Cold canonical pair test, history disabled
40,000 × 40,000 document, one vector layer, 4 counterbalanced exact paired
512² cold frames. Query/render only those visible regions, not the full
canvas. No whole-process RSS measurement in these two runs.
- 1,000,000 distinct strokes, 10,000 hotspot, DB 939,319,296 bytes, insert
  90.21s. p50 1814.84 → 996.52ms, p95 2072.20 → 1336.85ms,
  owner-thread allocated 777,510,136 → 712,282,480 bytes.
- 2,000,000 distinct strokes, 20,000 hotspot, DB 1,880,375,296 bytes,
  insert 186.35s. p50 3753.85 → 1795.57ms, p95 3831.15 → 2365.41ms,
  owner-thread allocated 1,694,535,104 → 1,601,688,528 bytes.
- 4/4 exact pixel arrays in each pair. The 4-sample p95 is the maximum
  of the measured samples, not a precise tail estimate. History disabled;
  2GiB main DB quota kept. Not the normal app's latency.

## Durable bound history and same-session edit retention
1,000,000 distinct strokes (10,000 hotspot), history enabled, bound
receipt; DB 952,745,984 bytes, insert 107.58s. Append one far-away
stroke, actual local undo 4.89ms / redo 0.84ms. Verify final source count
1,000,001 and quick_check, retag 16 pre-rendered hotspot tiles 26.51ms.
Three independent reopen rounds, baseline stale/no usable cache totals
4888.02/4640.11/5136.45ms versus 29.35/28.11/23.84ms; first views
8.43/5.98/6.93ms, all 12 pixels exact, individual 4.70–10.22ms.
Host Java child max RSS 689,580KiB (~673MiB) including Robolectric
test environment, JVM and native use; not physical device RSS. Existing
history remains bounded, not a million independent undo actions.

## Next
The full 10M × 24-point goal is still unverified. The measured 2M
database extrapolates linearly to ~9.40GB (~8.76GiB) at 10M before
additional history/variation, above the current private 8GiB default
main-file quota; this is an estimate, not a 10M measurement.
Investigate smaller lossless payloads and device/free-space-aware
limits rather than simply raising the normal Studio cap or sacrificing
raw telemetry. Cold dense exact render remains much slower than 10ms.

## Rejected scoped reusable legacy decoder experiment
Native 116 tests and device-source compilation passed; 100K × 24-point
actual paired cold renders (both use two-worker mode), 8/8 exact pixels
and 10,075 exact ordered records per run. Forward alternating start:
p50 1177.69→1207.99 / 1231.79→1183.34ms; p95
1461.73→1348.48 / 1537.97→1284.74ms. Reversed start p50
1219.64→1213.35, p95 1348.18→1598.30ms. Owner-thread allocation
decreased consistently by ~101–116MB, but p95 regressed in reverse;
no total RSS improvement verified. Reverted runtime decoder prototype;
do not claim a universal speed improvement or enable by default.
