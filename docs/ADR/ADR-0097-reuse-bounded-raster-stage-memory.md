# ADR-0097 — Retain one bounded transaction stage buffer

Private synchronized journal commits previously allocated and grew a
ByteArrayOutputStream each time. Reuse a single stage buffer under the
same store monitor, reset its length before/after each transaction, and
never expose it to the cache or asynchronous work. Spilling and failure
cleanup remain unchanged. If the actual backing capacity exceeds 1MiB
because of ByteArrayOutputStream growth, discard it instead of retaining
it. The lifetime ends on close. Peak transient bounds and existing spill
threshold are not increased. The retained per-open-store capacity is at
most 1MiB (more than the previous post-commit retained stage memory).
Default enables reuse only inside this private journal; test flag restores
fresh allocation, and file-stage-only mode never retains it.

Kotlin 2.1.21/JDK21 actual journal code: 23 tests PASS including
dense spill, rejection after staging, shrink, deletion, undo/redo,
byte/pixel exact reopen and temp cleanup. Actual 60 transactions ×3
(20 dense 7-tile /40 sparse), 31,881,345 byte-identical journals:
p50 .801→.792/.821→.781/.909→.930ms (variable); p95
73.594→71.396/72.466→69.874/80.564→73.339ms.
Cumulative allocations 79,730,560→60,942,760,
83,050,472→60,952,288, 83,051,000→60,951,408 bytes.
Retained capacity and cumulative allocation are distinct; dense transaction
latency not under 10ms, no physical pen measurement. Android test added.
