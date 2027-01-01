# ADR-0098 — Opt-in dense transaction memory staging

When both fastDenseStorage and denseMemoryStage are enabled, the existing
worst-case quota gate passes, and a 5–7 tile batch has at least five
sampled opaque varying tiles, reserve the exact worst-case payload buffer
(<2MiB) once and stage the entire transaction without a temporary file.
All other writes retain the prior stage limit. This sample is only a
performance heuristic; real pixel validation/compression remains the same.
The large buffer is never retained after commit or failure; the existing
per-store retained capacity remains <=1MiB. Payload encoding, CRC,
fsync, receipt, recovery and rollback are unchanged. Both speed flags
remain default OFF; this is a bounded transient memory/speed tradeoff.

Kotlin2.1.21/JDK21: 24 journal and ordering tests PASS, actual dense
spill-vs-memory identical bytes, late invalid rejection, shrink,
undo/redo and exact reopen. Three paired 60 transactions with dense
storage enabled for both (20 seven-tile random opaque,40 sparse):
36,785,567 byte-identical files; p50 .741→.740,1.030→.951,.890→.903ms;
p95 12.687→8.886,20.088→14.095,20.353→11.057ms.
Cumulative thread allocation 55,283,984→53,914,200,
58,692,840→53,928,664,58,696,424→53,930,592 bytes.
Latency varies and remains above 10ms in two runs; not physical pen.
Android instrumentation parity added, CI pending.
