# ADR-0057 — Reuse exact runtime vector history states inside the existing tile budget

A monotonic store revision remains authoritative for SQL paging, decode memo and
dirty queries. In addition, a process-local rendering state ID identifies
exact stroke-table content. After successful transaction, each new durable
history action stores a bounded (before, after) identity edge under its action
number. The after ID is a new never-used revision number. A successful undo
or redo restores an earlier ID only if the edge exists and current identity
matches its expected endpoint. Otherwise mint a new ID and learn the traversed
edge. A fork deletes edges at or beyond the reused action number; inconsistent
edges clear the table. Edges are capped at 128, same as durable history, and
are not persisted; open starts fresh. Failed transaction does not advance
either state. History-disabled store uses ordinary revision. No equality from
stroke counts, cursor alone, hash collisions or stale SQL pages.

The canonical vector tile cache additionally retains previously rendered
changed tile pixels by exact state and tile geometry. Current and historical
entries share the existing 32 default / 64 max tile limit, historical entries
at most half, historical eviction first; unchanged tiles still use existing
dirty proof. History cache hit advances tile revision to the now-proven exact
state and swaps with prior current tile. An evicted/unknown state falls back
to the original revision/dirty/canonical replay paths. No whole canvas
snapshot; no file/schema or normal Studio change. Source order and actual
premultiplied pixel data remain authoritative. No persistent cache reuse.

## Verification
Native API35 Robolectric graphics/SQLite, JVM -Xmx512m: 38 regressions
passed, including branch IDs reuse, failed append, exact undo/redo of
append/replace/delete, unknown reopened durable edge, cache capacity;
two independent actual probes passed. Added Android API36 exact history
redo/fork pixel checks, CI pending.

Actual 40K stores with distinct 48-point records, 1,000 hotspot strokes
(100 long up to 2,048px), remaining distributed. Two 512-square view regions,
paired original history-cache disabled/enabled after initial render and tail
append, 40 actual durable undo/redo operations per region, alternate
measurement order; both results plus saved canonical arrays compared.
- 10,000 records / 480,000 points, 56.6MB SQLite file: dense render p50
  83.599→4.068ms, p95 118.356→7.561; distributed p95 11.809→5.990ms.
  Durable history mutation p95 4.818/2.232ms respectively, separately.
- 100,000 records / 4,800,000 points, 253.2MB SQLite file: dense render
  p50 84.935→4.072ms, p95 131.635→9.185ms; distributed p50
  10.357→3.823ms, p95 19.902→5.153ms. Durable mutation p95
  5.307/2.056ms separately. In each of four workload pairs 40/40 exact arrays
  and no canonical dirty tile re-render on optimized repeated transitions.
  First cold dense draw including pixel read was ~803ms for 100K; NOT fixed.
This is repeated cached exact history, not arbitrary undo after eviction,
the total durable mutation+render distribution, 100K simultaneously visible
strokes, or S Pen input-to-display. Product limits and physical device gates
remain unchanged.
