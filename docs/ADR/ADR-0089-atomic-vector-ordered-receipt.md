# ADR-0089: Atomic vector ordered receipt (private AVH4)

Status: experimental; not used by normal Studio or existing AMB1–3 documents.

A future mixed single-owner editor can eliminate the separate intent-file fsync
by recording the target's observed counterpart receipt and exact local history
action alongside its own edit, in the same durable transaction. AVH4 is opt-in:
its application ID and singleton table distinguish it from AVH2/3. Old writers
reject AVH4; existing databases are not migrated. Each mutation requires a
counterpart receipt. Undo/redo additionally require an exact local action ID.
Rollback leaves the ordered event and local receipt unchanged. The global
ordinal is the sum of both local sequences minus the raster bootstrap receipt.
The latest link must match the current counterpart receipt, with no equal latest
ordinals or regressing counterpart sequence. This is an ordering primitive, not
a cross-store transaction or authentication against hostile direct file writers.

Native API35 regression suite: 80 passed; Android instrumentation source
compiled independently. Two paired 240-edit private AVH3/AVH4 probes using a
fixed synthetic counterpart receipt (not a real mixed pair) had identical
records and local receipts. Median commit 1.903→2.161 and 2.062→2.359 ms;
p95 4.07→4.95 and 5.19→7.46 ms. Added metadata by itself costs time; no speed
claim until the real pair avoids the separate intent fsync. Actual Android
device regression included, CI pending. No physical pen latency measurement.

Next: ATP4 counterpart primitive, actual pair validation, then AMB4 coordinator
and bounded global undo/redo; layout edits and checkpoint/recovery must be
explicitly accounted for. Keep legacy behavior and normal Studio limits.
