# ADR-0117 — Brush version 3: pencil and texture grain from pre-rendered tiles

Version-2 pencil stamps drew a faint core oval plus up to 48 one-pixel
circles, each tested against the paper tooth (`PaperGrain`); version-2
texture stamps (and version-1 pencil) drew a core oval plus up to 24 circles
(`legacyGrain`). Stamps are about a tenth of the brush width apart, so a
long or wide pencil stroke issued tens of draw calls per stamp.

Decision: `StrokeRasterizer.CURRENT_BRUSH_VERSION` is 3. For version-3
strokes with brush type PENCIL or TEXTURE (not erasers), the stamp keeps
its version-2 core oval and draws the grain as one oval filled through a
repeating tile (`GrainTiles`, `GrainStamper`):

- Pencil: an alpha tile of `PaperGrain.coverage(tooth, threshold)` for one
  of 32 pressure steps. The tooth is the same two-octave value noise as
  `PaperGrain.tooth` with lattice indices wrapped so the tile repeats every
  255 px (cells 1.7 px and 5.1 px instead of 5.3 px). The tile is fixed to
  the document (the shader's local matrix undoes the oval's translate and
  rotate), so overlapping strokes share the tooth as before. It is sampled
  nearest-neighbour 1:1. The grain alpha is the version-2 average:
  `clampedAlpha · 0.475 · min(1, n · 0.363 / (a·b))` with version 2's
  `n = clamp(round(1.1·a·b), 4, 48)` dots of mean area π·0.363 px².
- Texture: a 256 px speckle tile of dots (radius 4, alpha 0.35..0.90 like
  version 2), scaled to version 2's dot radius `max(0.8, 0.26·minor)` and
  offset by a hash of the stroke seed and the stamp position (not the
  stroke's random generator, so splitting a stroke gives the same grain).
  It is drawn once, or twice when version 2's dots covered the footprint
  more than once, at the alpha that matches version 2's dot area.
- Colour comes from a `PorterDuffColorFilter(stroke colour, SRC_IN)`, so the
  tile only supplies alpha; alpha lock keeps `SRC_ATOP`.

Version-1 and version-2 strokes draw exactly as before, so saved artwork,
vector layers and timelapses keep their look. Erasers keep the dot path.
Preset texture brushes all have custom tips and draw through `TipStroke`;
the texture change reaches only tipless texture strokes and the
transformed vector viewport path.

Costs and limits: the pencil now looks smoother inside a stamp (no random
per-dot jitter; the grain is the paper alone), and its tooth repeats every
255 px. Tiles are made lazily: up to 32 × 65 KB alpha tiles and one 256 KB
speckle tile per process. A `.artium` file with version-3 strokes opened by
an older build is rejected by its `DiskVectorViewport` check
(`brushVersion in 1..2`); older builds were never distributed.

Alternatives: drawing the dots with `drawPoints` in one call keeps the per
dot work and the random speckle; a `ColorMatrixColorFilter` threshold on one
tooth tile cannot clamp coverage and then scale by stamp alpha; changing
version 2 in place would change saved artwork.

Verification: `GrainTilesTest` (Robolectric native graphics): version 3 is
the current version; version-2 strokes render as before and differently from
version 3; the tooth repeats without a seam; version-3 pencil and tipless
texture render identically twice and when split into segments; ink of
version-3 strokes stays within 35% (pencil, 3 brushes × 3 pressures) and 40%
(texture, 3 sizes) of version 2; firm pressure still puts down 2.5× the
ink of light pressure and the firm line is still grainy; erasers match
version 2 exactly. `beforeAndAfterCaptures` writes side-by-side PNGs and
host render times (Robolectric software Skia, not a device) to
`build/test-results/testDebugUnitTest/brush-captures`.
