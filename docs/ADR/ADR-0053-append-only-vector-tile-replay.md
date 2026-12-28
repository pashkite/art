# ADR-0053 — Append-only canonical vector tile replay

## Decision
Experimental lineart-only vector rendering retains the actual revision of each
bounded cached canonical tile. The commit-only in-memory dirty journal carries
the first AUTOINCREMENT seq minus one for an append transaction; it never
retains payloads. If every intervening revision is a committed append, a
revision-bound cursor starts after that seq. The store monitor covers the
whole render, so no upper bound beyond the current revision is necessary.
Indexed queries preserve the normal ascending seq order, geometry filters,
decode limits and session/revision checks. Replace/delete/history replay or
missing/expired journal entries fall back to cold rendering. Failed commits
leave neither a new revision nor replay metadata.

The old cropped premultiplied tile seeds a transparent fixed canonical
apron at the original offset using native byte channels, never lossy color
conversion. Supported source-over, non-sampling lineart strokes do not read
neighboring target pixels; the fixed origin, stamp bounds, clip and RNG remain
unchanged. Scratch is bounded by the existing 1024-square canonical surface;
one reused byte buffer avoids a second full scratch IntArray. Publish only
fully rendered tiles. A cancelled dirty tile retains its old revision/pixels;
already completed tiles may safely be reused. No persisted schema change.
Ordinary Studio and product canvas/layer limits are unchanged.

## Evidence
Native API35 Robolectric/SQLite/graphics JUnit, -Xmx512m: 35 tests passed
including actual 40,000-square stores, overlap, transparency, long strokes,
modern/legacy round/ink/pencil/marker, clipping, batch append, cancellation,
undo/redo, replace then append, expiry and reopen. Added Android API36
instrumentation comparing replay to uncached pixels; CI pending.
120 actual 24-point durable edits, 1,024 actual mixed layer specifications
(512 globally populated vector layers, 8,376 initial distinct strokes, one
painted raster layer), same 512-square view: compare same localized composite
with vector replay disabled/enabled. p50 37.580 -> 4.150 ms; p95 57.100 ->
7.997 ms; 120/120 exact premul pixel arrays; 31,290,190 pixels reused across
120 composites. Commit independently p50 0.824/p95 2.042 ms.
This is a local cloud measurement, not physical S Pen input-to-display, a
cold dense view, arbitrary replace/undo, nor millions of real painted strokes.
