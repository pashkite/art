# ADR-0069 — Proof-based reuse across disjoint mixed viewport edits

On exact rectangle requests prefer a retained frame over the previously
viewed disjoint rectangle. The existing conservative dirtyPatch proof
may reuse an unchanged frame or redraw a small dirty rectangle. On
successful state transition, rebind old frames only if their individual
damage proof is empty. Retain a small-damage frame with its OLD revision
and require a complete fresh cumulative proof on revisit; exact cache
hits compare the frame's own state, never the newest global state alone.
Unknown, expired, large, topology, layout, background or other
unproven changes discard the frame. Build detached bookkeeping before
cancellation recheck and publish; only return detached bitmaps.
Retained packed bytes remain within the 4MiB/16 entry budget.
The prior same-state cache is available via reuseUnaffectedFrames=false.

## Verification
Native API35 graphics+SQLite JVM (-Xmx512m): 51 regressions PASS,
including raster/vector edits, undo, later dirty patch, metadata
invalidation, journal expiration after 40 changes, exact pixels and
capacity. Actual Android parity added, CI pending.
Actual 40K/4096 specs/2048 populated vectors/101352 distinct 24-point
strokes. Four disjoint 512-square views, 1000 hotspot layers spread
across them. After 4 cold requests, replace one actual stroke in first
view before each subsequent visit (36 durable edits). Two 40-pair runs:
80/80 identical native packed pixels, all 27 unaffected revisits
reused without any re-render in each. Pixel recomposition count
10,485,760→1,061,176, previous discard-affected experiment 3,147,128.
Four retained frames, 4,194,304 packed bytes (not measured RSS).
- Run1 unaffected p50 22.03→1.35ms, p95 40.15→7.13; edited view
  p50 44.89→28.18, p95 65.65→49.13. All p50 24.77→2.87,
  p95 349.10→358.34 (cold variation, no improvement).
- Run2 unaffected p50 22.92→1.57ms, p95 41.93→6.89; edited view
  p50 23.25→15.27, p95 51.00→35.18. All p50 23.25→4.49,
  p95 306.19→321.01 (cold variation, no improvement).
36 durable edits total 124.76/120.01ms, separately timed; physical pen
latency is neither the cached revisit nor the measured editing API.
Earlier discard-affected variant was exact, but edited-view p95
29.54→52.71 /60.21→55.58 variable. Retaining provable small-damage
stale frames reduced recomposition while preserving pixel equality.
