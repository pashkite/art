# 다음 작업 (`NEXT_TASK.md`)

- ADR-0122 review repair: check numbered startup summary with seven host regression tests and actual CI log replay; retain all three cycles and separate rapid navigation. Full CI/review before #111 merge, same gate for subsequent steps.

- 2027-01-02 개발용 main 통합: ADR-0125 실제 강좌/크로키 preview/모작 reference, Android/Device/Release/UI 및 기존 Monkey 성공. 소유자 잔여 ANR 위험 기록 조건부 승인에 따라 #111부터 #112–124 순차 검증·리뷰·병합. 이전 보류 지시를 이 조건으로 갱신. 신규 ANR/회귀 발생 시 원인 진단 및 중단; 테스트 완화 금지. 정식 배포와 normal Studio 용량 확대 금지, S Pen 실측 10ms 미완. 다음 stage에도 진단/실제 UI 최적화 및 위험 기록 보존.

- ADR-0125 Android/Device/Release/UI 정상, actual course/croquis preview/copy 검증 완료. ANR 이후 144K 재발 없음에도 원인 미확정; 병합은 검증과 사용자 결정 이후. timed pose 및 실제 S Pen 별도.

- ADR-0125: 강좌·크로키 preview·모작 full/thumbnail 및 기존 3+1 cold/24 scroll/12 detail 실검증, Practice initial state 및 Course native CI. 이후 ANR 재현 및 원인 증거 우선, timed pose 준비성 없이 변경하지 않음.

- ADR-0124: 실제 Compose 레슨 참고 이미지 key 전환/원본 URL과 네 번째 cold 자료실 진입, 기존 CI/Monkey 확인. ANR 근본 원인 미확정.

- ADR-0123: 홈 catalog cold parse/cover decode 분리 후보 native regression 및 실제 tablet warmup cover, 원래 Monkey 및 target UI CI 확인. 기존 ANR 원인 미확정/병합 보류. 다른 레슨 카드/연습 timer 준비성 별도 검토.

- ADR-0122: 동일 에뮬레이터 A-B-B-A 성공, grid 81.795→76.72s/p95 중앙값 250→250ms. 임시 CI job 제거 후 전체 CI 재검증. 참고 decode 후보 유지, frame 개선/ANR 해결 미확인. 다음은 cold startup 6.4s와 main thread blocking 원인 구체화(필요시 격리 runner의 startup/thread trace 짧게 수집), 실제 Home/lesson/reference/croquis load 구분. 시간제 croquis timer는 이미지 준비 전 시작하지 않도록 기존 동작 보존.

- ADR-0121: 보드 per-card lazy 및 background decode 후보 전체 CI 성공. 2,000개 메모+두 번째 보드 Compose 회귀 포함, app test task 실행 성공; ANR 원인 미확정.

- ADR-0120: 커리큘럼 후보 CI 결과 확인 후 독립 grid/detail background decode 및 catalog index 후보 검증. 기존 동일 시나리오/실제 이미지 및 Android 픽셀 동등성; ANR 원인 미확정.

- ADR-0119: baseline 진단 완료 후 독립적 커리큘럼 스트림/IO 후보 CI 및 동일 startup/grid 비교. 기존 ANR 원인 미확정.
- ADR-0118 고정 UI 1차는 새 그림 스크롤 확인 단계에서 실패(앱 ANR/FATAL 없음). 실제 scrollable bounds 및 단계별 검증/오류 로그 보강 후 재실행.
- ADR-0118 후속: 동일 tablet Monkey 2회 성공(24,000회). 별도 release 자료실 고정 UI 재현 및 프레임 측정, ANR 원인 확인 전 병합 보류.
- ADR-0118: 재발한 태블릿 ANR 원인 확보 전 #111 이후 병합 중단. 앱 코드/Monkey 기준 유지, ANR 전용 스택 수집 후 원인 수정·회귀 검증.

## 2027-01-01 ADR-0100 v3 통합 검증

- v1/v2 연필·질감 및 지우개 RNG 유지, v3 결 타일과 bounds-only 최적화 보존. v1–3 픽셀 회귀/Android 검증 후 적용.

## 2027-01-01 브러시 v3 / bounds-only 통합 검증

- 기존 v1/v2와 v3 결 타일 유지. v3 래스터 journal, alpha-lock, 벡터 canonical crop/Undo/Redo/reopen 회귀 테스트 통과 후 병합. 실제 S Pen 지연 및 전체 Studio 동등성 별도.

## 2026-12-31 최신 인계: 연필·질감 결 타일 이후

- ADR-0117 브러시 버전 3: 연필·질감 결을 타일 한 번으로 그림. 버전 2 이하 획은 예전 점 방식 유지.
- 다음: 실제 S Pen으로 큰 연필 긴 획 프레임 시간과 질감 비교(소유자 눈 확인). 종이 결 255px 반복이 넓은 음영에서 보이면 주기 확대(510px, 단계 수 조정) 검토.

## 2026-12-31 최신 인계: Studio 바·팔레트 재구성 줄이기 이후

- ADR-0116 chrome view: 바·팔레트는 획 커밋에 재구성되지 않음. 레이어를 보여 주는 패널만 컨트롤러를 직접 읽음. 수명주기 수집으로 백그라운드에서 수집 중단.
- 다음: 실기기에서 긴 획 연속 커밋 시 프레임 시간 비교(Layout Inspector 재구성 횟수 포함). 새 패널은 chrome view에서 layers/commandCount/revision을 읽지 말 것.

## 2026-12-31 최신 인계: Studio 캔버스 미리보기 최적화 이후

- ADR-0115 경로 미리보기 증분화, 변형 Paint/Matrix 재사용, lift 리스트 1회 생성. Host 동등성 테스트 PASS, 실기기 프레임 시간 미측정.
- 다음: 실제 S Pen으로 긴 지우개 획과 변형 드래그의 프레임 시간 측정. 대형 캔버스 작업 순서는 아래 인계 유지.

## 2026-12-29 최신 인계: exact vector tile snapshot

- ADR-0102 Native108 PASS, bound optional 16 previously drawn tiles 100K actual reopen 3회 전체 4.46–4.80s→~30ms, 첫 21–26ms/기타 .56–6.96ms. Save 48ms/4.19MB. 기본 OFF.
- 다음: per-tile checksum + checked lazy index, first restore requested tiles만 읽기. 새로운 cold 영역과 physical S펜 및 main 순차 검증 별도.


## 2026-12-29 최신 인계: bounded cold tile parallel

- ADR-0101 2 helper private opt-in, 100K actual dense cold p95 2.68→1.37–1.45s, exact pixels. 기존 10ms 물리 목표와 별개.
- 다음: adjacent pair union streamed once(중복 DB decode reduction), current receipt 기반 derived disk tile cache / cold revisit, global history separate. 실제 Android parity·main 순차 검증 우선.


## 2026-12-29 최신 인계: deterministic seed skip

- ADR-0100 Native102 tests PASS. 100K/10K hotspot cold p95 약 2.57s 여전히 큰 병목, cum alloc 70MB 감소. 다음: bounded independent cold tile render parallelism/segment endpoint proof를 실제 dense workload로 검토; 순차 병합 우선.


## 2026-12-29 최신 인계: checkpoint Android fail-closed

- ADR-0099 JVM35 + native29 tests PASS(중복 포함), source/foreign/new checkpoint exact, 빈·invalid magic 거부. Android app-private runtime CI 확인 필요.
- 다음: main CI 및 순차 병합 우선, dense cold viewport/전역 mixed history 설계. 일반 Studio cap·제품 배포 불변.


## 2026-12-29 최신 인계: 선택형 dense memory stage

- ADR-0098 actual 60tx×3 exact, p95 8.89–14.10ms, 두 flag 기본 OFF. transient <2MiB, 1MiB 초과 retained 금지.
- 다음: 실제 Android 검증 및 순차 병합, checkpoint app-private hardlink 제약 안전 처리 및 dense cold viewport / global history. 일반 Studio cap 불변.


## 2026-12-29 최신 인계: stage memory 재사용

- ADR-0097 23 JVM tests PASS, 60 actual tx×3 exact, 누적 할당 19–22MB 감소. 1MiB 추가 retained/store, p50 변동.
- 다음: opt-in dense mode 전용 <=2MiB stage 실측, spill/retention tradeoff, Android checkpoint 충돌 안전성 및 #105 harness CI 먼저 확인.


## 2026-12-29 최신 인계: 선택형 고엔트로피 저장 모드

- ADR-0096 실제 60tx×3, dense p95 69–90→13–25ms, file +15.4%, decoded pixels exact, tight quota fallback byte exact. 기본 OFF, 제품 변경 아님.
- 다음: bounded stage workspace reuse와 2MiB 메모리 stage 선택의 latency/heap 실측; CI 및 #105 테스트 수명 수정 검증 순차 반영.


## 2026-12-29 최신 인계: stamp discovery

- ADR-0095 native API35 23 tests PASS, 240 actual paint×3 exact, median 개선·누적 할당 11MB 감소. p95 일관 개선 아님.
- 다음: 밀집 tile의 압축/저장 latency와 storage quota 비용을 동시에 측정, conservative 선택 검토. 정상 Studio cap/format 불변, S펜 실기기 별도.


## 2026-12-29 최신 인계: 압축 prefix 복사 제거

- ADR-0093: 실제 60 tx 3회 byte-identical 31.88MB, cumulative alloc 약 32–35MB 감소, dense p95 여전히 66–91ms. JVM 21 tests PASS; Android pending.
- 다음: exact stamp bounds-only discovery, dense cold compositor, checkpoint Android hard-link 제약 검토; 기존 Studio 한도 불변.


## 2026-12-29 최신 인계: 대형 캔버스 53단계 이후

- ADR-0088 optional verified ARI1 recovery index, native78 distinct PASS, direct AndroidTest compile. 10K reopen p50 1689→20ms, 100K 16611→187ms (exact 256 active tiles); actual appended-tail 256 tx 17.88s→254ms. First/invalid cache full validation unchanged. Buffered SHA actual brush pairs exact.
- 다음: 개별 store atomic global action link (AVH4/ATP4/AMB4)로 AMB3 extra fsync 제거, legacy modes/index 보존. Per-store history identity 검증 후 bounded global undo. Dense cold 렌더 병렬화, normal Studio/물리 S Pen 미완.

## 2026-12-29 최신 인계: 대형 캔버스 52단계 이후

- ADR-0087 packed big-endian alpha validation (zero/opaque only provably valid skip), native73/최종 journal12 PASS, 6 actual 10K reopen pairs exact p50 2.78→1.96/2.46→2.01s.
- 다음: verified recovery index (compressed prefix SHA-256, bounded metadata/ref/history/receipt snapshot, exact tail replay, corrupt fallback), global linked receipts, dense cold parallel proof. Normal Studio/physical S Pen 미완.

## 2026-12-29 최신 인계: 대형 캔버스 51단계 이후

- ADR-0086 decoder raw/Inflater reuse, native72 PASS, AndroidTest direct compile PASS. 100,000 actual raster tx/256 active tiles exact on two reopen pairs, 52.94GB→0.479GB cumulative allocation (-99.1%), 29.47~29.80→25.12~25.51s (still linear).
- 다음: 안전한 선택적 재열기 index cache/검증된 압축 prefix SHA-256, bounded ref/metadata/history/receipt snapshot, 정확한 tail replay와 corrupt fallback. 이후 global link 내장/실행취소, cold 병렬화, physical S Pen 및 normal Studio parity. 기존 상한 유지.

## 2026-12-29 최신 인계: 대형 캔버스 50단계 이후

- ADR-0085 ≤4 tile brush input/after/transfer reusable arrays (~3MiB), 70+1 targeted PASS, 480 actual paired raster bytes exact, caller alloc -47.8%, p95 9.19~9.31ms (brush+fsync), coordinated raster p95 10.44~10.97ms (display 제외).
- 다음: 개별 store atomic global link metadata로 extra intent fsync 제거, exact history/cursor, 또는 bounded history. Dense cold 병렬화/정확성·메모리 검증, normal Studio와 물리 S Pen 미완.

## 2026-12-29 최신 인계: 대형 캔버스 49단계 이후

- ADR-0084 AMB3/AMJ1 단일 store durable intent + before/after receipt 복구; native70 PASS, 480 actual mixed pairs exact. Extra fsync 비용 raster p95 12.11~14.34ms/vector 5.93~6.33ms, 물리 미측정.
- 다음: 글로벌 action ordinal/metadata를 개별 store transaction 자체에 넣어 추가 fsync 제거하는 설계 검증, 또는 bounded history + per-store exact action identity/cursor 검증, global undo. Dense cold 최적화/normal Studio/실제 S Pen 별도.

## 2026-12-29 최신 인계: 대형 캔버스 48단계 이후

- ADR-0083 기존 native transfer scratch output 재사용만 채택, output IntArray 재사용은 cold 회귀로 폐기. Native65/48 actual paired exact; host allocation -15.5~15.7MB/24, p50 개선, p95 변동.
- 다음: single-store action intent + durable receipt replay, 새로운 bound pair format의 no silent downgrade. Cold dense parallel rasterization은 order/Skia 동등성/worker·memory 상한 별도 검증. Normal Studio/물리 S Pen 미완.

## 2026-12-29 최신 인계: 대형 캔버스 47단계 이후

- ADR-0082 reuse one bounded encoder raw/output/Deflater, Native64 PASS, 480 brush pairs exact. Host caller allocation 726→560MB per240, p95 16.67→11.56 /13.71→10.57ms; display 제외.
- 다음: shared vector output arrays/native transfer scratch로 반복 allocation 축소 (detached bitmap·transparent gaps·정확성 필수), single-store mixed intent/recovery. Normal Studio와 실제 S Pen 미완.

## 2026-12-29 최신 인계: 대형 캔버스 46단계 이후

- ADR-0081 compressed raster stage ≤1 MiB in-memory, overflow temp file, native63 PASS, 480 actual 24-point brush pairs journal byte identical/reopen pixels exact. p95 10.06→9.16 / 15.18→14.17ms (display 제외).
- 다음: reuse bounded raster codec work arrays/deflater 여부 실제 검증, single-store mixed action intent/recovery 및 글로벌 history. Normal Studio와 실제 S Pen 미완.

## 2026-12-29 최신 인계: 대형 캔버스 45단계 이후

- ADR-0080 ATP3 raster transaction receipt, AMB2 pair mode preflight, native62 PASS; 480 paired fsync edits exact. Android CI 대기.
- 다음: 한 store만 변경하는 fsync intent/recovery와 bounded global history; 별도로 작은 래스터 staging의 불필요한 디스크 I/O를 줄이되 픽셀/파일·장애 복구 정확성 보존. 물리 S Pen과 일반 Studio 미완.

## 2026-12-29 최신 인계: 대형 캔버스 44단계 이후

- ADR-0079 신규 AVH3 durable vector operation receipt, 이전 AVH2 no migration. Native60, 실제 480 paired append records exact, p50 약0.3ms 내외 추가 비용.
- 다음: raster durable receipt를 새 bound 버전으로 구현, 단일 store operation fsync intent/recovery 및 글로벌 history, #89 실제 연속입력 CI 검증. 실제 S Pen 10ms·normal Studio 미완.

## 2026-12-29 최신 인계: 대형 캔버스 43단계 이후

- ADR-0078 bounded pending stroke queue, accepted edit 순차 durable commit, superseded render 취소. Native59 PASS, 실제 rapid touch CI 대기.
- 다음: actual queue CI 검증(저장 순서·픽셀·reopen), mixed global action history와 crash recovery 설계, physical S Pen 및 cold/IO 병목. 기존 Studio/사용자 파일 유지.

## 2026-12-29 최신 인계: 대형 캔버스 42단계 이후

- ADR-0077 partial scratch clear, seed/unknown full fallback, native58, 48 actual paired exact; reused clear -99.62%.
- 다음: 실제 mixed debug UI 입력이 저장/렌더에 막히는 병목을 bounded serial queue + pending preview + latest frame coalescing으로 해결. 모든 수락 획의 순차 durable commit 및 실패/재열기 검증, 물리 10ms 미확인.

## 2026-12-29 최신 인계: 대형 캔버스 41단계 이후

- ADR-0076 보수적으로 좁은 cold tile crop, bucket <1MiB. Native57, 48/48 exact 101352 실제 획, native read -94.1% 추가.
- 다음: scratch apron clear를 이전 stamp의 보수 bbox에 한정(예외/seed/fallback 포함)하고 정확성·실제 성능 확인. 혼합 Lab CI, global action history·physical S Pen 계속. 일반 Studio 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 40단계 이후

- ADR-0075 exact SRC cropped native transfer; native56 및 48/48 실제 paired pixel exact, read bytes -84.9%. 속도 일부 개선/변동. Android device CI 대기.
- 다음: completely cold compact tile 내 보수적 painted extent만 읽는 방식의 픽셀·메모리·성능 검증, 실패/seed/unknown fallback. #84 실제 UI 전환 수정 CI, global action history·paired recovery와 physical S Pen 미완.

## 2026-12-29 최신 인계: 대형 캔버스 39단계 이후

- ADR-0074 bounded multi-layer cold batch ≥256, raw cap16384/records2048/raw4MiB, native55/48 actual paired exact; cold hotspot 감소, far tail 변동.
- 다음: canonical apron 전체 native byte transfer의 정수 SRC crop 대안 검증(정확성·속도 확인 후 채택). #84 실제 UI/CI, 혼합 global action history/paired recovery 및 물리 S Pen 목표 미완.

## 2026-12-29 최신 인계: 대형 캔버스 38단계 이후

- ADR-0073: bound cached mixed renderer와 실제 debug-only Lab 연결; native54 PASS, Activity 컴파일. CI에서 실제 raster/vector 터치·pan·reopen 및 release manifest 확인 대기.
- 다음: 실제 에뮬레이터 검증 완료 후 bound 혼합 작업의 단일 durable global action history/paired recovery 설계 및 실패 주입; 편집 지연 병목 계측, physical S Pen 입력→표시 p95 10ms 미확인. 일반 Studio와 사용자 문서 변경 금지.

## 2026-12-29 최신 인계: 대형 캔버스 37단계 이후

- ADR-0072: private bound .mixlab pair manifest와 양쪽 read-only preflight/owner lock, native53 PASS. 잘못된 pair raster torn recovery 이전 거부, exact reopen, no auto reset.
- 다음: 기존 debug VectorCanvasLab/LargeCanvasLab의 UI 패턴을 바탕으로 bound mixed owner를 단일 background worker에서 운영하는 격리 debug-only mixed lab 화면. 실제 raster/vector 선택·touch/edit/render/reopen, 사용자 문서·일반 Studio 한도 유지, global atomic undo/paired checkpoint가 아직 없음을 표시. 실기기 10ms 검증 별도.

## 2026-12-29 최신 인계: 대형 캔버스 36단계 이후

- ADR-0071 review follow-up: SQLite 비삭제 손상 처리기 및 손상된 벡터 원본 보존 회귀 테스트. CI 검증 후 다음 단계.
- ADR-0071: 새 bound-only raster/vector UUID primitive, read-only mode preflight 및 no reset. Native52 PASS (최초 WAL byte 변경 실패 수정), 정확한 reopen 및 wrong mode/identity no byte mutation 검증.
- 다음: 고정 .mixlab manifest로 document UUID + 두 store UUID + dims binding, layout owner lock과 양쪽 read-only preflight 후에만 recover/open. 완전히 새로운 directory exclusive create, 중간 생성 실패/누락/손상 fail closed. Pair wrapper의 실제 혼합 viewport reopen/교환 파일 거부, no cross-file atomicity 주장. 기존 제품 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 35단계 이후

- ADR-0070: proof144→62, native51 + 실제 80 paired exact. Unaffected p95 11.66→4.37 /7.09→3.54ms. Edited tail 변수, cold 전체 개선 없음.
- 다음: private bound mixed store identity와 안전한 preflight/open(새 bound format만, 기존 파일/제품 한도 유지); 그 뒤 mixed atomic history 및 안전 debug UI 통합. 실제 S Pen p95 10ms 미충족, dense cold 지속 개선.

## 2026-12-29 최신 인계: 대형 캔버스 34단계 이후

- ADR-0069: 영향 없는 frame revision proof rebind, 작은 dirty frame 이전 state 보존. Native51 + 실제 80 paired exact, 36 edits/27 unrelated hits 각; p95 remote 6.89~7.13ms, edited 35.18~49.13ms, 전체 cold 포함 개선 없음.
- 다음: 동일 revision pair의 dirty proof를 render 범위 한 번만 계산해 최대 16 frame에서 재사용(UNKNOWN/expired/meta 동일 fallback, 정확성 동일); 또는 bound mixed store immutable identity 및 안전한 open. Global atomic history/normal Studio/실기기 미완, 기존 제품 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 33단계 이후

- ADR-0068: 동일 상태 분리 frame LRU(기존 4MiB, 16 entries). Native50 + 실제 80 paired exact; 36/40 hits 두 번, warm revisit p95 22.18→1.14 /32.30→1.58ms. Cold/수정/물리 입력 별도.
- 다음: 다른 viewport의 raster/vector 변경이 해당 frame과 확실히 겹치지 않는 경우에만 revision 재사용 검증(UNKNOWN/만료/history/layout 변경 fail closed) 또는 mixed store identity 및 안전한 작업 소유권 검증. 글로벌 atomic undo, 일반 Studio, physical S Pen 여전히 미완; 기존 제품 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 32단계 이후

- ADR-0067 compact exact vector cache, native49 회귀 + 실제 80 반복/20 fresh cold exact. Near 반복 median 513~536→13.52~14.62ms, 전체 p95 749~763→42.89~51.54. Cold 전체 p95 회귀, far 반복 median 일부 회귀, 실제 입력 10ms 미충족.
- 다음: 동일 revision/layout/background의 disjoint viewport revisit에 기존 최대4MiB packed frame 예산 안의 bounded LRU 검증. 두 저장소 및 metadata 변경, undo, 취소 후 stale 금지, 실제 대규모 4개 분리 viewport 반복에서 cold/warm 분리. Mixed identity 및 global atomic history/ordinary Studio 통합 별도. 기존 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 31단계 이후

- ADR-0066: clipping base/source exact offset crop, native48 회귀+2 실제 40 paired views 모두 exact. 4096 specs/100862 strokes, 전체 cold p95 429.44→201.21 /560.34→198.53ms, 타일 render7890→786.
- 다음: dense cold canonical stroke replay를 단계별 profiling하고, exact 동일 픽셀 검증을 전제로 전 단원의 잔여 렌더 비용 축소. 예: 제한된 grouped canonical union scratch 검증(기존 각 타일 lokal 좌표·apron·brush RNG 및 premultiplied 정밀도 변경 금지), 또는 안정된 revision-bound background prewarm(입력/내구성·취소 우선, 메모리 상한). Mixed identity/global atomic undo 및 ordinary Studio 연결, real S Pen에 별도 작업 필요. 기존 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 30단계 이후

- ADR-0065: clipping 없는 masked vector exact crop, native47 회귀 + 실제40 paired views 두 번 exact. 4096 specs/101303 strokes masked cold 전체 p95 611.51→176.66 /635.69→181.37ms. Mask 누적 읽기 pixels 767295488→1486417. 이전 Canvas SRC crop transfer median 악화로 폐기.
- 다음: clipping base의 정확한 alpha bounds와 document-space offset을 유지하면서 clipped source 처리 범위 축소 검증(오파시티 무시 base 규칙, orphan clipping, empty vs absent base, mask). 모든 blend/edge/undo parity·실제 다층 clipped benchmark 필수. 일반 Studio 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 29단계 이후

- #59 검증 후 병합 main 확인 대기; #72–75 순차 CI. #75 shared vector scratch within mixed render: native46 회귀+2 실제 probes PASS, 4096 specs/101303 records 40회 두 번 exact. Scratch 543→60, 전체 cold p95 340.91→153.61 /234.12→155.64, far p95 340.91→77.83 /175.16→61.40ms.
- 다음 canonical bitmap 전체 native transfer 대신 정확한 256×256 crop transfer 검증(원본 AA/apron 유지, SRC premul byte equality, seed도 가능하면 검증); dense cold/large layer profiling, mixed identity/atomic edits, Studio 연결/실기기. 기존 제품 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 28단계 이후

- #74 spatial candidate metadata/실제 layer reach proof로 unmasked/no clipping source의 canonical 조회 영역을 먼저 축소. 4096 specs/101303 actual records 40회 두 번 exact, tile renders 11783→809, region pixels 767M→8.51M. Far cold median 83.83→49.74/84.93→57.73ms, 전체 p95 452.56→295.90/190.55→193.12ms. Native 45회귀+2 probes PASS.
- 다음: 혼합 viewport의 source별 scratch bitmap/native transfer buffer 반복 할당 줄이기(동일 canonical clear/reuse, render scope 안에서만 공유·취소/예외 cleanup); dense cold 및 많은 레이어의 실제 측정 계속. 일반 Studio 한도/실물 검증 남음.

## 2026-12-29 최신 인계: 대형 캔버스 27단계 이후

- #73 vector source의 actual premul alpha extent crop. 4096 specs/101303 actual strokes 40 paired views exact, cumulative source bitmap pixels 767.3M→1.49M (RSS 아님), cold p95 329.63→255.48ms. Mask/clipping full fallback. Android parity 추가.
- 다음: 공간 index scan에서 conservative stroke painted coverage를 얻어 빈 canonical tile 조회 자체를 줄이는 방식 검증. UNKNOWN/overflow/legacy/metadata 수정은 full fallback. 밀집 cold actual rasterization 및 일반 Studio/UI/물리 입력 남음. 기존 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 26단계 이후

- #58 main CI 완전 성공, #59 main ancestry 연결·검증. #70–71 기존 Android 실제 parity·CI 모두 성공.
- #72 새 private lineart store optional viewport-first covering index, 기존 store migration 없음. 101303 actual 24pt/4096 specs/2048 populated vector: admission p95 75.56→5.43ms; full cold p50 222.98→157.28ms, p95 298.59→301.80ms (tail 개선 없음), 40/40 exact. Native 43회귀+2 probes PASS, Android 대기.
- 다음: visible vector source마다 투명 영역을 제외한 실제 tight raster crop/작은 합성으로 비용 절감. 마스크/클리핑 기존 전체 경로 fallback, 17 blend/경계/pan/undo 픽셀 정확 검증. 초기 밀집/실기기 목표 미충족, 일반 Studio 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 25단계 이후

- #71 latest-only async mixed worker native 41회귀+2 actual probe PASS. 40K 4096 specs/2048 실제 globally populated vector layers/101303 distinct 24점 획, 120 rapid requests에서 119 stale 미전달, 마지막 pixel exact. submit p95 0.00556ms, final cold ready 897.86ms; 제출 시간과 실제 화면 갱신 지연을 구분. Ordinary Studio UI 미연동.
- RNG/원형 stamp 특수화는 exact이나 dense/distributed p95 회귀하여 폐기(ADR-0060). 다음: 대규모 layer cold admission을 SQL profiling으로 분리, grouped occupied raster/vector 후보 조회 또는 검증된 공간 인덱스/ bounded persistent canonical cache 검토. Mixed source identity/global history 및 실제 앱 연결, 물리용 검증 별도. 기존 제품 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 24단계 이후

- #58 main 병합, CI 대기. #65 동일 SHA 재검증 전체 성공(최초 navigation race 및 lab launch timeout 기록 유지). #67 actual Device 성공, #68~70 CI 순차 확인.
- #70 uncached 2–4 tile union metadata 사전 admission·256 records/기존 raw budget 한정. 100K actual 48pt 20 views 각각 exact. 분산 cold p95 34.93→28.70ms, dense 20/20 fallback p95 325.20→319.60ms(의미 있는 개선 주장 안 함). 40회귀+probe PASS.
- 다음 dense cold stamp drawing CPU/allocations 개선(원본 ink/round/marker의 RNG 쓰지 않는 phase 및 no-tilt 원형 경로 검증), high layer tests, raster/undo cold, mixed identity/global history, async UI, physical device. 일반 Studio 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 23단계 이후

- #69 native byte order 확인 packed premul transfer, 39회귀+1 100K actual probe PASS. Same history-cache dense p95 7.09→1.71ms, distributed 5.18→4.92; cold canonical dense 316.18→283.32ms, distributed 40.52→24.04ms. 모든 40+20 각각 동일. Android parity 추가; 순차 CI/병합.
- 다음 dense cold 후보 query/decode 중복·stamp 렌더 비용 줄이기, bounded group prefetch/streaming proof; memory budget 유지, 실제 100K+ 및 많은 populated layer, raster total/undo, mixed identity/atomic undo, async UI와 실기기. 일반 Studio 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 22단계 이후

- #57 main CI 성공; #58 main 합류 재검증. #64·66 실제 Android pixel parity와 CI 통과. #65 실제 raster pixel parity 통과했지만 Lab launch timeout 및 release phone navigation 예외, 동일 SHA 재시도. #67 main ancestry 통합 후 재CI.
- #68 정확한 런타임 벡터 history state 기반 tile 재사용: native 38회귀+2 probes PASS, 100K 실제 48점 획/480만 좌표(1천 hotspot), 반복 Undo/Redo dense p95 131.63→9.18ms, distributed 19.90→5.15ms, 40/40 각각 exact; durable mutation p95 5.31/2.06ms 별도. 최초 cold dense draw+read ~803ms, 임의/evicted history와 물리 입력 미충족.
- 다음 cold dense 실제 렌더 개선, 큰 데이터/많은 populated layer 측정, raster total/undo, mixed identity/atomic undo, async UI 및 실제 기기. 파일 형식·일반 Studio 한도 불변.

## 2026-12-29 최신 인계: 대형 캔버스 21단계 이후

- #67 최종 비투명 tile one detached canonical copy, bounded 기존 LRU prime. native 37회귀+1 paired probe 2회 PASS, 120/120 exact씩. 전체 tile render p95 11.25→8.33 / 10.36→7.71ms; commit+render total p95 15.07→10.85 / 11.63→11.14ms로 10ms 이상. #66 12×12 actual damage p95 3.09ms, #64 vector append p95 8.00/8.06ms. #57 main 병합 확인 및 CI 대기. #58~67 순차 통합/검증.
- 다음: 전체 tile commit+render p95, 밀집 cold vector/교체/undo·redo, 많은 actual distinct strokes·레이어 분산 workload. 비용 분리와 pixel exact 검증, mixed source identity/global history, async UI 및 실제 S펜, 일반 Studio 한도 유지.

## 2026-12-29 최신 인계: 대형 캔버스 20단계 이후

- #66 실제 old cache/transparent 근거 raster precise damage, native 36회귀 +1 probe PASS, 120/120 exact pixel. 12×12 실제 변경·256² durable tile 120 edits에서 전체 tile→정확 rect composite p95 10.15→3.09ms / p50 3.69→1.01ms; commit p95 2.69ms 별도. ADR-0054 전체 tile paint는 p95 14.27ms로 아직 10ms 미달. #64 vector append replay p95 8.00/8.06ms.
- 다음: 전체 tile edit·cache miss·undo/redo·dense cold p95 최적화 및 벤치마크. bounded committed tile cache copy 검토, allocation/GC/metadata admission, mixed source identity·global undo/atomic transaction, async UI/줌/회전/변형. 일반 Studio 및 제품 한도 불변, 실제 S펜 별도.

## 2026-12-29 최신 인계: 대형 캔버스 19단계 이후

- #65 raster dirty tile journal + mixed 국소 합성 local 35 tests +1 probe PASS, 120/120 exact 픽셀. 120 래스터 edit p95 27.39→14.27ms, p50 10.20→4.76ms, commit p95 5.42ms 별도. #64 vector append replay p95 8.00/8.06ms; actual Android·순차 병합 대기.
- 다음: raster 갱신 p95 추가 확보(실측 allocation/GC/레이어 admission·pixel transfer 병목; 정확성 유지), mixed store 신원·전역 atomic edit history, async UI 및 확대/변형/출력. 물리 S펜 및 일반 Studio 통합 전 한도 변경 금지.

## 2026-12-29 최신 인계: 대형 캔버스 18단계 이후

- #56 main Android·Release 성공, #57 main 병합 준비 재CI, #58~63 원본 CI 성공(#61 Android 저장·#62 pan·#63 dirty edit 실제 pixelIdentical). #64 append-only replay local native 35 tests 및 120회 동일 픽셀 통과. ADR-0053; 순차 통합/검증.
- 같은 1,024 혼합 명세 / 8,376개 실제 24점 획+120 append 국소 갱신: p95 57.10→8.00ms, p50 37.58→4.15ms, commit p95 2.04ms 별도. 다른 workload, 실제 S펜 input→display/밀집 cold/undo/redo 10ms 미검증.
- 다음: raster dirty tile journal / cached composite 갱신과 mixed 파일 신원·전역 atomic edit history, async UI, 줌/회전/변형/샘플링/출력. 일반 Studio 파일/한도는 유지.

## 2026-12-29 최신 인계: 대형 캔버스 17단계 이후

- #56 병합 main CI 확인, #57~60 원본 CI 통과, #61 Android hard-link 거부를 exclusive reservation+atomic move로 수정(재검증), #62 pan native p95 7.08ms, #63 국소 편집 composite native 33 tests 및 120회 정확 비교 통과. 최종 통합 CI와 순차 병합 확인. PROGRESS.md, ADR-0044~0052.
- 다음: 변경이 모두 append-only임을 안전하게 증명할 때만 canonical tile 캐시 위에 새 획을 순서대로 추가해 vector-layer 재생 병목 개선. 편집/삭제/undo·redo/저널 만료는 기존 정확한 재생으로 fallback. 동일 native premul·현대/구형 brush·겹침/여백/clip 테스트, 120 편집 실측. Raster dirty journal과 혼합 파일 신원/전역 atomic edit/undo, 실제 UI와 확대/변형/샘플링/출력/실기기 검증 별도.
- 실제 1,024층 명세/8,376획 120개 2px pan cloud p95 7.08ms. 120 벡터 편집 국소 redraw p95 61.63ms (full 73.84ms), 물리 S펜/최초 밀집 render 10ms 목표 미충족. 일반 .artium 및 각 변 8192/총 4096²/64층 제한 유지, 전체 통합과 실제 기기 검증 전 공개 배포/상향 비활성.
- 아래 과거 항목은 일반 Studio의 남은 검증이며 최신 인계 우선.

## 펜 시작 하위 합성본 (ADR-0025)

ADR-0025의 같은 분산 획 조건에서 b0a7b80과 펜 시작·합성·RSS를 비교한다. 하위 편집이 잦을 때의 손익과 실기기 입력 지연도 확인한다.

## 분산 벡터 측정 준비

tools/raster/DistributedVectorProbe.md의 독립 실행 방법으로 분산 획 합성과 메모리를 측정한 뒤 병목을 판단한다.

## 벡터 합성 타일 (ADR-0024)

실기기에서 캐시 수용량을 넘는 분산 획·밀집 획, 마스크·클리핑과 화면 이동을 검증한다. 전체 출력과 활성 층 복원 비용을 분리하고 ADR-0023 혼합 Undo 지연을 추적한다.

## 혼합 문서 재검증 (ADR-0023)

두 히스토리의 래스터 복사·패치 비용을 같은 프로세스에서 분리한다. 4K 다층의 전체 벡터 재생과 합성부터 측정한다. 1만~1,000만 획은 별도 데이터 구조 실험으로 시작한다.

## 획 확정 시간 (ADR-0022)

실기기와 에뮬레이터에서 혼합 문서 Undo·Redo 반복 횟수를 늘려 할당·GC·프레임 지연과 함께 비교한다. Studio 펜 입력부터 화면 표시까지 확대·이동을 포함해 측정한다.

## 대형 문서 5단계 (ADR-0018~0021)

실제 Studio 펜 입력에서 4K 긴 대각선·대칭·지우개와 마스크 혼합 시 캐시 재구축 및 펜 지연을 측정한다. 전체 화면 합성에서 뷰포트 전용 출력으로 옮기기 전 스포이드, 변형, 화면 이동 중 이전 영역 복원과 회전·미러·축소 픽셀 일치를 검증한다.

벡터 1만 획 밀집·긴 획·반복 교차점, 캐시 초과 시 활성 레이어 재렌더 비용을 실기기에서 측정한다. 20·64층은 내부 시험 조건이다. 1× 미만 축소와 전체 화면 mip, 브러시별 여백 및 합성 정확도 검증을 추가한다.

1. 기기에서 4K 밀집·희소 편집의 패치 개수, 펜 지연, 파일 교체와 강제 종료 복구를 측정한다. 기존 한도에서 공유 타일 풀·디스크 세대 저널과 퇴거, 복구 실패 주입부터 구현한다. 기존 파일 읽기와 백업 왕복을 보존한다.
2. 거리 기반 자국과 화면 합성을 타일에 연결하고 기존 4K 결과와 대조한다. 도구·출력 이관 및 ADR의 단계별 조건 전에는 제한을 유지한다.
3. Android SDK 36, Build Tools 35.0.0과 JDK가 있는 CI에서 `./gradlew --no-daemon lintDebug testDebugUnitTest :core:model:test assembleDebug`, 기기 연결 후 `bash .github/scripts/device-tests.sh`를 실행한다. 별도로 실제 갤럭시 탭 및 S펜에서 ADR-0018의 시나리오를 검증한다.

최종 갱신: 2026-12-01 (코드·콘텐츠 감사 반영). 근거: `docs/KNOWN_ISSUES.md` 3절.

## 00. 배포 (ADR-0014) — 남은 일은 소유자 단계
- `docs/RELEASE.md` 2절 순서대로: 업로드 키·GitHub 비밀값 → Play Console 계정 → 개인정보 처리방침 공개 주소 → 실기기 확인 → 누드 자료 기본값 결정 → `1.0.0`·`v1.0.0` 태그.
- 에이전트 후속 후보: 화면별 계측 UI 테스트, Robolectric 4.15+ 이후 API 36 테스트.

## 0. (코드 완료 2026-12-16, CI 대기) 펜을 떼도 선이 바뀌지 않게 (G17, ADR-0013)
- 실기기 확인:
  - 손떨림 보정 0·50·90에서 펜을 떼기 전후에 선이 그대로인지
  - 위 레이어에 가려지는지, 곱하기 레이어·투명 픽셀 잠금에서 그리는 동안과 뗀 뒤가 같은지
  - 지우개로 지우는 모습이 바로 보이는지
  - '나중에 보정'을 켜면 뗀 뒤에 다듬어지고, 끄면 그대로인지(앱을 다시 켜도 설정 유지)
  - 큰 캔버스(예: 4000×3000)·레이어 여러 장에서 첫 자국이 늦지 않은지
- 다음 후보: 문지르기·유화 붓의 그리는 중 표시.

## 1. (완료 2026-12-01, CI PASS run 46626032572) PR #4 병합 + 저장 유실 경로 수정 (G02)
- `fix/1.0.0-rc2-device-validation`을 `claude/amazing-allen-r1mlkh`에 병합하고 작업 유실 경로 4건 수정, 회귀 테스트 5건 추가.
- 남은 일: `main` 반영(사용자 승인) → 실기기 '그리기 → 뒤로가기 → 재진입' 확인.

## 2. (완료 2026-12-01) 학습 실습 캔버스(G05)·진단 실측(G06) — 실기기에서 S펜으로 실습·진단을 직접 해 보고 체감 확인

## 3. 커리큘럼 콘텐츠 재작성 (G01, CI-Q01) — 대형 작업, F01~F07·H01·A01 완료(9/20)
- 직접 작성 트랙 20/20 완료. 모든 트랙의 단원별 이론·도해·시연 작성 완료.
## 2-1. (완료 2026-12-04, CI 통과) 되돌리기 메모리 폭증·타임랩스 되돌리기 반영 (G13, ADR-0008)
- 실기기: 수백 획 작업 중 펜 반응·앱 종료 여부, 되돌린 획이 MP4에 없는지 확인.

## 2-2. (완료 2026-12-04, CI 통과) 그리기 도구 1~3순위 (G14·G15, ADR-0009·0011)
- 실기기 확인: 두 손가락 확대·회전, 그리는 중 브러시 미리보기, 레이어 패널, 색상환, 올가미·이동·그라데이션·도형·텍스트·자, 필터, 이미지·3D 자세 불러오기, PSD 내보내기, 웹툰 자르기 저장, 애니메이션 GIF/MP4.
- 남은 개선 후보: CMYK ICC 색 관리.

## 2-3. (2026-12-04) 구글 드라이브 백업 (ADR-0007)
- 실기기: 설정 → 드라이브에 백업 파일 만들기 → 지금 백업 → 다른 기기에서 SAF 백업 복원으로 그 파일 복원.

## 3. 커리큘럼 콘텐츠 재작성 (G01, CI-Q01) — 대형 작업, F01~F07·H01 완료(8/20)
- 다음 트랙: H02(CURRICULUM.md의 H02 주제 확인). `figure2d.py` 마네킹을 확장해 쓰고, 해부학적 사실은 자동 채점하지 않으며(명세 §91) 구성선·비례처럼 기하로 정해지는 것만 객관 평가한다.
- 단원별 고유 이론(그 단원의 구조를 실제로 설명), 단계 도해 3개 이상·오답 도해 1개 이상의 단원 고유 기하, 단원 고유 벡터 시연을 작성.
- 트랙 단위로 진행(F01부터). 각 트랙 완료 시 `python3 tools/content_validator/validate_curriculum.py --quality-only`로 측정값 기록.
- 300단원 모두 Q1~Q4 PASS 시 `android-ci.yml`의 품질 게이트 `continue-on-error` 제거.
- 생성 스크립트를 쓰더라도 제목 치환이 아니라 단원별 원본 데이터(구조 설명·도해 좌표)를 입력으로 해야 한다.

## 4. (코드 완료 2026-12-03, ADR-0006) 3D 마네킹 (G03)
- Blender 메시 + 스키닝 + 소프트웨어 렌더, 포즈 저장·PNG 저장 연결. 남은 일: 갤럭시 탭에서 조작 속도와 PNG 저장 확인.
- 종이 스케치 탭(B03) 코드 완료 2026-12-03(G12). 타임랩스 일시정지 구간 저장·기본값 설정 완료(G09 일부). 다음: 학습·크로키 캔버스 타임랩스 녹화(G09 나머지).
## (대체됨) 2026-12-04의 행렬 관절·소프트웨어 마네킹(ADR-0010)은 위 ADR-0006 Blender 마네킹으로 대체됨

## 5. 테스트 보강 (G04)
- `:feature:learning`, `:feature:settings`, `:core:drawing` 브러시/변형/PSD 회귀 테스트.

## 6. 실기기 검증 (1.0.0 정식 전환 필수)
- `docs/KNOWN_ISSUES.md` 2절 6개 항목. 1~5 해소 전에는 `1.0.0-rc` 유지.

## 부록. 1.0.0-rc2 갤럭시 탭 + S펜 실기기 재검증 절차 (6번 항목 세부)
GitHub Actions 산출물 `Artium-1.0.0-rc2-debug.apk`를 갤럭시 탭에 설치(기존 `1.0.0-rc` 위 업데이트 설치 가능)한 뒤 아래 순서로 검증합니다.

1. **설치 및 기본 실행**: 업데이트 설치 → 설정 화면 `v1.0.0-rc2` 확인 → 기존 데이터 유지 확인.
2. **작품 저장 및 불러오기**: 3개 이상 레이어·이름/표시 변경 → 상단 저장 아이콘 → `지금 저장` → 앱 완전 종료 후 재실행 → 작품함에서 썸네일·레이어 복원 확인 → `다른 이름으로 저장` 확인.
3. **자동 저장**: 그림 수정 후 4초 대기 및 다른 앱 전환 → 복귀/강제 종료 후 재실행 시 복원 확인 → 펜 입력 지연 여부 확인.
4. **PNG 내보내기**: 저장 패널 → `갤러리로 PNG 내보내기`(흰 배경 / 투명 배경 각각) → 갤럭시 갤러리(`Pictures/Artium`) 및 공유 확인.
5. **SAF ZIP 백업 및 복원**: 설정 → SAF ZIP 백업 → 복원 후 작품함에서 레이어·편집 유지 확인.
6. **S펜 기울기 및 방향**: 연필(HB) 선택 → 상단 벌레 아이콘(`S펜 기울기 진단`, Debug 전용) 활성화 → 수직(0°), 30°, 60° 기울기 값과 선 굵기·타원 방향 변화 확인 → G펜(비지원 브러시) 기존 동작 확인.
7. **정상 기능 회귀 검사**: 빠른/느린 선 끝점(`ACTION_UP`) 누락 없음 확인, 손바닥 올려놓고 S펜 그리기(팜 리젝션) 유지 확인.
8. **타임랩스 및 MP4 녹화**: 상단 영화 아이콘 → `녹화 시작` → 30초~1분 그리기·레이어 추가 → `녹화 종료 및 MP4 갤러리 저장` → `Movies/Artium` 갤러리 재생 및 공유 확인.
9. **종합 안정성**: 자동 저장+녹화 동시 작업, 화면 회전, 백그라운드 전환 후 충돌/ANR 없음 확인.
10. **정식 출시**: 실기기 검증 통과 및 사용자 승인 후 `v1.0.0` 정식 버전 태깅.

## Studio 후속 수정 확인

- Android SDK와 Gradle이 있는 환경에서 `bash gradlew :feature:studio:testDebugUnitTest --tests '*StudioPhase3Test'` 실행 후 전체 Studio 테스트를 확인한다.
- 폰에서 학습 → 스튜디오 → 양손 설정별 PiP 드래그·회전·접기·펼치기·가이드 전송을 확인한다. 갤럭시 탭과 S펜으로 커스텀 펜·지우개 전환, 레이어 불투명도, 더보기 모드 표기와 선택색을 확인한다.

## Undo·Redo 합성본 후속 (ADR-0025 보완)

- 에뮬레이터 또는 기기에서 `./gradlew :core:drawing:connectedDebugAndroidTest`를 실행하고, 래스터와 벡터가 섞인 4K 작품에서 펜 입력·Undo·Redo의 화면 갱신 시간을 잰다.
- 활성 벡터 층 재생은 ADR-0026에서 제거했다. 전체 화면 복사는 ADR-0027에서 바뀐 타일 갱신으로 바꿨다.
- 래스터 층 사본은 ADR-0028에서 미리 만든다. 마스크·클리핑 층이 있는 문서의 타일 합성은 ADR-0036에서 완료했다. 글자 층은 남았다.
- 기기에서 4K 작품의 메모리(ADR-0026의 추가 최대 80 MiB 포함)를 확인한다.

## 유명 드로잉 앱 따라잡기 (소유자 요청 2026-12-24)

1. 그리는 느낌과 브러시: 엔진 완료(ADR-0034). 남은 일은 갤럭시 탭에서 지연과 느낌 확인, 사용자가 고른 그림으로 브러시 모양 만들기, 두 모양을 겹치는 듀얼 브러시.
2. (코드 완료, ADR-0036) 레이어와 보정. 남은 일: 큰 캔버스에서 커브·색조 슬라이더의 기기 반응 측정, 마스크의 채우기·그라데이션, 변형 중 위 레이어와 합성 모드 표시.
3. (코드 완료, ADR-0037) 선화와 만화. 남은 일: 선이 많은 레이어에서 끄는 동안의 실제 모습 표시, 글자를 곡선에 얹기, 벡터 레이어 전체 변형.
4. 편의: 브러시 즐겨찾기와 정리, 빠른 도구.

## 3D 구도 설정기 후속 (ADR-0029)

- 실기기: 관절 끌기, 두 손가락 카메라, 폰 패널 높이, 4K 작품에 넣기, 저장 후 다시 편집을 확인한다.
- 후보: 4K 선명도, 장면 여러 개 보관, 한 번에 되돌리기.


## 배포 안정화 후보 후속 (ADR-0038)
- 새 회귀 테스트와 전체 Android CI, 에뮬레이터 기기 검사 및 release smoke 결과 확인. 실패하면 병합하지 말고 수정 후 재실행.
- 갤럭시 실기기 S펜/작품 파일/4K 다층 성능 측정과 서명·공개 방침·콘텐츠 등급은 출시 차단 조건으로 유지.

## ADR-0039 후속
CI에서 새 회귀 및 기존 전체 테스트 통과 여부 확인 후 병합. 4K/다층 Undo 왕복의 실기기 시간 및 RSS 측정, 임포트 거부 시 기존 작품 유지 확인. 큰 문서 지원은 저장·표시 타일 이관과 기기 측정 후 별도로 확대.

## Ordered single-owner mixed history experiment (ADR-0089)
- Implement ATP4 atomic counterpart+history target, validate actual pair and compare AMB3/AMB4 edit latency before adopting. Add bounded global undo/redo separately. Keep AMB1–3, normal Studio and existing files untouched.

## ATP4/AVH4 pairing (ADR-0090)
- Opt-in AMB4 with actual pair proof and deferred torn-tail repair, no extra intent fsync. Compare real durable brush/vector edits against AMB3, and keep AMB3 default until validated. Global history and layout tracking are subsequent work.

## AMB4 ordered mixed editor (ADR-0091)
- Keep opt-in; verify device CI and add exact durable bounded global history + layout ordering separately before default selection. Continue reducing raster p95 and cold/dense viewport cost; physical S Pen test remains required.

## Further raster commit optimization (ADR-0092)
- Test zero-copy compressed prefix staging and exact faster bounds-only discovery separately; compare dense/seam and single tile with byte-identical journals and bounded allocation. Do not relax validation or durability.

- ADR-0094: main StudioPhase3Test dispatcher race 재실행 및 test-harness repair 검증 후에만 대형 엔진 후속 순차 병합.

- ADR-0103: 선택형 v2 lazy snapshot Android CI 확인, 실제 100K 재개 첫 화면과 전 화면 latency 별도 측정. 미방문 cold 영역 렌더는 다음 병목.

- ADR-0104: same-session localized edit 후 unaffected tile 실제 Android 검증, 장시간 수천만 획 및 미방문 화면과 실제 S펜 별도.

- ADR-0105: 1000만×24점 저장은 실측 200만 DB 기준 약 9.40GB 추정으로 private 기본 8GiB 이상. 정확한 lossless payload와 기기별 저장 예산 연구 우선; normal Studio cap 유지.

- ADR-0106: 별도 신규 ordered bound AMB5 vector compact app-id, 기존 AMB4/source 자동 변경 금지; ordered receipt preflight 및 undo/redo/reopen 정확성, history budget 비교 후 채택. 1000만 실제 24pt 및 물리 pen 10ms 별도.
- Compact 1000만 실측: tools/raster/DiskVectorCompactScaleProbe.kt, count=10000000, artium.compact.dbGiB=8, samples=4; 충분한 workspace test volume(java.io.tmpdir)만 사용, quota/free-space guard 유지. 결과 COUNT/quick_check/pixel exact/host RSS와 실제 S펜 구분.
