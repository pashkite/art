# ADR-0106: Opt-in compact lossless vector telemetry in new private stores

Status: experimental, default OFF, standalone lineart only; no history or
normal Studio migration. New explicit AVL2 SQLite application ID, so the
old/default reader rejects before writable open. New compact mode may
contain both AVR2 and AVR1 records; incompatible size/shape uses the
existing JSON codec. Legacy stores keep the exact AVR1 encode and read
path. No changes to normal artwork formats.

## Design and safety
AVR2 uses bounded exact binary columns for raw x/y/time/pressure/tilt/
orientation, stable explicit tool codes and feature flags. Preserve
separate rendered geometry, eliding only coordinates bit-identical to
raw and reconstructing an independent list. Preserve style JSON,
widths, clipping, createdAt, and corrected/vector booleans. Strict UTF8,
finite scalar values, count/length/flag validation, CRC32 and complete
zlib stream (no trailing bytes). Compact raw length and conservative
stored decode-budget charge are separate: frozen V2 formula
rawSize + 192*nRaw + 64*nRendered + 16*nWidths + 64*nClip + 512,
bounded to existing 512KiB admission, verified on decode. Bigger/more
complex supported records fall back to AVR1. No silent artwork
conversion, no new dependency, no change to normal canvas/layers.

## Evidence
Research-only plain binary-column codec on 30,000 varied exact synthetic
records: 24-point equal coordinates 8.39→4.35MB payload, 24-point
independent coordinates/variable telemetry 16.47→9.49MB, 96-point
clipped 58.68→31.66MB. Not durable file results.
Real separate 40K SQLite stores, 100K distinct 24-point records,
10K hotspot, 3 paired runs (last reversed start), both two-worker
viewport; exact 8/8 pixels each, 10,075 exact ordered queried records,
COUNT and quick_check. DB size 93,655,040→57,114,624 bytes in all runs,
39.0% reduction. Paired append ms 9262.85→8121.67 / 9176.32→8036.03 /
9422.01→8299.83. Cold p50 1169.72→1045.69 /1154.37→1035.17/
1084.42→1129.71ms; p95 1227.18→1346.24 /1381.85→1378.77/
1264.70→1259.29ms. Owner-thread cumulative allocations
1,806,637,344→222,986,544 /1,836,483,680→224,375,184 /
1,830,760,696→230,320,272 bytes, ~87–88% fewer; not peak RSS.
Thus clear storage/allocation gain, mixed cold tail latency; not
universal speedup. Do not infer physical stylus 10ms.
Native 119 combined tests plus new mixed AVR1/AVR2 fallback store test
(17 store tests pass on rerun), device source compiles. New actual
Android opt-in mode/record/pixel check pending.

Actual large synthetic compact private no-history database: 5,000,000
distinct 24-point strokes (120M sampled coordinates), 40K, 10K hotspot,
3GiB main-file quota and 300MiB host scratch reserve; 2,881,253,376
bytes, insert 384.99s in tmpfs-backed cloud. COUNT=5,000,000 and
quick_check=ok after close. Four exact paired 512² cold frames on
compact DB serial versus two workers p50 2514.48→1323.38ms, p95
2633.17→1552.63ms (four samples), cumulative owner allocation
234,608,320→140,748,136 bytes. Peak host process RSS 629,664KiB
(~615MiB), not physical Android device or entire tmpfs memory.
Linear estimate 10M × 24 points ~5.76GB (~5.37GiB),
below current private default 8GiB; not yet measured. Use the
workspace's larger test volume and explicit 8GiB private probe quota
for a real 10M test, never change normal Studio limits.
Final source pins durable tool codes explicitly (same numeric codes as
the measured prototype, not enum order). Golden field-code and exact
charge tests plus all combined native API35 120 regressions PASS,
including mixed AVR1 fallback in an AVL2 database.
Final same-source 10K actual 24-point smoke: 9,318,400→5,668,864B,
1,011 exact queried records and 4/4 exact cold frames, COUNT/quick_check
passed. All three scale probes compile against final source; direct
AndroidTest compilation passes. Android runtime remains CI-gated.
