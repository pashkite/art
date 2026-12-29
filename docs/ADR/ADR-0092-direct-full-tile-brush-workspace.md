# ADR-0092: Direct full-tile brush workspace (private engine)

Status: private engine, no Studio change or file-format change.

When exactly one complete tile is touched, the reusable native brush workspace
already contains the final tightly packed pixels. The synchronous journal
commit explicitly borrows the array and publishes only detached canonical
pixels, so compare the previous/after arrays directly and avoid a redundant
256 KiB allocation and row copies. An aligned full-tile read fills transparent
only if absent; otherwise copy the decoded cache in one operation. Partial
edge, multiple tile, seams, validation and normal Studio remain unchanged.

Native API35 85 regressions passed; direct Android instrumentation source
compiled. Real brush regression checks exact journal bytes, alternating
layers, no-op erasures, cache isolation and reopen. Three actual 240-pair
40K brush comparisons; 187 single-tile edits each, identical source journal
bytes and restored pixels:
- Single-tile p50 3.057→2.948 / 3.165→2.890 / 3.354→3.009 ms.
- Single-tile p95 12.945→11.399 / 9.626→8.951 / 10.475→10.824 ms.
- All edits p50 3.502→3.389 / 3.768→3.729 / 3.726→3.551 ms.
- All edits p95 13.941→11.399 / 10.488→11.871 / 10.608→10.824 ms (mixed variation, not a tail-speed guarantee).
- Cumulative allocations 294,714,256→244,726,632 /
  293,634,400→244,210,704 / 294,348,400→244,491,640 bytes (roughly 50 MB saved per run).
No additional retained workspace. Keep for consistent median and allocation
improvement, not a universal p95 claim. Android runtime and physical S Pen
remain unverified. Continue eliminating redundant encoding/transfer work,
and check dense/seam brushes separately.
