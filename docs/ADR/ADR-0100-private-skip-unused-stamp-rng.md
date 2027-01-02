# ADR-0100 — Skip unused random seeds for private deterministic stamps only

The shared rasterizer previously initialized and reseeded the random number
generator for every stamp even if its type never reads it. Keep the existing
public/default render path and all pencil/texture grain RNG order exactly.
Private vector tiles and disk raster brushes opt in to skipping RNG for
deterministic stamp types only. Bounds-only discovery never uses RNG.
No circle geometry/tilt/coverage shortcuts, no render ordering change.
Earlier combined RNG/no-tilt geometry experiment (ADR-0060) regressed;
this experiment isolates RNG alone and preserves actual output.

Native API35 102 regression tests PASS including both versions of all
admitted vector types, canonical cold tile parity and existing brush
suite. Actual raster 240 paired edits ×3 exact journal/reopen, cumulative
allocation ~11MB lower each; p50 4.980→5.001/4.874→4.630/4.697→4.637ms,
p95 13.143→12.227/11.748→11.596/13.475→13.957ms (variable).
Actual 10,000 distinct 24-point records (1,000 hotspot, 12 cold viewports)
×3 paired exact pixel arrays, p50 192.837→176.515/201.904→185.705/
202.024→203.282ms; p95 391.357→313.079/407.140→262.916/
416.285→300.759ms; cumulative allocations ~13MB lower.
Actual 100,000 distinct 24-point records (10,000 hotspot), 8 paired cold
frames exact: p50 1739.036→1666.137ms; p95 2566.748→2567.935ms
(effectively unchanged); cumulative allocations 1,956,616,384→1,887,037,408.
Cold dense rendering is still very far above 10ms. Retain for reduced
allocation, not a universal latency claim. Android test added.

## 브러시 v3 통합 (검증 대기)

v3 연필·질감의 결 타일은 stamp RNG를 사용하지 않는다. private opt-in에서만 해당 RNG를 생략하며, v1/v2 연필·질감과 지우개는 기존 RNG를 유지한다. bounds-only는 결 타일을 생성하거나 그리지 않는다. v1–3 canonical viewport 및 래스터/alpha-lock/지우개 동등성 회귀를 추가하였다. 통합된 수치와 실제 S Pen 지연은 별도 검증 전에는 주장하지 않는다.
