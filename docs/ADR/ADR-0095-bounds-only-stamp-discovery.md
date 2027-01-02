# ADR-0095 — Discover exact stamp footprints without drawing twice

The private disk raster engine previously rendered every stamp onto a
1×1 scratch target just to obtain each conservative footprint. Keep the
same versioned stroke walk, pressure/tilt/width interpolation, clipping
semantics and footprint callback. In discovery only, stop each stamp
after emitting its bounds and omit its independent drawing-only RNG
initialization. No custom-tip/sampling brushes are admitted; real render,
stroke seeds and canonical bytes are unchanged. The scratch target and
existing budget checks remain. Default render code is unchanged; one
private flag restores scratch drawing for A/B testing.

Native API35 Robolectric and JDK21: 23 regressions passed, including
all non-sampling built-in types in versions 1/2, custom width interpolation,
tilt, clip, alpha lock, far edge and exact reopen. Callback list is identical
and bounds-only does not draw. Three paired actual 240 brush edits
(Pencil, Texture, Ink and Airbrush) with exact source journals and reopened
pixels: p50 5.056→4.856, 5.086→4.933, 5.234→4.886ms;
p95 12.946→11.362, 13.428→12.050, 13.287→13.572ms (variable).
Cumulative thread allocations 266409752→255317344,
266458344→255287216, 266393368→255308640 bytes, ~11MB less each.
Android instrumentation parity added; CI pending. Actual pen-display
latency and dense cold composition remain separate unverified goals.

2027-01-01 integration with ADR-0117: preserve version 1/2 and version 3
rendering; return after bounds emission before grain stamping and avoid
allocating the version-3 GrainStamper during discovery. Expand the existing
native and instrumentation journal comparisons to versions 1–3; add
pencil/texture bounds-only alpha-lock and canonical version-3 vector crop,
history and reopen regressions. The earlier benchmark above used the
pre-integration renderer; new integration tests are pending.
