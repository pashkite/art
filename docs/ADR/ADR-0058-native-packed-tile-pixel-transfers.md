# ADR-0058 — Native packed integer transfer of canonical premultiplied pixels

Detect actual native channel byte offsets from the known opaque sample and
derive integer layout using platform byte order. For proven ARGB or ABGR
layouts and aligned row stride, use an IntBuffer bulk row transfer, swapping
red/blue only when required. Other layouts or unaligned rows retain the general
byte-wise path. No straight-alpha roundtrip, color conversion, new bitmap
format, or changed rasterizer. Stride, offset, cropped dimensions and zeroed
apron remain authoritative; integer crop seed and raw bytes are equivalent.
The test-only option retains the original transfer path for paired comparison.

## Verification
Native API35 Robolectric graphics/SQLite JVM -Xmx512m: 39 regressions PASS
(including randomized valid premul values, odd dimensions, nontrivial offset,
row stride, crop, untouched output padding and transparent-apron seed byte
parity). Added actual Android byte/crop/seed test; CI pending.
100K actual distinct 48-point records (4.8M points; 1000 hotspot, 100 long,
others distributed), paired same-state-cache undo/redo viewport paths
only changing pixel transfer. 40/40 exact each; alternating order.
- Dense cached history render p50 3.946→1.027ms, p95 7.092→1.714.
- Distributed cached p50 3.626→0.468ms, p95 5.183→4.916.
- Also 20/20 exact paired uncached views per region, no cache:
  dense p50 269.208→259.113ms, p95 316.180→283.319ms;
  distributed p50 22.398→17.355ms, p95 40.516→24.039ms.
Durable mutations p95 5.057/4.146ms separate, no physical input claim.
Single paired run, not proof of universal improvement. Dense cold still
far above 10ms; no product limit/normal Studio expansion.
