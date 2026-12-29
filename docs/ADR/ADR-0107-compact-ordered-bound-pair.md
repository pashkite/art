# ADR-0107: Explicit new ordered compact bound mixed document

Status: private opt-in, default OFF; no conversion of existing documents.
The compact standalone AVL2 reader/writer remains unchanged. A new
ordered bound vector AVH5 ID and AMB5 binding magic allow the exact same
compact codec in a newly created mixed document. Raster format remains
existing ATP4 ordered receipts. Old AMB4/AVH4 behavior and current normal
Studio formats are unchanged. AMB5 is selected only at explicit create
with ordered=true; reopen derives the codec from the durable binding.
An AVH4/AVH5 mismatch must fail read-only vector preflight before the
raster writer or tail repair can run. Existing exact owner UUID, receipt,
ordered pair checks and history payload comparison are retained.

Native API35 122 regression tests pass, after correcting the synthetic
direct ordered history test's invalid counterpart sequence 0 to raster
baseline 1 (no production test requirement lowered). Actual local
ordered vector append/undo/redo/replace/remove and wrong-mode refusal
verified. Bound mixed test compared AMB4 vs AMB5 raster/vector pixels,
forged AMB4 binding with AVH5 source rejects without changing either
store, then exact reopen. Direct AndroidTest compile PASS and new actual
device runtime marker pending.

Actual 40K mixed ordered pair, 100K distinct 24-point vector records
(10K hotspot), one raster edit, identical input and 4 initial +8 reopened
canonical composite arrays exact. Both database COUNT and quick_check
pass. Ink DB 110,821,376 → 65,335,296 bytes (~41% reduction).
History remains constrained by the existing 128 actions and 64MiB
conservative accounted budget. In these 128-record synthetic append
batches, legacy retained 128 actions /65,863,620 accounted bytes,
compact retained 67 /66,998,405. File-size gain partly reflects this
more conservative decoded charge; no claim of identical retained batch
history capacity. Single small strokes still use the same maximum
128-action limit; large batches may retain fewer. No global mixed
undo/redo, full normal Studio integration or physical pen latency.
This benchmark overlapped a separate scale insert, so recorded append
timings are not controlled performance comparisons. Correctness and
actual file lengths are the evidence.
