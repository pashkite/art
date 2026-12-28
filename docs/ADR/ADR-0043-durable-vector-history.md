# ADR-0043: Opt-in durable vector history

A new private lineart-only history mode gets its own application ID so older
experimental stores and clients cannot accidentally open it. Ordinary stores
and the normal Studio format are unchanged. Append batches, replacements and
removals journal exact packed before/after data and original sequence numbers
in the same SQLite transaction as the stroke table, spatial index and history
cursor. Undo/redo restores sequence numbers, verifies the expected active
payload, updates conservative painted regions, and invalidates page tokens.
A new edit after undo truncates redo atomically; a failed edit does not.
Reopening preserves available actions and cursor.

The newest 128 actions and at most 64 MiB of combined raw+packed payload
accounting are retained. Pruning history never prunes artwork. The main
SQLite quota still applies; sidecars, SQLite overhead and native rendering
remain separate budgets. This mode is opt-in and has not been used to
benchmark the earlier 10M-stroke no-history store. It is not integrated into
normal Studio or the debug raster lab.

Independent native API35 Robolectric suite: 15 tests passed (11.381 s),
including restore of an overlapping removed stroke to its original paint
order after reopening, exact premultiplied pixel equality and one dirty tile,
append batch undo, redo fork/rollback, spatial layer move, 128-action
retention across reopen, and corrupted predecessor rollback (artwork and
cursor unchanged). Reopen is a close/reopen test, not a power-loss simulation.
