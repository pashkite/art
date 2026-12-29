# ADR-0091: Opt-in AMB4 mixed single-store commits

Status: isolated private experiment; AMB3 remains default.

The latest verified ordered pair may advance exactly one selected store per
operation. Each target includes its observed counterpart in the same durable
transaction; no separate action-intent file or fsync is needed. The worker
retains the previously verified pair, checks the selected store's committed
sequence, operation UUID and link, and validates the new global ordinal.
The vector store publishes the exact immutable values written in its SQL
transaction only after endTransaction succeeds, avoiding redundant SQL reads
on success; exception/reopen paths inspect actual persisted state. A raster
exception with changed file length or receipt poisons the worker. Wrong mode,
identities, counterpart, or unexpected AMB3 log fail closed. On open, use
read-only AVH4 preflight and defer raster torn-suffix repair until verified
pair/layout; reject stale pair without modifying its raster suffix.

Native API35 regressions 84 passed, including AMB3/AMB4 exact actual composition
and reopen, invalid edit rollback, stale pair/no truncation, valid torn suffix
repair, and log collision. Direct Android instrumentation compile; runtime CI
pending. Two 240 paired actual brush/vector edits (120 each, 40K document,
24 points per stroke, durable commits including fsync) compared with AMB3:
- Raster p50 4.645→3.796 / 4.295→3.284 ms; p95 17.018→13.531 / 12.937→12.809 ms.
- Vector p50 2.351→2.253 / 2.322→2.159 ms; p95 6.559→5.453 / 6.086→5.280 ms.
- Allocation 207,949,224→195,426,528 / 207,937,648→195,480,240 cumulative bytes.
- 19,304 byte intent log → absent, exact four visible frames and reopen in both runs.
The first candidate that reread SQL after success regressed vector median and
p95; discarded that path. These are host/native commit times, not physical
S Pen/display timings, and raster p95 remains above 10 ms.

No global undo/redo or layout editing in AMB4; layout mutation explicitly
rejected. No cross-store atomic multi-edit, hostile file authentication,
migration or power-loss guarantee. AMB1–3, user data and normal Studio limits
unchanged. Next: durable bounded global history, further exact local viewport
rendering and real-device measurement.
