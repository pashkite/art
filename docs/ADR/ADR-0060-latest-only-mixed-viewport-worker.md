# ADR-0060 — Latest-only asynchronous mixed viewport

Private mixed renderer now has a bounded worker wrapper using the existing
LatestViewportWorker: one in-flight request, one replaceable pending request
and one unconsumed result. Submit copies at most 4096 immutable layer specs;
submit/poll do not take document store locks or execute rendering. The worker
owns CachedMixedViewport and preserves raster→vector lock order, dirty/pan
reuse and cancellation checks. Superseded results are disposed; successful
poll transfers ownership exactly once. Metadata changes and writes must be
scheduled off the UI, with invalidateBeforeEdit before mutation, then submit
the committed state. Closing is nonblocking, awaitTermination is explicitly
background-only before closing stores. This is a private engine API, not yet
the ordinary Studio UI or a cross-file atomic coordinator.

## Verification
Native API35 graphics/SQLite on cloud JVM -Xmx512m: 41 regressions passed,
including mutable caller list detached, latest-only stale rejection,
invalid bounds, invalidate/edit/re-submit, pixel parity and lifecycle.
Actual Android mixed latest request/metadata detachment parity added.

Actual 40K stores, 4,096 layer specs (2,048 actual raster layer IDs, only
one painted, and 2,048 globally populated vector layers), 101,303 distinct
24-point vector records/2,431,272 points (1000 hotspot, remaining far):
120 rapidly submitted 512-square pan requests. Final dense-region view
latest only, 119 older IDs returned no result, latest exact premul compared
against synchronous reference. Submit p50 0.00296ms, p95 0.00556ms,
max 0.428ms; final frame ready ~897.86ms. Earlier alternate pan ending at
farther view submit p95 0.01495ms, final ready ~831.39ms. These are queue
submission times, NOT actual pen-to-display latency or 10ms render. The
large cold frame itself remains slow. No normal Studio caps changed.

## Rejected experiment during this stage
For canonical plain round/ink/marker strokes, tested skipping unused
per-stamp RNG and direct no-tilt default-shape circle. Native 41 tests
and actual 100K 48-point paired cold views (20/20 exact each) passed,
but dense p95 304.03→315.90ms, distributed 27.51→33.86ms (both regressed;
dense p50 improved 268.79→256.17). Reverted this experimental code, not
included in this PR. Avoid claiming that allocation reduction alone makes
cold dense rendering faster; profile spatial admission and draw work next.
