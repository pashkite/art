# ADR-0067 — Compact exact sparse vector tile cache in mixed viewport

Retain exact packed nonzero extents rather than a full 256² IntArray for
every sparse canonical tile. Actual alpha bounds are separate: even an
anomalous nonzero RGB word with zero alpha is preserved in full copies.
The compact array is immutable and can be shared with state/revision
aliases; copy directly into output regions. Reconstruct the full tile
only when needed as a seed for exact append replay. A borrowed crop
IntArray in render-scoped scratch avoids repeated temporary full-tile
allocations; fully populated storage is detached before the scratch is
reused, partial edge padding cleared, known empty tile retained without
scanning stale scratch pixels. Legacy standalone cache and A/B toggle
retain the prior full storage behavior.

Mixed cache bounded by estimated weight within the old 32×256²×4 = 8MiB
pixel budget, including 512 bytes per entry and UTF-16 layer ID allowance.
History aliases charged separately even when content shares storage,
history at most half the budget and entry limit, total max 4096 entries.
Evict old history then least recent current tile. These are accounting
bounds for cache contents, not measurements of JVM/process RSS.
No file schema, ordinary Studio cap, brush or pixel semantics changes.

## Rejected previous experiment
A canonical Canvas per tile with save/restore around each stroke was
pixel exact (49 native regressions, two 100K distinct 48-point probes
20/20 near and far each), but hot p50 227.52→227.76 /256.25→268.29ms,
hot p95 328.68→299.44 /313.54→310.08, and far p50 12.72→12.09 /
15.46→19.62, p95 24.71→22.07 /27.57→30.45. Reverted all code.
Do not treat this as a general speed improvement.

## Verification
Native API35 graphics+SQLite (-Xmx512m) 49 regressions PASS. Explicit
cache budget, full/compact output, borrowed full tile detachment, empty
tiles, partial document edge, exact append/undo/redo covered. Added
actual Android compact cache check; CI pending.

Actual 40K private document, 4096 mixed specs, 2048 populated vector
layers, 101352 distinct 24-point strokes, 1000 layers with a hotspot
stroke plus 49 distributed strokes per layer. Forty paired 512-square
views alternating near and far using persistent renderers twice; exact
packed pixels 40/40 each. Prior full tile cache vs final compact scratch:
- canonical renders 21668→1794, scratch allocations 1800→109.
  Peak estimated retained compact cache weight 2,827,816B, 1794 entries
  (not RSS). Same requested source pixels and actual source count.
- Run1 overall p50 84.76→22.76ms, p95 749.12→51.54; near p50
  513.42→14.62, p95 853.49→55.08; far p50 23.23→25.54, p95
  69.34→44.67.
- Run2 overall p50 64.57→18.46ms, p95 763.00→42.89; near p50
  536.18→13.52, p95 772.68→64.53; far p50 22.49→28.82, p95
  41.28→39.27. Far median regression remains; not a uniform speedup.
- Separate fresh renderer for every view, paired20 exact: overall p50
  73.22→51.02ms, p95 751.44→835.99 (regressed); near p50
  632.59→626.19, p95 2007.97→1014.21; far p50 24.22→21.98,
  p95 73.22→51.02. Initial dense performance still hundreds of ms.
  Earlier compact-without-reused-crop variant had cold far p50
  28.55→45.37, p95 51.73→73.19; final scratch variant improves this test.
No real physical pen 10ms claim, and no claim that 1000 layers each
contain all 100K strokes or that the full 40K surface was rendered.
