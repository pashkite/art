# ADR-0096 — Explicit opt-in fast dense tile storage

For high-entropy opaque tiles, zlib BEST_SPEED CPU cost can dominate
durable writes. A private optional speed mode first checks that the whole
transaction fits the quota even at the maximum encoded length, including
all headers. Cheap dispersed samples reject transparency and flat areas.
A separate 4KiB trial compression of 8 chunks selects zlib stored blocks
(NO_COMPRESSION) only when the sample retains >=85% of its original size.
This is a heuristic, not proof the full tile is incompressible. The same
zlib envelope, original CRC, canonical pixel encoding, rollback, validation,
stage spill and synchronous fsync remain. Any actual lossless stored blocks
are readable without the flag. Do not choose this mode by default; it may
increase disk consumption substantially for unusually repetitive data that
passes the sample heuristic. Tight quota falls back to the original encoder
for the entire transaction. Scratch and deflater lifetime stay bounded.

JDK21 / Kotlin 2.1.21: 22 actual journal/ordering tests passed, including
dense seven-tile spill, exact decoded pixels under both modes, late rejection,
undo/redo and reopen with the flag disabled, byte-identical tight-quota
fallback. Three actual paired 60 transactions (20 seven-tile opaque random
and 40 small sparse). Exact reopened pixels. File size 31,881,345 →
36,785,567 bytes (+15.4%). p50 0.863→0.813, 0.929→0.858,
0.897→0.861ms; p95 68.945→12.556, 85.031→24.796,
89.739→15.706ms. Cumulative thread allocation 79,730,384→55,619,384,
81,041,856→57,714,064, 81,041,752→57,712,232 bytes.
This workload deliberately stresses dense random tile encoding; it is not
a real brush or pen-to-display measurement. Android parity added, CI pending.
