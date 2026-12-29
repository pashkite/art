# ADR-0055 — Exact raster dirty rectangle from known canonical pixels

Before each synchronous durable raster transaction, compare incoming pixels
with the matching already-decoded old cache entry, or with transparent if no
old tile exists. Normalize alpha zero exactly as the encoder does. Record only
the bounding rectangle of actual differences; no difference is a committed
empty damage entry, not an unknown revision. Never decode old data merely to
shrink the damage; cache miss for an existing compressed tile, undo/redo and
unknown history keep conservative whole-tile/full-frame fallback. No caller
assertion about changed bounds is trusted. The old cache contains private
canonical arrays, not caller aliases. Key membership, pixel validation and
durability still follow existing commit logic. Failed commit publishes no
damage. No persistent schema change or cap changes.

The mixed compositor translates the actual local rectangle to document
coordinates, unions vector damage and relevant visible raster/mask bounds,
then uses the existing <=25% localized patch; a test-only option restores
whole-tile compositing for paired measurements. No change to composition,
S Pen handling, ordinary Studio, or cross-store transaction guarantees.

## Verification
Native API35 graphics/SQLite, -Xmx512m: 36 regressions + 1 independent probe
passed, including exact 9×4 damage, unchanged alpha-zero normalization,
known/unknown old cache, duplicate/failed commit, expiry, undo/redo,
mixed mask/clip/opacity/paint and 120/120 exact premul result comparisons.
Android API36 exact 3×4 mask-damage real pixel test added; CI pending.

Actual 40K 1024 mixed layer specs/512 globally populated vector layers and
8,376 distinct 24-point vector records, one painted raster layer; 120 actual
256-square committed raster tile writes each modifying only a distinct
12×12 rectangle. Same 512-square viewport, paired whole-tile vs exact
rectangle redraw: p50 3.695 -> 1.012ms, p95 10.154 -> 3.086ms;
120/120 exact arrays; 31,440,000 pixels reused. Commit p50 0.903/p95 2.695ms
measured separately, both paths share the same durable commit including
damage scan. This workload is not ADR-0054's whole-tile paint edit,
physical input-to-display, arbitrary dense raster changes or undo/redo.
