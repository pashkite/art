# ADR-0102 — Optional durable exact vector viewport snapshot

Cold first render of dense vector artwork remains expensive. Reopen or
revisit after a prior render can restore up to 32 exact canonical tiles
from a bounded derived sidecar (raw payload <=8MiB). Save only current
revision/state cache entries, while the private store owner holds the
monitor, with the exact durable bound UUID + committed sequence/nonce
and renderer ABI fingerprint (ABI epoch, brush version, SDK and Android
build). A mutation/undo/redo changes the receipt; a stale sidecar is
ignored. If the canonical renderer output changes, bump this ABI epoch.
No .artium or authoritative SQLite format change. Default OFF; explicit
BoundMixedDocument.create/open persistVectorTiles option. Healthy close
may save; an invalid sidecar does not affect source recovery, and close
always releases stores. No public export integration.

The envelope contains exact big-endian premultiplied packed Int pixels
and SHA-256 over all metadata and payload, validated before publishing
any tile. Max32 tiles, bounded UTF-8 layer keys and dimensions, duplicate
or malformed descriptors rejected. New cache uses CREATE_NEW, existing
same recognizable owner can be atomically refreshed; never overwrite
a foreign collision or symlink. Failed/incomplete cache is harmless and
source untouched. Receipt proof is exact for supported private exclusive
store operations, not authentication against hostile raw SQLite
modification without a receipt. Temporary decode/packing may additionally
hold bounded raw arrays; no measured total RSS claim.

Native API35 108 combined regression tests PASS, including snapshot
exact raw bytes, stale sequence/ABI, corruption, foreign collision,
cancellation, actual bound vector 4 canonical restored tiles with
zero cold renders, stale receipt after edit, and mixed composite reopen.
Direct AndroidTest compile PASS; emulator runtime pending.
Actual 100K distinct 24-point strokes (10K hotspot), 4 unique aligned
512² views (16 tiles), 3 independent reopen rounds, same source and
cache capacity, exact pixels, baseline and restore order alternated.
Baseline total 4801.98/4644.91/4457.27ms → restored 30.25/29.89/30.09ms.
First view includes reading/verifying snapshot, 21.14/25.79/25.97ms;
remaining views 0.56–6.96ms. Save once 47.77ms, sidecar 4,194,756 bytes.
Only previously rendered unchanged tiles, not unseen cold areas or
physical pen-input latency. Next consider lazy individually verified tile
loads so the first restore need not decode every cached tile.

Counterbalanced prior experiments: ADR-0101 two-worker 100K reverse
order exact p50 1636.66→1171.62/1685.77→1190.65ms, p95
2538.36→1526.25/2726.68→1351.84ms confirms high-density gain.
10K reverse p95 332.67→457.79/322.22→532.74ms (first-run warmup bias),
median still improved. Adjacent pair single union stream rejected:
native106 exact, forward/reverse actual 100K p95 1277.52→1291.62/
1245.55→1282.21/1265.51→1264.94/1206.49→1254.42; owner allocation
decreases but total unmeasured, 10K p95 dependent on first-run order.
Reverted, keep independent pair pages.
