# ADR-0111: Reuse SQLite insert statements within one vector append batch

## Context
Large compact vector imports and edits insert stroke records plus one to four spatial cells per record. The stable schema and SQLite full transaction durability are required. Rebuilding ContentValues and insert wrappers for every row adds avoidable CPU and heap pressure.

## Decision
Within an explicitly compact private store append batch, reuse one prepared stroke INSERT and one cell INSERT. All parameters are overwritten for each row (including NULL bounds); IDs and BLOBs are independently encoded as before. The shared spatial-cell enumeration is unchanged. Statements are closed before the surrounding transaction finishes; no statement or payload escapes the batch. Duplicate/invalid rows throw and roll back the entire batch. No change to database schema, payload format, quota, existing receipts, history, order, dirty proof, synchronization, fsync or normal Studio. A separate A/B toggle permits exact comparison. Existing callers outside compact mode retain the old default.

## Verification
- Direct Kotlin compile, relevant native 103 JUnit tests PASS; Android test source compile PASS. Added prepared vs legacy records/spatial indexes, NULL bounds and duplicate rollback, page token preservation after rollback, exact Android pixel reopen test.
- 100K distinct 24-point compact records, 10K hotspot, 4 exact images, alternating per-batch order and separate reverse repeat. Both DBs 57,114,624 bytes; all 100,000 stroke rows including payload bytes and 150,969 spatial-cell rows compared equal, SQL COUNT/quick_check passed. First total append 7979.29→7126.22ms, batch p50 9.246→8.487ms, p95 15.433→14.203ms, owner allocated 816,313,400→598,417,240B. Reverse total 7700.02→7136.14ms, p50 8.789→8.205, p95 15.916→14.439, owner allocated 811,675,848→602,826,528B. Same file bytes count, not a payload compression change. Cumulative owner allocation, not live memory.
- 1M distinct 24-point records, 10K hotspot, two 573,861,888 byte compact stores on dedicated cloud disk. Total append 154,998.75→152,889.49ms, batch p50 18.835→18.741ms, p95 27.253→26.697ms; owner allocated 7,987,437,544→5,850,189,336 bytes (26.8% lower). Compared every SQL stroke row including BLOB bytes (1,000,000) and every spatial cell (1,508,983) exactly; COUNT/quick_check and 4 paired exact pixel frames PASS. Run 449.47s including verification. Disk-backed latency improvement is modest (1.4% total), allocation benefit consistent; do not infer physical pen latency or total RSS from cumulative owner allocation.
- App performance latency remains physically unverified; batch writes and cold rendering are distinct from the pen-to-display path. Android runtime CI required.

Reproduce with `tools/raster/DiskVectorPreparedAppendProbe.kt`, count=100000, samples=4, reverse false/true. For 1M use a dedicated disk volume with free capacity for two distinct synthetic stores.
