# ADR-0115 — Incremental stroke-path preview and reused transform paint in the studio canvas

The normal studio canvas (`StudioCanvasView`) did per-frame work that grew
with the stroke or allocated every frame:

1. The path preview of tools without a brush preview (eraser, liquify,
   smudge-type brushes) mapped every `activeRawPoints` entry to `Vec2`, ran
   `snapToRuler`/`snapToPerspective` over the whole list and built a new
   `Path` from the first point, every frame.
2. A transform session allocated a new `android.graphics.Paint`, a new
   `android.graphics.Matrix` and a new Compose `Matrix` every frame.
3. `followToLift` built two lists (`dropLast(1) + copy`) on a pressureless lift.

Decision: `GuidedStrokeLine` keeps one `Path` and appends only the points
that arrived since the last frame. Ruler snapping is per point
(`RulerSnap`, set up once per stroke; `snapToRuler` now uses it with the
same arithmetic). Perspective snapping takes its direction from the stroke's
start and current end, so `perspectiveSnapDirection` is checked every frame
and the line is rebuilt from the first point whenever the direction changes,
as it is for a new stroke, a viewport change (pan/zoom/rotate/mirror), a
ruler or perspective change, or replaced points. The transform preview
reuses one `Paint` and both matrices and only updates alpha and values
(`Matrix.setFrom` writes all 16 entries). The lift builds one list.

Alternatives: caching only the snapped points still rebuilt the `Path`;
duplicating the snap arithmetic in the feature module risked drift, so the
core functions were split instead of copied.

Verification (host JVM, not device): `GuidedStrokeLineTest` compares the
incremental line, float for float, with the old full rebuild for straight,
parallel, ellipse, degenerate and no ruler, with and without perspective
(including direction changes), plain and rotated/mirrored/zoomed views, a
second stroke, mid-stroke view and guide changes, and a replaced last
point. A one-off randomized check (3,000 cases) found the refactored
`snapToRuler`/`snapToPerspective` equal to the previous implementation.
Host point math for 1,000 frames of a 2,000-point stroke: 37~62 ms full
rebuild vs 0~2 ms incremental (Path building and drawing excluded). Not
measured on a device; Android CI pending.
