# ADR-0090: ATP4 atomic raster ordered history primitive

Status: isolated private format; no default Studio or existing-file change.

ATP4 adds a 32-byte ordered counterpart link to each existing receipt-bearing
raster transaction. The first managed raster layer is the unlinked bootstrap
(sequence 1); it is never an undo target. Subsequent local metadata, tile edits
and undo/redo carry the exact observed AVH4 receipt and monotonically increasing
global ordinal. History replay validates the exact local target offset; the
latest event's action offset and kind are recovered from the committed record.
The optional SHA-verified derived index includes the ordered state and history
target, distinctly tagged with ATP4. ATP3 mode/old mixed documents reject ATP4
without migration. This does not claim cross-store atomic edits or hostile
writer authentication.

Native API35: 83 regressions passed. Actual paired ATP4 and AVH4 native regression exercises alternating edits,
wrong-target rejection, rollback, undo/redo, restored exact pixels and vector
records, verified-prefix tail replay, corrupt index fallback and rejecting a
mismatched earlier raster. Bootstrap-only reopen does not offer Undo. The
previous Android index hard-link failure was corrected at its own predecessor;
CREATE_NEW plus checksum fallback preserves unknown paths. Actual instrumented
pair test compiled, device CI pending.

Next: opt-in AMB4 coordinator that validates the two stores before authorizing
the next single-store commit; avoid a separate intent fsync, defer torn-tail
repair until pair validation, and measure real paired edits against AMB3.
Do not enable global undo, layout ordering or normal Studio until independently
implemented and verified. Physical S Pen p95 10ms remains unverified.
