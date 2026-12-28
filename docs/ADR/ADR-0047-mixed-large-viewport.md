# Bounded mixed raster/vector composition (private experiment)

Connect the existing premultiplied sparse tile journal (raster paint and mask
pixels) and the disk vector canonical viewport (editable linework) at the
composition boundary, not through an all-raster document migration. The caller
owns both isolated files, a single worker, and an immutable bottom-to-top list
of raster/vector source IDs, visibility, opacity, blend, optional raster mask
ID and clipping flag. Metadata is not persisted here; no cross-file atomic
mutation, combined history, UI, PSD or ordinary .artium migration is claimed.

The experimental viewport admits sides <=2048 and at most 1,048,576 pixels,
4096 supplied layer specs. It checks raster and mask IDs; vector IDs may
represent an intentionally empty layer. Locks are acquired raster then vector
on a background worker, holding both through the view to avoid interleaved
edits, releasing them even on failure/cancellation. This is not a multi-writer
document protocol. Raster reads reuse one IntArray; bitmap ownership is local
except the returned output. Raster/vector source, mask, masked/clipped
temporary and previous clipping base are recycled as each layer finishes.
No list of full layer bitmaps or whole-document pixel buffers is retained.
The bound is a viewport/metadata bound, not a measured total process-RSS
bound; source store caches, native scratch and SQLite allocations are separate.

Layer order, all 17 Android blend mappings, opacity rounding, layer masks and
clipping follow the existing Studio compositor: the last visible masked base
ignores its opacity when clipping later layers; a first clipping layer without
a base becomes one. A hidden layer never becomes a base; zero opacity still
can. Raster metadata visibility is deliberately not authoritative here;
the caller's layer specs supply mixed order/visibility. Groups, adjustment,
text, tone, transformations, sampling brushes, global Undo/Redo and metadata
persistence remain out of scope.

**Validation:** Kotlin 2.1.21 direct compile with API35 instrumented SDK,
Robolectric native graphics + SQLite, JVM -Xmx512m: 20 tests passed.
Native fixture uses actual separate 40K stores and a 300×240 viewport near
(39,600,39,700), crossing tile edges. Compared 17 modes * 2 order/backgrounds
plus zero-opacity base and hidden/orphan clipping (36 comparisons) with
existing LayerCompositor using exactly the same canonical vector-layer pixels
and independently constructed raster/mask pixels. All exact premultiplied
pixel arrays equal; independent vector undo/redo after both files reopen,
invalid bounds/missing raster ID rejection, cancellation and subsequent
exact rendering also pass. The reference uses canonical vector source pixels,
not conventional whole-document AA; no migration equivalence claim.
Added an Android instrumentation test for actual blend/mask/clipping and
source-over pixel comparison, execution is pending CI. Physical pen latency
and scale under many layers remain unverified.
