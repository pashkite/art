# ADR-0082 — Reuse a bounded raster encoder workspace
Status: private sparse raster engine only. No format change.

Each compressed tile previously allocated raw 256KiB and output ~257KiB arrays and a new zlib Deflater. Reuse one lazily allocated per-store encoder (~525KiB Java arrays plus native zlib state). Every raw byte is replaced; returned compressed prefix is a detached copy. Reset Deflater on success or validation failure, release on close. No change to premultiplied validation/canonical transparency, CRC, staging, fsync, receipt, undo or recovery. Disabled-mode baseline for parity and timing. The existing decoded tile cache budget remains distinct from this small fixed scratch.

Kotlin 2.1.21/API35 native suite 64 PASS. Random incompressible then sparse transparent/alpha pixels, invalid last premultiplied pixel followed by valid transaction, exact complete journal bytes, undo/redo and reopen exact. Two actual 240-pair 24-point native raster brush edits, same journal bytes/pixels, p50 3.96→3.70 and 3.36→3.43ms (second slight regression); p95 16.67→11.56 /13.71→10.57ms. JDK ThreadMXBean allocated bytes on caller thread per 240 edits: 726,238,808→559,759,184 and 726,242,280→559,925,224 (~166MB/~22.9% reduction); not total RSS, GPU, physical input or display. Android parity test added, CI pending.

Next: eliminate repeated vector output buffer allocations while preserving detached native pixels and exact transparent gaps; mixed action intent and global history remain pending. Normal Studio caps unchanged.
