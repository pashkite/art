# ADR-0041: Bound vector redraws to committed dirty footprints

The experimental lineart viewport previously discarded all rendered tiles on
every store revision. Keep its document-aligned raster origin unchanged and
instead track a bounded, in-memory journal of the last 32 successful edits.
Append supplies conservative centerline + proven stamp margin. Replace includes
both the old footprint and the new footprint (including movement to another
layer); remove includes the old footprint. Old bounds use the prior conservative
layer maximum margin. Unknown bounds invalidate that entire layer. General
stores and readers that miss journal history fall back to full invalidation.
The journal is not serialized, does not replace undo, and does not change the
database schema or normal Studio renderer.

The native regression compares against an uncached renderer after every edit,
checks that only intersecting tiles are rendered, verifies unrelated-layer and
remote-wide-stroke reuse, and covers rollback, removals, and journal expiry.
Tile misses are instrumentation, not physical frame latency.
