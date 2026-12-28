# Same-viewport composite patch after proved vector-only edits

A same exact viewport with unchanged raster append length, ordered layer specs,
and background can preserve previous packed native pixels outside a bounded
union of the vector store's dirty regions. The revision journal contains
old and new layers/painted extents; visible vector layers only, including
zero-opacity potential clipping bases. Intersect inclusive bounds with
viewport using long arithmetic. Remote or non-displayed changes update
the cached state without re-rendering; dirty union <=25% of viewport redraws
only that canonical subrect; null/expired journal, unknown region, larger
union, raster change, layout change or different viewport falls back to a
complete correct render. No partial publishing on cancellation.
The one-entry vector admission union can also carry across revisions only
when the bounded journal proves every touched layer: requery exactly touched
IDs in the previous conservative box and retain untouched candidate set.
No schema changes or cross-edit source payload reuse.

This is mixed composition locality, not incremental vector-layer raster
replay; a changed canonical vector tile still redraws all intersecting
strokes. Therefore pixel work removed from the final viewport may not
remove the main dense-vector raster cost.

Actual final independent API35 Kotlin2.1.21/Robolectric native SQLite and
graphics, JVM -Xmx512m: 33 JUnit tests PASS including localized alpha-mask/
clip composite, undo/redo, offscreen edit, 33-edit expired journal fallback,
raster and layout invalidation and all prior tests. Also incorporates the
Android layout publication fix (ADR-0050): hard-link denied in actual
instrumentation; exclusive empty reservation + synced atomic move, otherwise
fail closed. Zero-byte reservation test passes; Android revalidation pending.

Opt-in MixedVectorEditProbe.kt: actual 40K, 1024 mixed specs, 512 globally
populated vector IDs, 8376 distinct 24-point records plus 120 real durable
24-point append edits at same 512² viewport, exact 120/120 native premultiplied
pixel arrays vs complete mixed render. Initial warm-up separate. Native
cloud measurements:
- commit p50 0.933ms, p95 3.733ms (SQLite durable history; not input-display);
- full redraw p50 44.403ms/p95 73.836ms;
- localized composite p50 37.528ms/p95 61.628ms (~16.5% p95 reduction);
- 31,290,190 out of 31,457,280 output pixels reused (~99.47%).

The edit target 10ms is NOT met. Next bottleneck: incremental append-only
canonical vector tile replay while preserving exact native pixel arithmetic,
stable stamp phase/order and revision bounds; replace/delete/undo must
fall back to reference rerender. Actual Android dirty-edit parity test pending.
