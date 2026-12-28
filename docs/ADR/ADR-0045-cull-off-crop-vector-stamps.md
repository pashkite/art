# Cull off-crop modern lineart stamps without changing spacing or seed phase

Canonical scratch origins, tile apron and copied pixels remain unchanged. For an
admitted modern non-sampling brush, the per-stroke conservative maximum reach
inflates the copied tile into a bounding rectangle of relevant stamp centres.
The rasterizer still advances every segment, distance phase and stamp index;
only provably off-crop stamp drawing/PRNG allocation is skipped. Modern stamps
have independent seeds. Legacy version-1 brushes, sampling, erasers, custom tips,
normal Studio calls and any damage/stamp callbacks are not culled. This is not a
change to file formats or the original conventional full-canvas pixel semantics.

Native API35 Robolectric, own cloud JVM Xmx512m, sequential baseline/optimized
runs of the same deterministic 10,000 distinct 48-point records (480,000 raw
points and the corresponding rendered geometry) on 40,000². 1,000 concentrated
near a 1024² hotspot including 100 approximately 2048px-long strokes.
16 separate 512² viewport requests per region. Cold = no tile cache, warm =
immediate repeat; query = one expanded 512² request, not all per-tile queries.
p95 is nearest-rank and equals maximum for these 16 samples. Timings are
environment-sensitive, not physical pen latency or a universal speed guarantee.

| workload | baseline p50/p95 ms | culling p50/p95 ms |
|---|---:|---:|
| dense cold render | 632.70 / 750.39 | 284.18 / 346.03 |
| dense warm render | 3.78 / 10.49 | 4.12 / 5.26 |
| dense query | 54.00 / 85.91 | 58.90 / 78.38 |
| distributed cold render | 18.08 / 96.28 | 20.63 / 97.87 |
| distributed warm render | 5.22 / 12.45 | 5.08 / 7.48 |

All 32 views match exact full premultiplied pixel hashes between both builds
(distributed b5dbdca3862910809569dcd22b5e21a76a2c7020722f3b27af6965b6a3d9ffe3,
hotspot eb296a088a068fe2134a241aab4d68bca14bd2b58b7ec06da8f82af108cb2c5a).
Each view also matches cached and immediate-repeat output. Hotspot 125–469
candidate records, all 16 painted; dispersed 0–4, 9/16 painted. Database
21,803,008 bytes. Native regression tests passed, including a separate
long-stroke canonical crop vs uncropped scratch reference across four brush
types and both legacy and modern versions. Dense cold still hundreds of ms;
do not claim the 10ms goal or enable the ordinary Studio large canvas mode.
