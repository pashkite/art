# ADR-0093 — Synchronous compressed tile prefix without a redundant copy

The private raster journal's encoder workspace has a bounded output array.
The caller now receives an internal length-tagged prefix, synchronously
copies it to the existing transaction stage, and updates the transaction
CRC over precisely that range before another encode can reuse it. The
journal's synchronized owner and the stage's synchronous memory/file
writes mean the prefix never escapes into durable metadata, the pixel cache
or an asynchronous consumer. A fresh codec may also return its own array
after ending native deflate state, which does not mutate the array. The
fallback flag keeps the copied-prefix path for paired measurement.

Staging, fsync, checksums, canonical validation, cache ownership, receipt and
rollback semantics remain unchanged. No new document format or normal
Studio limits. No change to the compressed bytes or compression level.

## Verification

Direct Kotlin 2.1.21/JDK21 JVM compilation of the actual journal, recovery
index and ordering code: 21 tests including the new 7-tile >1MiB stage-spill
case, late invalid premultiplied tile rejection, both fresh/reused codec
modes, undo/redo and byte/pixel exact reopen. Three paired 60-transaction
runs (20 dense 7-tile transactions, 40 sparse single-tile transactions):
each file 31,881,345 bytes, byte-identical and reopened pixels exact.
Median times 0.860→0.737, 0.995→0.927, 1.006→0.888 ms; p95
71.922→66.545, 90.772→90.705, 97.537→74.476 ms.
Thread allocations 111,609,616→79,730,568,
114,807,408→79,737,992, 114,807,584→79,737,992 bytes.
This is cumulative allocation, not heap RSS; dense writes still exceed
10ms and these are not actual brush drawing or physical S Pen timings.
Android app-private storage test added, CI pending.
