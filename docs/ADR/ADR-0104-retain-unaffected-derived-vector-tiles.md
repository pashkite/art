# ADR-0104: Retain proved unchanged derived vector tiles after local edits

Status: experimental; existing bound opt-in snapshot only; no normal Studio change.

A durable receipt change used to invalidate the entire optional sidecar.
For the same open exclusive owner session, reuse the existing exact
runtime dirty-region proof that already protects warm vector tile reuse.
A sidecar must first pass the normal exact receipt/index verification.
Only entries unaffected by every subsequent committed dirty region may
be restored or restamped; unknown/expired history, overlapping region,
corrupt payload, or stale receipt across reopen still fails closed.
Share the existing conservative overlap predicate with normal warm
tile reuse. A close inspects at most 128 MRU entries and memoizes only
four revision damage lists, then preserves at most 32/8MiB raw tiles
including valid unvisited ones. No new source or sidecar format.
Only supported exclusive owner receipt/dirty proof is in scope, not
hostile direct source modification.

Verification: combined native API35 113 tests PASS; direct AndroidTest
compile PASS. Added exact selective post-edit reopen and expired
32-edit proof rejection tests; device test for selective carry-forward
pending runtime CI. Actual bound 40K document of 100K distinct 24-point
strokes (10K hotspot), stored 4 distinct 512² views (16 tiles).
Open same receipt, load first view, append a single far-away actual
stroke, persist using damage proof, reopen and compare old stale
snapshot vs carried-forward snapshot at current source. Baseline first
cold views 1461.87/1394.71/1254.31ms and four total
4892.93/4754.75/4434.79ms. Restored first 7.72/5.84/8.41ms;
all 12 restored views 4.72–8.41ms, four totals
23.61/22.62/27.25ms; all exact pixels. Sidecar retag 32.45ms,
4,195,272 bytes. This is preservation of cached unaffected views
after one localized edit, not a universal pen latency improvement.
