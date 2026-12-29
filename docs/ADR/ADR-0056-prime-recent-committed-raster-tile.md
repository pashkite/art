# ADR-0056 — Prime the bounded raster cache with the last committed tile

For the last nontransparent tile of a transaction (if the last entry is
nontransparent), encode into disk bytes and fill one detached canonical
IntArray in the same loop. Prepare it before durable publication; no caller
array aliases, canonical alpha-zero normalization and premul validation
are identical. Publish into the existing bounded decoded LRU only after
disk sync and normal index/dirty publication. Evict using the existing
capacity before insertion. The extra transient copy is at most 256KiB
per transaction; no new persistent or unbounded cache. Null/deletion,
earlier entries, undo/redo and reopened stores use existing reads.
Failed writes do not prime. Disk CRC and existing recovery unchanged.
This avoids immediately re-reading, inflating, validating and allocating
the hot tile after commit. Test-only option disables priming.

## Verification
Native API35 graphics+SQLite on cloud JVM -Xmx512m: 37 regressions plus
one paired actual probe repeated twice. Tests detached caller mutation,
canonical zero, invalid/failed commit, one-tile capacity, undo/redo/reopen,
mixed raster/vector exact parity. Android API36 actual detached cache and
mixed parity instrumentation added; CI pending.

40K stores, 1024 actual mixed specs, 8376 distinct 24-point vector
records, two independently initialized identical raster stores, paired
120 whole-tile stripe edits alternating order. Both paths use the same
whole-tile localized composite. Each repeat 120/120 exact premul.
- Run 1 render p95 11.253 -> 8.333ms; commit p95 2.706 -> 3.604ms;
  combined commit+render p95 15.065 -> 10.848ms (measured directly, not
  sum of separate quantiles), total p50 4.990 -> 4.685ms.
- Run 2 render p95 10.362 -> 7.708ms; commit p95 2.171 -> 2.397ms;
  total p95 11.626 -> 11.135ms, total p50 4.445 -> 4.044ms.
Read-after-commit rendering improves, total p95 still slightly above 10ms;
not physical input-to-display. Existing .artium and product caps unchanged.
