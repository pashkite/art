# ADR-0103: Lazy exact derived vector snapshot index

Status: experimental, opt-in; not enabled in normal Studio.

## Decision
Replace only the optional derived AVTC sidecar with format 2. The
small index contains the bound source receipt, renderer fingerprint,
canonical tile coordinates, and per-tile SHA-256. Verify the index
checksum and exact file size before reading any payload. Read and
verify only the canonical tiles actually requested; one damaged
payload falls back to normal rendering without poisoning other tiles.
A stale/foreign/index-corrupt receipt never supplies pixels. Read-only
restoration preserves unvisited tiles, and successful current-receipt
publication retains valid prior unvisited entries within the existing
32-tile/8MiB raw limit. Refresh offsets after replacing the sidecar.
Version 1 cache files with the same owner may be replaced but are not
restored. No authoritative artwork or DB format changes, and no
normal Studio limit changes. This is integrity checking, not
authentication against unsupported hostile direct source modification.

## Verification and limits
Native API35 111 combined regression tests pass, including requested
tile only, unvisited tile retention, refreshed index, individual corrupt
tile fallback, exact pixels, stale receipt and cancellation. Existing
native source and device test assertions preserved except enhanced
lazy path assertions. Actual Android emulator runtime pending.

Earlier format 1 loaded all 16 saved tiles on first 512² request:
21.14 / 25.79 / 25.97ms first request, total 29.89–30.25ms across four
previously rendered unique views (100K distinct 24-point strokes,
10K hotspot). Format 2 reads only four tiles per requested 512²
view; first-run latency and aggregate throughput are measured
separately. No inference about fresh uncached views, physical stylus
latency, or arbitrary millions of strokes.

Final native API35 run: baseline totals 4701.59/5382.05/5072.16ms
versus format 2 24.43/29.87/29.47ms; first view 7.58/9.04/8.67ms,
all 12 restored views 5.04–9.65ms, exact pixel arrays. Save 22.54ms,
4,195,272 bytes. Independent earlier build run concurrently with
compilation: totals 35.15/26.42/31.96ms, first 14.39/8.06/12.02ms;
not universally below 10ms. Different native test runs and load,
not a direct controlled v1/v2 pair. Direct AndroidTest compile PASS.
