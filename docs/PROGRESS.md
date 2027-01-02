# Artium 개발 진행 현황 (`PROGRESS.md`)

## 2027-01-02 ADR-0122 paired summary review repair

#111 review reproduced an obsolete unscoped startup parser after adding rapid navigation. Numbered launch blocks only, fourth rapid launch excluded; seven host unittest checks and actual 164865077105 result replay exact startup [3651,2438,2755] ms, excluded 2908 ms. Original script/Monkey/frame gate unchanged. Full CI and review revalidation pending.

## 2027-01-02 개발용 통합 결정 및 ADR-0125 검증

#111 후보 3759119a9fe2723ea48ce383e0b0e0eeaed17173의 PR Android (53210743283), Device (53210743277), Release (53210743263), UI screenshots (53210743286), push Android (53210736587) 모두 성공. 실제 태블릿 에뮬레이터 Home 3회, 자료실 신규 24회 스크롤/12회 상세, cold rapid 14개 카드, 강좌 목록/크로키 미리보기/모작 참조 확인. 기존 12K Monkey 추가 통과로 두 번째 ANR 이후 누적 144K 입력 무재발. ANR 원인 및 실기기 S Pen p95 10ms 미검증. 2027-01-02 소유자가 잔여 위험 기록 및 엄격한 검증 후 개발용 main 순차 병합 승인. 정식 배포 승인 아님. ADR-0118의 기존 병합 보류는 이 조건부 결정으로 갱신하되 ANR 원인 미확정 상태는 유지. 이후 head마다 CI/리뷰, main 병합 후 CI 확인, 신규 실패는 중단·진단.

## 2027-01-02 ADR-0125 검증 결과

Android/Device/Release/UI/push Android CI 5개 성공. 실제 course list, croquis preview, copy reference, rapid 14 cards, 3×70 visible 및 24 scroll/12 detail 확인. Tablet Monkey 총 144K 재발 없음. ANR 원인 및 실제 S Pen 미확정; 후속 엔진 stage는 별도 CI/review 필요.

## 2027-01-02 ADR-0125 강좌/비시간제 연습

ADR-0124 Android CI 5개 및 actual rapid cold 자료실 진입 14 cards, 3 Home/24 scroll/12 detail 성공, 원래 tablet 12K 추가 통과(ANR 이후 132K). CourseCatalog stream/IO와 Practice catalog/untimed preview/copy bitmap 후보, 실제 398 complete records/20 track filters exact, 8×24 concurrent read1/caller0. Native/타겟 UI 검증 대기. Croquis active timed 렌더/타이머 불변.

## 2027-01-02 ADR-0124 빠른 자료실/레슨 참고

ADR-0123 CI 5개 성공, 실제 Home cover 3회/24 scroll/12 detail 및 12K tablet Monkey(ANR 이후 120K). Cold TotalTime 2980/2209/2247ms, 별도 runner 비교임. 자료실 cold manifest 완료 후 Hilt VM 생성 및 레슨 reference image background 후보, 실제 Compose/빠른 cold navigation 검증 추가. CI 대기.

## 2027-01-02 ADR-0123 홈 참고 이미지

ADR-0122 cleanup CI 5개 성공, tablet cold 6054/2906/2916ms, 추가 Monkey 12K 성공(ANR 이후 108K). manifest stream/IO, 홈/레슨 thumbnail cold decode 분리 후보. 실제 384개 manifest exact, 8×24 동시 cold 요청 read1/caller0, 24 actual JPEG pairs exact(host). Android CI 및 실제 warmup cover 검증 대기.

## 2027-01-02 ADR-0122 동일 runner 비교

동일 API36 tablet emulator exact APK A-B-B-A 4 arms 12 cold/96 scroll/48 detail 모두 성공 (run 53181588559 job 164688250796). A→B 6-cycle grid 경과 중앙값 81.795→76.72s, startup 1990.5→1739.5ms, frame p95 중앙값 250→250ms. 순서 효과/runner 부하 존재, 뚜렷한 frame 개선 미확인. UI thread 이미지 decode 제거와 exact parity 기준 후보 유지. 기존 CI 5개 성공, tablet Monkey 추가 12K(ANR 이후 96K 성공, 원인 미확정). 임시 paired CI job 제거, 기존 workflow 정확 복원; 재검증 대기.

## 2027-01-02 ADR-0121 레퍼런스 보드

보드 전체 eager child를 개별 lazy item으로 변경한 독립 후보. 큰 보드 2,000개+두 번째 보드 스크롤/액션 Compose 회귀 추가, CI 5개 성공(uncached :app:testDebugUnitTest, :feature:library:testDebugUnitTest 실행; 개별 XML 미확인). ADR-0119 실제 CI 5개 성공, cold TotalTime 3299/2304/1548ms (이전 3671/2112/2377ms, 별도 러너), ANR 미재현/원인 미확정.

## 2027-01-02 ADR-0120 자료실 decode 후보

실제 70 JPG host parity, caller asset opens 70→0, 동시 decode 최대2, 동일30요청1회 open; 384개 catalog index 조회 818–903→17.6–32.0ms. Android/Compose 실검증 대기. 진단 baseline 신규24 scroll/12 detail 모두 통과, p95 200–300ms. 기존 ANR hold.

## 2027-01-01 ADR-0119 커리큘럼 cold load

18.92MB JSON 파싱을 스트림 및 IO로 이동하는 후보. 실제 파일 host 6회 전체 구조 동등성, 누적 할당 약60% 감소; background API 4회 모든 asset caller 밖, cache identity 유지. Android UI·CI 비교 대기, ANR 원인 미확정/병합 보류.

## 2027-01-01 ADR-0118 자료실 고정 UI 1차

기존 tablet Monkey 세 번째 12,000회 통과. 고정 UI 새 그림 스크롤 검증 실패; ANR/FATAL 없음. 실제 scrollable bounds와 단계별 신규 이미지·실패 로그 보강, 실제 재실행 대기.

## 2027-01-01 ADR-0118 자료실 고정 UI 진단

동일 진단 head tablet Monkey 2회 24,000회 성공, 원인 미확정. 별도 release tablet grid/detail/DPAD 시나리오와 gfxinfo 및 실패 앱 스택 수집 추가; 실제 실행 대기. 기존 검사 불변.

## 2027-01-01 ADR-0118 태블릿 ANR 진단

#111 릴리스 태블릿 첫 seed에서 앱 응답 지연 재발. 원인 미확정, 병합 중단. 실패 이후에만 앱 전용 스택/역난독화/상태 기록을 저장하도록 테스트 보강. 모의 ADB 검증 통과, 실제 수집 대기.

## 2027-01-01 ADR-0100 v3 통합

private RNG 생략과 v3 결 타일을 통합하고 기존 연필·질감/지우개 경로를 보존. v1–3 canonical 및 래스터 픽셀 동등성 회귀 추가. 통합 검증 대기.

## 2027-01-01 ADR-0095와 브러시 v3 통합

기존 v1/v2 렌더링을 보존하고 v3 결 타일도 bounds-only에서 생성·그리지 않도록 통합. 래스터 v1–3 journal/reopen, 연필·질감 bounds-only/alpha-lock, v3 벡터 canonical crop/Undo/Redo/reopen 회귀 테스트 추가. 통합 검증 대기.

## 2026-12-31 연필·질감 브러시 결을 미리 만든 타일로 찍기 (ADR-0117)

브러시 버전 3: 연필은 필압 32단계 종이 결 알파 타일(255px 주기, 문서 고정), 질감은 점 무늬 타일로 스탬프마다 타원 한 번(질감은 최대 두 번)만 그림. 버전 1·2 획과 지우개는 그대로. GrainTilesTest(결정성, 분할 동일, 버전 2 대비 잉크 ±35%/±40%, 필압 반응, 지우개 동일) 추가, 전후 비교 PNG와 host 렌더 시간 출력. 실기기 미측정, Android CI 대기.

## 2026-12-31 Studio 바·팔레트 재구성 줄이기 (ADR-0116)

상단 바·팔레트·하단 패널이 획마다 바뀌는 값(레이어 비트맵, 실행 취소 깊이, 명령 수, revision)을 뺀 캔버스 상태만 읽도록 변경. 레이어 목록·썸네일·타임랩스 단계 수는 각자 컨트롤러를 읽음. `feature/studio`의 collectAsState 14곳을 collectAsStateWithLifecycle로 교체. CanvasChromeStateTest(획 5번에 전체 상태 리더 5회, chrome 리더 0회 재구성) 추가. 실기기 프레임 시간 미측정, Android CI 대기.

## 2026-12-31 Studio 캔버스 미리보기 최적화 (ADR-0115)

지우개·문지르기류 경로 미리보기를 새 점만 이어 붙이는 방식으로 변경(뷰포트·가이드·원근 방향 변경 시 전체 재구성), 변형 미리보기 Paint/Matrix 재사용, 펜 뗄 때 리스트 1회 생성. Host JVM GuidedStrokeLineTest(이전 전체 재구성과 float 단위 동일) PASS, snap 리팩터 무작위 3,000건 동일. 실기기 미측정, Android CI 대기.

## 2026-12-29 대형 캔버스 53단계 (ADR-0088)

ATP3/AMB3 검증된 prefix SHA+ARI1 sidecar, live/inactive ref/metadata/history/receipt 복원, 실제 tail 검증. Native78 distinct + direct AndroidTest compile, actual 10K/100K durable tx (256 active tile) exact reopen pairs. 100K 16.61→0.187초, 10K 1.69→0.020초; tail256 17.88→0.254초. Cache corrupt/mismatch full fallback, source 검증 유지. Android CI 대기.

## 2026-12-29 대형 캔버스 52단계 (ADR-0087)

Packed ARGB alpha 검증, zero/opaque만 skip, partial 검증/CRC 보존. Native73, final journal12/direct AndroidTest compile PASS. 10K actual history 6 reopen pairs exact: p50 2.78→1.96/2.46→2.01s, max3.01→2.00/3.50→2.02s. Android CI 대기.

## 2026-12-29 대형 캔버스 51단계 (ADR-0086)

래스터 recovery/cold read 256KiB raw+Inflater 재사용, 모든 과거 record CRC/alpha 검증 유지, cache IntArray detached. Native72, AndroidTest direct compile PASS. Actual 1,800/10,000/100,000 fsync raster tx, 256 active tiles, exact reopen. 100K 두 쌍 caller alloc 52.94→0.479GB(-99.1%), reopen 29.47~29.80→25.12~25.51s; linear replay 여전히 병목. Android CI 대기.

## 2026-12-29 대형 캔버스 50단계 (ADR-0085)

작은 래스터 brush Java previous/after/transfer arrays 재사용 (4 tiles, 3MiB 유지, 더 큰 작업 transient). Targeted native71 PASS, 480 actual brush pairs journal bytes 및 reopen exact; caller allocation 570→297MB/240 (-47.8%), p95 9.75→9.31 /11.20→9.19ms. AMB3 repeat p95 raster 10.44~10.97ms, vector 6.78~7.44ms, 별도 실험. Direct AndroidTest compile PASS; Android CI 대기.

## 2026-12-29 대형 캔버스 49단계 (ADR-0084)

AMB3 신규 private pair, 하나의 store intent fsync→해당 store mutation receipt, 재실행 후 이전/커밋 판정, 추가 완료 fsync 없음. Native70 PASS, 480 실제 raster/vector 혼합 pairs exact, 각각 19,304 bytes action log. Raster p95 8.53~9.40→12.11~14.34ms, vector 4.11~5.17→5.93~6.33ms로 안정성 비용 발생. Android CI 대기, 글로벌 undo는 미완.

## 2026-12-29 대형 캔버스 48단계 (ADR-0083)

공유 native output byte scratch 재사용, bitmap detached, output IntArray 유지(재사용 실험은 hotspot 회귀로 폐기). Native65, 48 viewport paired exact/101352 distinct records. 24회 host allocation 898→882MB, near p50 254→242/217→213ms; p95 한 번 회귀, 한 번 개선. Android CI 대기.

## 2026-12-29 대형 캔버스 47단계 (ADR-0082)

고정 래스터 encode scratch 재사용, zlib reset+close, compressed prefix detached. Native64, 480 brush pairs exact journal/reopen. Caller-thread allocation 726→560MB/240획(-22.9%), p95 16.67→11.56 /13.71→10.57ms (두 번째 p50 소폭 회귀, 물리 지연 아님). Android CI 대기.

## 2026-12-29 대형 캔버스 46단계 (ADR-0081)

작은 래스터 압축 transaction은 최대 1 MiB 메모리 staging, 큰 payload만 기존 temp file. 완전 journal bytes 동일 + 실패 rollback/undo/redo/reopen exact. Native63 PASS, 480 actual brush edit pair, p50 3.43→3.18 / 4.13→3.80ms, p95 10.06→9.16 / 15.18→14.17ms. Android CI 대기.

## 2026-12-29 대형 캔버스 45단계 (ADR-0080)

ATP3의 durable op sequence/UUID를 CRC-covered header에 기록, 동일 edit footer/fsync로 복원. AMB2의 양쪽 bound mode preflight, ATP2/AVH2 기존 유지. Native62 PASS, ATP2/ATP3 480 paired actual fsync edit exact; p50 약0.80~0.82→0.82~0.85ms. #89 실제 rapid touch 4획 저장·이동·재열기 픽셀 일치, #90 AVH3 Android 검증 통과. ATP3 Android CI 대기.

## 2026-12-29 대형 캔버스 44단계 (ADR-0079)

혼합 작업 내역 복구 준비: 신규 bound AVH3 벡터 커밋에 durable UUID/sequence 같은 SQL transaction 기록. AVH2는 기존 유지, 잘못된 신규 receipt read-only 차단. Native60 PASS + 실제 240쌍×2 record exact, append p95 3.87~4.21ms(AVH2 2.70~3.54ms). Android CI 대기.

## 2026-12-29 대형 캔버스 43단계 (ADR-0078)

혼합 debug Lab 연속 입력: 최대 8획/32,768점 bounded queue, 개별 순차 durable 저장, 중간 render 취소/최종 frame, 대기 preview. Native59 PASS/Activity 컴파일, 실제 빠른 연속 터치 CI 추가 대기. #84/#85 실제 채색·선화·이동·재실행 SHA 동일 검증 완료.

## 2026-12-29 대형 캔버스 42단계 (ADR-0077)

공유 work surface 전체 clear 대신 직전 보수 brush damage 사각형만 clear. 24회 clear 50.53억→1,914만 픽셀(-99.62%), 48/48 exact/native58 PASS. Hotspot cold median 265~283→217~239ms, 전체 p95 382~419→353~375ms. Android CI 대기.

## 2026-12-29 대형 캔버스 41단계 (ADR-0076)

보수적 실제 그려진 영역만 native 전달(unknown/seed/넓은 영역 full fallback). 24회 3.38GB→0.20GB, 기존 apron 대비 약99.1% 절감, 48/48 픽셀 동일/native57 PASS. Hotspot cold median 약307→252~254ms, 전체 p95 424~439→367~409ms. Android CI 대기.

## 2026-12-29 대형 캔버스 40단계 (ADR-0075)

벡터 타일 전체 apron native 복사 대신 정수 SRC crop. 실제 24회 native read 22.36GB→3.38GB(84.9% 절감), 48/48 exact, native56 PASS. Hotspot cold median 315~340→277~316ms, 전체 p95 일부 회귀/변동. Android device 검증 대기.

## 2026-12-29 대형 캔버스 39단계 (ADR-0074)

최초 화면 다수의 벡터 레이어 SQL payload 묶음 처리: 실제 10만 1,352획, 4,096명세 48/48 동일 픽셀. Near cold median 503~511→325~336ms, overall p95 745~845→457~636ms. Far tail/overall median 일부 회귀, 실제 S Pen 미측정. Native55 PASS, Android CI pending.

## 2026-12-29 대형 캔버스 38단계 (ADR-0073)

40K bound mixed debug-only Lab 연결: 실제 래스터 채색·벡터 선화, 캐시 재사용, 512² 이동·재열기. Native 54 테스트 PASS, debug Activity 독립 컴파일. 실제 Android 터치/픽셀/재시작 smoke 및 release manifest 차단 CI 추가(미실행). 일반 Studio/기존 한도 유지.

## 선화와 만화 (ADR-0037)

유명 드로잉 앱과의 격차를 줄이는 3단계. 벡터 선을 골라 휘기, 굵기, 옮기기, 자르기, 잇기, 매끈하게, 색·브러시 바꾸기를 할 수 있다. 글자와 말풍선 6종은 넣은 뒤에도 내용, 글꼴, 세로쓰기, 외곽선, 꼬리를 고칠 수 있다. 한글 글꼴 5종을 앱에 넣었고 사용자의 글꼴 파일도 쓴다. 망점, 선, 격자, 모래, 집중선, 속도선 톤과 컷 나누기를 추가했다. 웹툰 탭의 컷과 말풍선도 고칠 수 있는 레이어로 들어간다. JVM 테스트와 lintDebug 통과. 기기 확인 대기.

## 레이어와 보정 (ADR-0036)

유명 드로잉 앱과의 격차를 줄이는 2단계. 레이어 마스크를 만들고 브러시로 칠한다. 합성 모드는 5종에서 17종으로 늘었다. 색조·채도, 레벨, 커브 등 9종을 보정 레이어로 얹거나 레이어의 그림에 바로 적용한다. 사각형·타원·자동 선택과 더하기·빼기·반전, 자유·원근 변형, 메시 변형을 추가했다. 마스크·클리핑·보정 레이어가 있어도 바뀐 타일만 다시 합성한다. JVM 테스트와 lintDebug 통과. 기기 확인 대기.

## 새 브러시 엔진과 외부 3D 파일 (ADR-0034, ADR-0035)

목표: 유명 드로잉 앱과의 격차를 줄이는 1단계(그리는 느낌과 브러시). 획 단위 불투명도, 모양 12종, 표면 질감 4종, 흩뿌리기·흔들림, 색 섞기, 물 고임을 지원하는 엔진을 추가하고 브러시를 21종에서 42종으로 늘렸다. 문지르기와 유화도 그리는 동안 보인다. 펜 입력을 화면 주기까지 기다리지 않고 받으며, 펜 앞서 그리기를 선택할 수 있다. 3D 구도 설정기에서 GLB, VRM, OBJ, STL 파일을 불러온다. JVM 테스트와 lintDebug 통과. 펜 지연과 기기 속도는 미측정.

## 3D 인물 긴 머리 휘기 (ADR-0033)

긴 머리, 포니테일, 양갈래와 옆머리가 고개를 기울이면 아래로 늘어지고 어깨와 등, 옷 위에 얹힌다. JVM 테스트와 lintDebug 통과. 기기 확인 대기.

## 3D 인물 옷 (ADR-0032)

윗옷 6종, 아래옷 6종, 겉옷 2종, 다리 4종, 신발 3종과 색 13가지, 옷차림 프리셋 9종을 추가했다. 옷은 자세와 체형을 따라가고 장면과 함께 저장된다. JVM 테스트와 lintDebug 통과. 기기 확인 대기.

## 3D 인물 표정 (ADR-0031)

표정 12종과 눈·시선·눈썹·입 슬라이더를 추가했다. 표정은 장면과 함께 저장된다. JVM 테스트와 lintDebug 통과. 기기 확인 대기.

## 3D 인물 모델 교체 (ADR-0030)

여성형·남성형 몸, 머리 모양 6종, 눈·입·얼굴 기준선, 자연스러운 자세 17종을 새로 만들었다. 연습 화면의 마네킹도 새 남성형 몸을 쓴다. JVM 테스트와 lintDebug 통과. 기기 확인 대기.

## Studio 3D 구도 설정기 (ADR-0029)

캔버스 위에서 인물 4명과 소품을 배치하고, 관절을 끌어 자세를 잡고, 앵글·화면 크기·원근감·체형을 바꿔 레이어로 넣는다. 작품에 장면을 저장해 다시 고칠 수 있다. JVM 테스트 322개와 lintDebug 통과. 기기 확인 대기.

## 래스터 층 사본 미리 만들기 (ADR-0028)

활성 래스터 층의 사본을 획 사이에 백그라운드에서 만든다. 4K 래스터 8층에서 획 확정 p50 47.5→10.0ms, Undo 41.8→4.2ms(JVM, 동작 사이 120ms). 메모리는 4K에서 64 MiB 더 쓴다. JVM 테스트 302개와 lintDebug 통과. RC 유지.

## 획 끝 끊김 수정

Studio 캔버스가 펜을 뗀 좌표를 획·올가미·도형 끝점에 넣는다. 뗄 때 필압이 0이면 직전 필압을 쓴다. 실제 화면 구성요소에 MotionEvent를 보내는 StudioCanvasInputTest를 추가했다(수정 전 5개 중 4개 실패). JVM 테스트 300개와 lintDebug 통과. S펜 실기기 확인은 남아 있다.

## 화면 이미지 타일 갱신 (ADR-0027)

Studio 화면이 비트맵 하나를 유지하고 바뀐 타일만 다시 합성한다. 4K 64층 10만 획에서 펜 시작 p50 36→1ms, 획 확정 54→6ms, Undo 49→1ms, 래스터 8층 획 확정 145→27ms(JVM). JVM 테스트 295개와 lintDebug 통과. RC 유지.

## 활성 벡터 층 재렌더 제거 (ADR-0026)

그리는 중인 벡터 층을 타일 버전으로 보관해 펜 시작·확정·Undo·Redo에서 전체 재생을 없앴다. 4K 20층 10만 획에서 펜 시작 p50 313→42ms, 확정 후 합성 237→62ms(JVM). 캐시 보유량은 4K에서 최대 144 MiB로 늘었다. JVM 테스트 292개와 lintDebug 통과. RC 유지.

## Undo·Redo 뒤 하위 합성본 유지 (ADR-0025 보완)

래스터 층이 섞인 문서에서 Undo·Redo 뒤 하위 벡터 층을 모두 다시 그리던 문제를 고쳤다. 4K 64층 10만 획에서 Undo 뒤 합성 p50 5188→124ms(JVM). Gradle JVM 테스트 289개와 lintDebug 통과. 기기 테스트는 APK 빌드만 했다. RC 유지.

## 펜 시작 하위 합성본 (ADR-0025)

하위 벡터 층이 캐시 한도를 넘을 때 Studio 화면과 펜 시작에서 하위 합성본을 공유한다. 독립 JVM 123개 통과. RC 및 크기 제한 유지.

## 분산 벡터 측정 준비

52319c9 기준 tools/raster/DistributedVectorProbe.kt와 실행 문서를 추가했다. 벤치마크 중단으로 결과는 미확정이며 제품 코드는 그대로다.

## 벡터 합성 타일 (ADR-0024)

7464d4d 기반으로 희소 벡터 층의 합성 결과를 타일로 보관한다. 4K 1만 짧은 획에서 20층과 64층의 합성 p50은 각각 59.2ms, 67.8ms였다. 독립 JVM 검사 121개 통과. RC와 크기 제한 유지.

## 혼합 문서 재검증 (ADR-0023)

혼합 20층에서 버전별 Undo·Redo 각 1,200회 측정. 최초 11배 차이는 재현되지 않았으나 Undo 평균 2.725→3.203ms를 추적한다. 독립 JVM 검사 119개 통과. RC 유지.

## 획 확정 시간 (ADR-0022)

f1dc494 기반 로컬 변경으로 래스터 획을 확정할 때 자국이 닿을 수 있는 타일만 Undo 기록용으로 비교한다. 독립 JVM 검사 118개 통과. 전폭 획 확정 평균은 4K 192.1→120.9ms, A4 121.2→80.5ms였다. RC와 문서 제한 유지.

## 4단계 Android 검증

519×513 두 레이어에서 Studio가 사용하는 펜·지우개 미리보기 경로와 확정, undo/redo, 저장·재열기 픽셀을 비교하는 기기 검사를 추가했다. 실제 터치 주입과 S펜 하드웨어 검증은 별도다.

## 대형 문서 4단계 (local/visible-tiles, ADR-0021)

- main 516359a 기준 9d19485에서 Studio 펜 입력 중 하위 래스터 합성에 최대 16개 타일을 사용하고 별도 오버레이 할당을 지연했다. 원본 저장소와 전체 화면 합성은 유지한다.
- 최초 지우개 픽셀 차이 1을 확인해 직접 그리기 변경을 제외했다. 기존 검증 기준 그대로 별도 JVM JUnitCore에서 드로잉 테스트와 CanvasSizeValidatorTest 116개 통과. 로컬 SDK와 adb가 없어 정식 빌드와 기기 검사는 미실행이다. RC 상태와 사용자 크기 제한은 유지한다.

## 대형 문서 3단계 (local/sparse-raster, ADR-0020)

- ea8949d에서 제품 벡터 목록과 지우개 후보 검사, 벡터 캐시 보유량을 개선했다. 기존 형식과 화면 크기 한도는 유지했다. 별도 JVM JUnitCore 113개 통과, 260획 구버전 파일 왕복 확인.
- tools/raster의 실제 컨트롤러 1만 획 비교 및 내부 20·64층 10,240획 혼합 실험을 실행했다. 8K·16K·40K의 24개 제한된 화면에서 전체 획 참조와 픽셀이 일치했다. Android 정식 빌드와 S펜 기기 검증은 미실행이다.

## 대형 문서 2단계 (local/sparse-raster, ADR-0019)

- f542329에서 실제 .artium 파일의 선삭제 제거와 실패 보존, 031f6b6에서 제품 실행 취소의 타일별 비교·패치, 76105d4에서 내부 단일 레이어 부분 읽기와 체크포인트 왕복 및 측정 도구를 추가했다.
- 별도 JVM에서 Kotlin 2.1.21로 컴파일 후 JUnitCore로 core/drawing의 전체 test 클래스와 CanvasSizeValidatorTest 109개 통과. Robolectric API 35 네이티브 그래픽 포함. Android SDK가 없어 정식 빌드와 기기 테스트 미실행. UI와 파일 읽기 형식은 유지하고 RC 상태를 계속한다.

## 대형 문서 1단계 (local/sparse-raster, ADR-0018)

- main 237f4ee 기반. d64ed6c에서 공유 TileKey, 메모리 제한 희소 래스터, 경계 자국, 변경 타일 undo/redo, 신규 크기 거부 회귀 테스트 구현. UI와 기존 파일 경로는 유지했다.
- Linux OpenJDK 21.0.13, Kotlin 2.1.21 K2JVMCompiler로 SparseRaster.kt, LayerModels.kt, CanvasSizePresets.kt 및 두 테스트를 JVM 17 대상으로 직접 컴파일했다. `java -Xmx32m -cp "$CP" org.junit.runner.JUnitCore com.pashkite.artium.core.drawing.layer.SparseRasterTest com.pashkite.artium.feature.studio.CanvasSizeValidatorTest` (CP는 컴파일 결과와 Kotlin stdlib, serialization-core, JUnit 4.13.2, Hamcrest, Truth, Guava) 10/10 통과. 별도 희소 메모리 실측은 ADR-0018에 기록했다.
- `bash gradlew :core:drawing:testDebugUnitTest :feature:studio:testDebugUnitTest` 실행 시 SDK location not found로 태스크 시작 전 실패. adb와 연결 기기 없음. Android UI·실기기·전체 빌드 검증 미실행. RC 상태 유지.

- **최종 갱신**: 2026-11-29 (`1.0.0-rc2` 실기기 피드백 기반 결함 수정 및 안정화 완료)
- **현재 버전**: `1.0.0-rc2` (`versionCode = 2`)
- **작업 브랜치**: `fix/1.0.0-rc2-device-validation`
- **정식 출시 준비 상태**: RC2 코드 수정·자동화 테스트·APK 빌드 완료, **갤럭시 탭 + S펜 실기기 재검증 대기** (`v1.0.0` 태그 미생성)

## 1.0.0-rc 실기기 테스트 결과 및 RC2 수정 내역
- **정상 확인(보호 대상)**: 펜을 뗄 때 선 끝점 입력(`ACTION_UP`) 정상, 팜 리젝션 정상 → 기존 로직 변경 없이 회귀 테스트 확보.
- **[문제 1 해결] 작품 저장·불러오기·자동 저장·PNG 내보내기·SAF 연동**:
  - `DrawingEngineController`에 `loadDocument()`, `resetNewDocument()`, `renameProject()`, `exportThumbnail()`, 투명 배경 지원 `renderComposite()`, 스냅샷 기반 스레드 안전 `saveAtomic()` 구현.
  - `StudioViewModel`에 앱 전용 `filesDir/artworks/<id>.artium`(SAF ZIP 백업과 100% 호환) 저장·불러오기·다른 이름으로 저장·이름 변경·삭제 확인·썸네일 생성·3.5초 디바운스 Mutex 자동 저장·`ON_STOP` 백그라운드 플러시·재실행 시 최근 작품 자동 복원 구현.
  - `GalleryMediaStoreExporter` 구현: Android 10+ `MediaStore.Images`(`Pictures/Artium`, `IS_PENDING`, 실패 시 삭제, `content://` 공유/보기) PNG 내보내기.
  - `StudioScreen` 상단 툴바에 **저장/내보내기 패널** 및 작품함 탭(썸네일·수정 시간·열기·이름변경·삭제 확인) 전면 연결.
- **[문제 2 해결] S펜 기울기 및 방향 브러시 표현**:
  - `StylusMotionExtractor`에 `InputDevice.getMotionRange()` 축 지원 판별, `AXIS_TILT`/`AXIS_ORIENTATION` 히스토리컬+현재 포인트 추출, `NaN`/무한대 방어, 캔버스 회전 보정 추가.
  - `BrushTiltDynamics` 및 `StrokeRasterizer` 확장: 기울기 지원 브러시(연필·목탄·마커·붓·수채·유화)에서 기울기에 따른 타원형 측면 자국 확대·방향 회전·농도/질감 변화 구현(G펜/에어브러시/지우개는 기존 동작 유지).
  - `BuildConfig.DEBUG` 전용 S펜 기울기/방향/필압/히스토리 실시간 진단 HUD 추가.
- **[문제 3 해결] 타임랩스 녹화 및 H.264 MP4 갤러리 저장**:
  - `Mp4VideoEncoder`를 기기 호환성이 높은 `COLOR_FormatSurface` + `createInputSurface()` + 16px 정렬 + `BUFFER_FLAG_CODEC_CONFIG` 필터링 + EOS 드레인 방식으로 전면 안정화.
  - `Mp4VideoValidator`(`MediaExtractor` + `MediaMetadataRetriever`)로 비디오 트랙·샘플·재생시간·해상도 검증 후에만 성공 처리.
  - `StudioScreen` 타임랩스 패널에 녹화 시작/일시정지/취소/종료 및 MP4 생성 진행률·`MediaStore.Video`(`Movies/Artium`) 갤러리 저장·재생·공유 버튼 연결.

- **최종 갱신**: 2026-11-28 (M1~M6 전체 코드·300단원/600실습 콘텐츠·통합 연동 완료)
- **2026-12-01 감사**: 코드·콘텐츠 실사 결과 F12/F16/F17/F18/F23을 '부분 구현/미충족'으로 정정 (`docs/KNOWN_ISSUES.md` 3절 G01~G04, CI-Q01). 아래 [x] 중 해당 항목은 '코드 존재'를 뜻하며 명세 충족을 뜻하지 않는다.
- **현재 버전 표기**: `1.0.0-rc` (실기기 S펜·MediaCodec·SAF 검증 완료 전까지 정직한 RC 표기 유지)

## 완료된 마일스톤
### Milestone 1 — 기반, CI, 11모듈 골격 및 핵심 계약 (`main` `94304e6`, CI PASS)
- [x] `.gitignore`, Gradle Wrapper `8.11.1`, GitHub Actions CI, 11개 모듈 골격
- [x] `:core:model` (고정 ID 검증, 이중 `StrokeRecord`, 16종 `DocumentCommand`, 8개 Repository 인터페이스)
- [x] `:core:data` (Room v1 14엔티티, DataStore, Keystore AES-256-GCM, 30일 휴지통, Anti-Zip-Slip/SHA-256/롤백 지원 SAF ZIP 백업·복원)
- [x] `:app` 5탭 Material 3 적응형 셸 및 단위 테스트

### Milestone 2 — 전문 드로잉 엔진, 스튜디오, 타임랩스, 웹툰·애니메이션 (`:core:drawing`, `:feature:studio`)
- [x] 스타일러스 파이프라인(`ViewportTransform`, `PressureCurve`, `InputFilterPolicy` S펜전용/팜리젝션, `StrokeStabilizer` 원본 보존)
- [x] 5종 타입 레이어(`RASTER`/`VECTOR`/`REFERENCE`/`TEXT`/`GROUP`), 5종 블렌드 모드, 알파잠금, 클리핑, 마스크, 256px `TileGrid`
- [x] 벡터 선화 제어점 편집 및 교차점 지우개(`WHOLE`/`PARTIAL`/`INTERSECTION`), 1탭 채색 레이어 추가
- [x] 12종 프로 브러시, 수채화/유화/블렌더, 팔레트, 스포이트
- [x] 참조 레이어 스마트 채색(허용치·틈 닫기·확장·올가미 채색), 선택/변형/리퀴파이/메시/HSB·레벨
- [x] 도형 자동 보정(원본 보존), 대칭/원근/격자 가이드, 확장 스케치보드
- [~] ⚠ **부분(G02, 스튜디오 미연결)**: 200단계 Undo/Redo, 원자적 `.artium` 저장, 5+ 복구 체크포인트·수동 고정·복사 복원(B07)
- [x] `.artium` ZIP(Anti-Zip-Slip/SHA-256), PNG/JPEG/WebP, **레이어 PSD 입출력**(2026-12-02: `LayeredPsdCodec`, 레이어 이름·순서·불투명도·표시·혼합·클리핑, psd-tools 교차 검증, 스튜디오 저장 패널 연결. 이전 '기본 PSD'는 병합 한 장만 쓰고 UI 연결이 없었음)
- [x] 편집 로그 타임랩스(T01-T08: 512MB 예산 안전 일시정지, 참고/비공개 제외 프라이버시, 스트리밍 H.264 MP4 720p/1080p/조건부4K, 1.5초 정지, 무워터마크)
- [x] 웹툰(컷/스크린톤/한국어 말풍선/세로 분할 PNG) & 독립 프레임 애니메이션(24+프레임, 1-24fps, 어니언 스킨, PNG/GIF89a/MP4)
- [x] `:feature:studio` UI(UI06/UI17/UI20, 초보자/전문가 즉시 전환, 집중 모드, 왼손 미러) 및 단위 테스트

### Milestone 3 — 300단원 커리큘럼, 600실습, 검증기 및 학습 UI (`:core:content`, `:feature:learning`, `tools/content_validator`)
- [ ] ⚠ **미충족(G01)**: 20트랙 × 15단원 = 300개 정규 한국어 단원 & 600개 고유 실습 과제(`-G`/`-I`), 300개 벡터 획 시연, 1,200개 단계/오답 도해, 1,500개 SHA-256 자산 매니페스트
- [x] `tools/content_validator/validate_curriculum.py` 자동 검증기 (CI 연동)
- [x] `ObjectiveEvaluator` (원본 획 균일 호길이 샘플링, 안티치트, `RUBRIC_ONLY` null 점수) & 선택형 수준 진단
- [x] `MasteryScheduler` (5단계 숙련도, 1/3/7/14일 간격 복습, 스트릭 패널티 없음)
- [x] `:feature:learning` UI01-UI04 (홈 대시보드, 잠금 없는 20트랙 검색 맵, 벡터 시연 플레이어, 3단계 가이드 실습)

### Milestone 4 — 크로키, 모작, 3D 인체 마네킹 및 종이 스케치 (`:feature:practice`)
- [x] 108종 오프라인 착의 크로키 풀 & 15분 단계 수업(`30s×6+60s×4+120s×4`), 단조 시계, 백그라운드 일시정지(참고 이미지 유지)
- [x] 모작(분할/오버레이/트레이싱 분리 기록) & 종이 스케치 4점 원근 보정(B03)
- [x] 52관절(양손 5손가락 마디 리깅 포함 B09) 3D 인체 마네킹, 관절 가동 한계, 20개 프리셋, Blender 제작 메시 + 소프트웨어 입체 렌더(ADR-0011), 포즈 저장·불러오기, PNG 출력 — 2026-12-03, 실기기 확인 대기
- [~] **코드 구현, 실기기 확인 대기(G03, 2026-12-04 ADR-0010)**: 52관절(양손 5손가락 마디 리깅 포함 B09) 3D 인체 마네킹, 행렬 관절 계산·관절 가동 한계, 20개 프리셋, 소프트웨어 입체 렌더(조명·바닥 그림자·관절 축), 비례 조절, 자세 저장/불러오기, PNG 갤러리 저장

### Milestone 5 — 외부 자료실, 멀티 레퍼런스 보드, AI/기록, 설정 (`:feature:library`, `:feature:review`, `:feature:settings`)
- [x] 105개 검증된 라이선스 명시 큐레이션 링크, Wikimedia Commons API, SSRF/MIME/용량/라이선스 보안 검증, PureRef형 멀티 레퍼런스 보드(B11)
- [x] 오프라인 자가 점검 루브릭, 선택형 AI(기본 OFF, 10회/일 한도, Keystore, EXIF 제거 다운스케일, 로컬 폴백), 학습 기록(UI15-16)
- [x] 전체 설정 및 SAF ZIP 백업/복원 UI(UI18-19)

### Milestone 6 — 최종 통합, CI 전체 검증 및 릴리스 문서
- [x] `:app` 5탭 + 스튜디오 + 설정 전체 실구현 연동 (임시 화면 제거)
- [x] `REQUIREMENTS_TRACEABILITY.md`, `TEST_REPORT.md`, `CONTENT_SOURCES.md`, `CHANGELOG.md`, `THIRD_PARTY_NOTICES.md` 작성
- [ ] GitHub Actions 최종 통합 PR CI 통과 및 `main` 병합
- [ ] Galaxy S26 Ultra / Galaxy Tab S9 Ultra 실기기 검증 (`docs/KNOWN_ISSUES.md` 참조)

### 2026-12-01 — 감사 및 콘텐츠 품질 게이트
- [x] `validate_curriculum.py`에 품질 게이트 Q1~Q4 추가 (`--structure-only` / `--quality-only`, 종료코드 1=구조, 2=품질)
- [x] `tools/content_validator/test_validate_curriculum.py` 단위 테스트 5개 (로컬 Python 3에서 PASS)
- [x] CI: 구조 검증(차단) + 검증기 단위 테스트(차단) + 품질 게이트(알려진 실패, 경고로 노출)
- [x] 추적표·KNOWN_ISSUES·NEXT_TASK 정정

### 2026-12-01 — PR #4(rc2) 병합 및 저장 안전성 수정 (G02)
- [x] `fix/1.0.0-rc2-device-validation` 병합(문서 충돌은 양쪽 내용 보존)
- [x] 새 작품 생성·작품 열기 전 미저장 편집을 같은 Mutex 안에서 먼저 저장, 실패 시 전환 취소
- [x] 뒤로가기(제스처·툴바 화살표) → 저장 완료 후 이탈(`BackHandler`, `saveBeforeExit`), 저장 쓰기 `NonCancellable`
- [x] 시작 시 자동 복원은 손대지 않은 캔버스에만 적용
- [x] `StudioViewModelTest` 회귀 5건 추가
- [x] CI PASS — GitHub Actions run 46626032572 (`b086bf7`): 구조 검증·검증기 테스트·lintDebug·testDebugUnitTest·assembleDebug 통과, 품질 게이트는 예상대로 FAIL(경고). 로컬은 `dl.google.com` 차단으로 Gradle 빌드 불가

### 2026-12-01 — 커리큘럼 재작성 1단계: F01 선과 도형 (G01)
- [x] `authored_f01.py`: 15단원 고유 이론·이유·복습, 단계 도해 45개 + 오답 도해 15개, G/I 실습 30개(위치·방향·길이·조건을 바꾼 I), 시범 획은 G 목표 궤적
- [x] `generate_curriculum.py`: 트랙별 저작 모듈을 우선 사용(다른 트랙 출력은 바이트 단위 동일 확인)
- [x] 도해 프리미티브 확장(POLYLINE·DOT·ARROW·점선·굵기) 및 왜곡 없는 균일 스케일 렌더러
- [x] 평가기 `geom-eval-1.1.0`: 다중·3차 곡선 경로(+커버리지), 타원 회전, 필압 순서(약-강-약/강-약) 판정
- [x] 테스트: F01 30개 실습을 목표 궤적으로 그렸을 때 85점 이상, 곡선·회전·필압 순서 회귀
- [x] 품질 게이트 트랙별 보고: 완전 고유 트랙 1/20 (F01)
- [x] CI PASS — run 46629237053 (`d4db353`)
- [ ] 발견: 학습 실습 화면에 캔버스 없음(G05 → 아래에서 해소), 진단 점수 하드코딩(G06, 미해결)

### 2026-12-01 — 학습 실습 캔버스 (G05) 및 새 작품 캔버스 크기 선택
- [x] `PracticeCanvas` + `PracticeGuideGeometry`(가이드 3단계 오버레이) + 되돌리기/지우기/다시 하기, 빈 제출 미기록, 실제 경과 시간 기록
- [x] 스튜디오 새 작품: 프리셋 7종(정방형 SNS 1080², 세로 SNS 1080×1350, 가로/세로 FHD, 일러스트 2K, A4 150dpi, 웹툰 800×6400) + 사용자 지정 가로×세로 px(64~8192, 최대 4096²픽셀, 레이어당 메모리 표시, 2048² 초과 시 실기기 미검증 경고)
- [x] 테스트: `PracticeCanvasLogicTest`(가이드 단계·빈 제출·되돌리기·시간), `CanvasSizeValidatorTest`
- [x] CI PASS — run 46630096959 (`ecc14fd`)

### 2026-12-01 — 진단 실측 (G06)
- [x] `LevelDiagnosis.kt`: 진단 10과제 정의, 기술별 결과(측정/자가 점검/미측정), 근거 문장, 총합 점수 없음
- [x] 진단 화면: 과제별 캔버스(핵심 점만 표시), 측정/자가 점검/건너뛰기/전체 건너뛰기, 마지막에 자신감·관심 트랙
- [x] 하드코딩 점수(65/65/60) 제거, 진단은 실습 기록·숙련도에 쓰지 않음
- [x] 테스트: `LevelDiagnosisTest`, `PracticeCanvasLogicTest`(진단 흐름)
- [x] CI PASS — run 46630935580 attempt 2 (`9e75263`, 1차는 Robolectric jar 다운로드 IOException으로 실패 후 재실행 통과)

### 2026-12-01 — 커리큘럼 재작성 2단계: F02 관찰과 형태 (G01)
- [x] `authored_f02.py`: 15단원 고유 이론·도해 60개, 관찰 모델(`reference`) 기반 객관 실습 27개 + 실물 관찰 체크리스트 3개
- [x] 실습 캔버스: 관찰 모델 표시(모든 가이드 단계), 작성자 지정 핵심 점, 기억 과제(첫 획에 모델 숨김), 좌우 반전 보기(보기 전용)
- [x] 루브릭 평가가 과제별 `checklistKo`를 그대로 보여줌(공통 문구 대체)
- [x] 생성기: 과제별 평가 방식·기본 가이드 단계·핵심 점 지정, 루브릭 과제는 체크리스트 필수
- [x] 품질 게이트: 완전 고유 트랙 2/20 (F01, F02)
- [x] CI: `a64212a` push 결과는 아래 리뷰 수정 커밋과 함께 확인

### 2026-12-01 — PR #5 Codex 리뷰 10건 수정
- [x] MP4 인코더 입력: `Surface.lockCanvas` → OpenGL ES 2.0/EGL 렌더(`EglFrameRenderer`), 프레임마다 `eglPresentationTimeANDROID`로 타임스탬프 전달
- [x] 해상도: 요청 크기를 코덱이 지원하면 그대로(1920×1080), 미지원 시에만 정렬 단위로 **올림** + 레터박스. 내보내기 후 실제 해상도가 요청보다 작으면 실패 처리
- [x] 타임랩스 일시정지: 녹화 구간의 편집만 프레임으로 샘플링, 정지 중 편집은 작품에는 남고 영상에서는 재개 시점에 결과만 등장(T01 안내 문구)
- [x] 취소·실패 시에도 임시 MP4 삭제(`finally` + `NonCancellable`, T07)
- [x] 다른 이름으로 저장: 파일 재로드 대신 정체성만 전환(`adoptSavedCopy`) → 저장 중 그린 획·Undo 보존
- [x] 휴지통에 넣은 열린 작품을 저장해도 휴지통 상태 유지
- [x] 열려 있지 않은 작품 이름 변경 시 `.artium` 매니페스트도 갱신(실패 시 DB 미변경)
- [x] 스마트 채우기·제스처 Undo/Redo 등 모든 문서 변경이 자동 저장을 예약(문서 revision 관찰)
- [x] 실습 캔버스: 펜이 닿거나 호버 중일 때만 손가락 입력 거부(한 번 펜을 쓰면 계속 거부되던 문제)
- [x] CI PASS — run 46633960757 (`a7d46a4`)
- [ ] 실기기 MediaCodec 인코딩/재생 검증(에뮬레이터·JVM으로 대체 불가)

### 2026-12-01 — 커리큘럼 재작성 3단계: F03 입체와 공간 (G01)
- [x] `solid3d.py`: 다면체·회전체·튜브 메시, 평행 투영 카메라, 보이는/숨은 모서리·실루엣, 입체 간 가림, 단면·등고선의 보이는 부분
- [x] `authored_f03.py`: 15단원 고유 이론·도해 60개, 정답 선을 3D 입체에서 계산한 객관 실습 29개 + 입체 창작 체크리스트 1개
- [x] 공용 선 단순화(`simplify`)가 닫힌 고리를 한 점으로 무너뜨리던 버그 수정(F01·F02 출력 불변 확인)
- [x] 품질 게이트: 완전 고유 트랙 3/20 (F01, F02, F03)
- [x] CI PASS — `256722c`(Robolectric SDK 고정 제거·캐시) 포함, PR #5 병합(`c72d084`)

### 2026-12-01 — 커리큘럼 재작성 4단계: F04 원근법 (G01)
- [x] `solid3d.PerspectiveCamera`: 핀홀 원근 투영, 방향별 소실점, 시점 기준 보이는 면, 위·아래로 기울인 시점(3점 투시)
- [x] 각기둥 옆면 방향을 다각형 감김 방향으로 결정(계단처럼 오목한 단면도 정확) — F03 쐐기·집·모따기 4항목은 꼭짓점 순서만 바뀌고 형상 동일 확인
- [x] `authored_f04.py`: 15단원 고유 이론·도해, 원근 카메라로 계산한 객관 실습 29개(수평선·1/2/3점 투시·방·분할·반복 간격·원기둥·경사면·계단·경사로·반사·인체 단축·거리 장면) + 장면 창작 체크리스트
- [x] 모든 F04 목표선이 1080 캔버스 안에 있는지 생성 시 확인(테스트로도 고정)
- [x] 품질 게이트: 완전 고유 트랙 4/20 (F01~F04)
- [x] Codex 리뷰 4건 수정(`2b47d37`): F04-07-I 분할 축, F04-13 반사선을 실제 물체로 가림(`solid3d.scene_lines_of`), F04-10-G 채점 대상을 뚜껑만으로, F04-14-I 관절 위치 표시

### 2026-12-01 — 커리큘럼 재작성 5단계: F05 빛과 명암 (G01)
- [x] `light3d.py`: 평행광 방향, 구·원기둥·원뿔·튜브의 명암 경계, 다면체의 그림자 쪽 면, 바닥 투영 그림자(자기 바닥면·다른 물체에 가린 부분 제외), 접촉 그림자 고리, 구의 반사광·하이라이트 영역
- [x] `authored_f05.py`: 15단원 고유 이론·도해, 빛이 정하는 경계선을 객관 평가하는 실습 28개 + 실물 관찰 체크리스트 2개. 명도(칠한 밝기)는 자동 평가하지 않는다고 지시문에 명시
- [x] 긴 그림자가 캔버스를 벗어나지 않도록 단원별 균일 축소·이동(평행 투영이라 기하 관계 보존), 모든 F05 목표선 1080 캔버스 안 확인(테스트로도 고정)
- [x] `f05AuthoredExercises_*` 테스트: 따라 그리기 85점 이상, 다른 빛의 경계를 그리면 점수가 낮아짐
- [x] 품질 게이트: 완전 고유 트랙 5/20 (F01~F05)
- [x] CI PASS(`c1785cf`), PR #6 병합(`d02fbdb`)

### 2026-12-01 — 커리큘럼 재작성 6단계: F06 색채와 디지털 채색 (G01) + 색 평가 (ADR-0002)
- [x] `ColorScience`(HSV 색상·채도, OKLab 지각 명도, 선형 평균, 색차)와 `COLOR_REGIONS` 평가기(`geom-eval-1.2.0`): 영역별 칠한 비율·색 조건, 영역 간 관계(밝기·채도·온도·색상 차)
- [x] 연습 캔버스: 과제별 팔레트·자유 HSV 선택·마커 폭, 획에 색 기록, 채점 폭과 같은 폭으로 그리기, 가이드 단계별 예시 색 표시
- [x] 도해 채우기(`fill`)와 색 시범 획(`color`, `widthPx`) 지원
- [x] `authored_f06.py`: 15단원 고유 이론·색 도해, 색 과제 29개 + 실물 컬러 정물 체크리스트 1개
- [x] 생성기 자기 검증: 예시 답 95점 이상, 영역 겹침 없음, 팔레트 포함 — 실패 시 생성 중단
- [x] 테스트: `ColorRegionEvaluatorTest`, `PracticeCanvasLogicTest` 색 항목, `f06AuthoredColorExercises_*`
- [x] 품질 게이트: 완전 고유 트랙 6/20 (F01~F06)
- [x] CI PASS(`71bf25d`), Codex 리뷰 2건(지시 색 미검사, 짧은 화면에서 캔버스 축소) 수정, PR #7 병합(`d8fe783`)
- [ ] 실기기에서 S펜으로 색 과제 체감 확인

### 2026-12-02 — 커리큘럼 재작성 7단계: F07 구도와 시각 연출 (G01)
- [x] `authored_f07.py`: 15단원 고유 이론·도해. 지시문이 구체적 배치를 정하고 그 배치를 평가 — 배치 그리기(삼분할·대칭 반전·지렛대 균형·크기 비례·리듬·유도선·여백·썸네일·카메라 높이·프레이밍) 18개 LINE_SEGMENTS, 명도·색 설계(초점·층·노탄·색채 위계·그룹 정리) 11개 COLOR_REGIONS, 구도 재구성 체크리스트 1개
- [x] `COLOR_REGIONS` 영역 구멍(`holes`) 지원: 평가기 표본 제외, 가이드 외곽선과 예시 색 채우기(짝홀 채우기), 생성기 겹침 검사·시범 칠하기
- [x] 카메라 높이 장면은 원근 카메라(`solid3d.PerspectiveCamera`)로 계산 후 균일 축소로 캔버스에 맞춤(화면 밖 눈높이선은 생략)
- [x] 테스트: 구멍 처리(`ColorRegionEvaluatorTest`), 구멍 외곽선(`PracticeCanvasLogicTest`), `f07AuthoredCompositionExercises_*`
- [x] 품질 게이트: 완전 고유 트랙 7/20 (F01~F07)
- [x] CI PASS(`28010c1`), Codex 리뷰 4건(썸네일 위치 2건, 달 초점 미평가, 하이앵글 기준점) 수정 + 영역 색을 최빈색으로 측정, PR #8 병합(`136b583`)

### 2026-12-02 — 커리큘럼 재작성 8단계: H01 인체 기초와 동세 (G01)
- [x] `figure2d.py`: 직접 만든 2D 마네킹 — 머리 단위 길이와 절대 각도의 정기구학, 관절 제한 검사(팔꿈치·무릎 150°, 옆모습 무릎 방향, 척추·목 굽힘 한계)로 불가능한 자세를 생성 단계에서 차단, 동세선 3차 곡선 최소제곱 맞춤
- [x] `authored_h01.py`: 15단원 고유 이론·도해, 마네킹 관절에서 계산되는 구성선만 객관 평가 29개(동세선·세 덩어리·골반/어깨 기울기·척추 흐름·등신 눈금·목 밑점 수직선·서기/앉기/걷기/달리기 마네킹·몸통 비틀기 상자·누운 자세 단축·두 인물 동세선), 실제 모델 크로키 체크리스트 1개
- [x] 렌더 점검에서 옆모습 자세 기울기 부호 오류(달리기·밀기·줄다리기·숙이기)를 찾아 수정, 각도 규칙을 코드에 주석으로 고정
- [x] `h01AuthoredFigureExercises_*` 테스트
- [x] 품질 게이트: 완전 고유 트랙 8/20 (F01~F07, H01)
- [x] CI 결과 확인

## 2026-12-03 소유자 자료 표 반영 + A01(일본풍 캐릭터 일러스트) 콘텐츠 작성
- [x] 소유자 표의 공개 라이선스 자료 9점 번들(Commons/Wellcome API로 라이선스 재확인, 눈으로 검토 후 단원 연결) + 재다운로드 2점. 그림 있는 단원 118 → 133
- [x] `anime2d.py`: 애니메이션풍 머리(두개골 원·턱·눈선·눈 상자·눈꺼풀 스타일 4종·눈썹/입 감정 4종·머리 볼륨/앞머리/옆머리), 등신 차트(2·3·5·7등신)
- [x] `authored_a01.py`: 15단원 고유 이론·도해. 선 과제 16개, 색 과제 8개(셀·부드러운 채색·림라이트·70/25/5 배색) 객관 평가, 표정 시트·완성 일러스트 체크리스트 2개
- [x] 렌더 점검에서 겹친 등신 비교, 깃발 모양 옆 가르마, 다리가 엇갈린 구도 자세를 찾아 수정
- [x] 품질 게이트: 완전 고유 트랙 9/20 (F01~F07, H01, A01)
- [x] CI 결과 확인 (run 47021920614 통과)

## 2026-12-03 3D 마네킹 입체화 (G03, ADR-0006)
- [x] `tools/mannequin/build_mannequin.py`: Blender 5.3(`bpy`) 메타볼로 인체 근육 형태를 만들고 리메시·감축. 손가락 마디 캡슐, 뼈 가중치(팔/몸통 영역 분리) → `resources/mannequin/body.bin`
- [x] `MannequinSolidRenderer`: 메시 읽기, 선형 블렌드 스키닝, 깊이 버퍼 래스터, 명암, 바닥 그림자, 윤곽선, 바닥 접지. 비어 있던 OpenGL 렌더러 삭제
- [x] 엄지 기절 위치를 손바닥 아래·앞쪽으로 옮김
- [x] 화면: 회전·이동·확대 제스처, 거리·빛 슬라이더, 그림자 토글, 관절 고르기(손가락 포함)와 X/Y/Z 회전, 내 포즈 저장·불러오기·지우기, 1600px PNG 저장
- [x] 테스트: `MannequinSolidRendererTest` 7개, `MannequinPoseStoreTest` 1개 — CI PASS (run 47069738447, ca539d3)

## 2026-12-03 종이 스케치 촬영·보정 화면 (B03, G12)
- [x] `PaperSketchTools.kt`: 종이 자동 찾기(`PaperCornerDetector`), 종이 비율 유지 출력 크기, 자가 점검 항목 5개, 로컬 저장소(PNG + JSON)
- [x] 종이 스케치 탭:
  - 사진 고르기와 카메라 촬영(FileProvider)
  - 모서리 끌기와 확대경
  - 자동 찾기, 회전, 선 정리
  - 원본 비교와 겹쳐 보기
  - 자가 점검과 메모
  - 앱·사진 앱 저장, 목록·삭제
- [x] 테스트: `PaperSketchToolsTest` 5개(종이 찾기 2개·출력 비율·모서리 이동 4개는 로컬 JVM 통과, 저장소 1개 포함 CI PASS run 47071851836)

## 2026-12-03 타임랩스 일시정지 구간 저장·기본값 설정 (G09 일부)
- [x] `TimelapseGapLog`: 녹화되지 않은 편집 번호를 범위로 저장(`<id>.timelapse-gaps.txt`). 깨진 마지막 줄은 건너뜀. 저장 실패는 작품 저장을 막지 않음
- [x] 작품 저장 시 기록, 열 때 반영. 영구 삭제 시 함께 삭제
- [x] 설정: 새 자유 그림·웹툰 타임랩스 자동 녹화 스위치 → 새 작품 생성 시 반영
- [x] 테스트: `TimelapseGapLogTest` 3개, `StudioViewModelTest` 2개(다시 열어도 일시정지 구간 제외, 기본값 끔) — CI PASS (run 47071851836, 9653caf)

## 2026-12-06 닷츠 자료 반영 (명세 §87, §65, G11·G16)
- [x] 닷츠 후보 670개를 원본에서 재확인(`import_dots_20261206.py`, 기록 `external_candidates_dots_20261206.json`)
- [x] 외부 강좌 398개 → `courses/courses.json`, 자료실 "외부 강좌" 탭(과정·무료만·검색 필터, 원본 열기)
- [x] 공개 라이선스 이미지 213장(`DOT-###`) 번들, 과정(`trackIds`) 연결, 크로키 85장. 눈으로 검토해 18장 제외
- [x] 검증기: 강좌 링크 검사(https·확인일·확인 방법·무료/유료·로그인·과정 코드·100개 이상) — 로컬 PASS
- [x] 테스트: `CourseCatalogTest` 3개, `CourseFilterTest` 1개 (CI 대기)
- [ ] F01~F07·H01 강좌, 미확인 칸, Proko·John Muir Laws·NGA 재확인 (G16)

## 2026-12-06 실기기 의견 반영: 펜 미리보기·연필·타임랩스 배속
- [x] 펜을 누르는 동안의 선과 뗀 뒤의 선 맞춤
  - 거리 기준 자국 간격
  - 미리보기 ID 공유
  - 레이어 불투명도·합성 방식 적용
  - ADR-0012
- [x] 연필: 캔버스에 고정된 종이 결 + 필압 문턱값. 예전에 그린 획(brushVersion 1)은 예전 방식 유지
- [x] 타임랩스 저장 시 배속 선택
  - 자동 15초 / 10·30·60·120·300배속
  - 그린 시간은 쉬는 시간을 10초로 잘라 계산
- [x] 테스트: `PenLiftConsistencyTest` 6개, `TimelapseSpeedTest` 2개 (CI 대기)
- [ ] 실기기 S펜 느낌 확인 (소유자)

## 2026-12-16 펜을 떼도 선이 바뀌지 않게 (다른 앱 조사 반영, ADR-0013)
- [x] 조사: ibisPaint·Clip Studio·MediBang·Krita·Android 저지연 그리기 — 보정은 그리는 동안, 보인 그림 = 저장 그림
- [x] 실시간 보정: 그리는 동안 다듬은 점을 그대로 저장. 펜을 떼면 끝을 펜 위치까지 이어 그림(선 마무리)
- [x] 그리는 중인 선을 실제 레이어 안에서 보여 주기
  - 위 레이어에 가려짐
  - 불투명도·합성 방식·투명 픽셀 잠금·마스크·클리핑 반영
  - 지우개도 실제로 지워지는 모습
- [x] 대칭 복사본도 그리는 동안 보임
- [x] '나중에 보정' 스위치(기본 꺼짐, 설정에 저장) — 브러시 패널의 손떨림 보정 아래
- [x] 테스트: `WysiwygStrokeTest` 10개 (CI 대기)
- [ ] 실기기 S펜으로 펜 뗄 때 변화 없음·큰 캔버스 첫 자국 지연 확인 (소유자)

## 2026-12-16 배포 준비 (ADR-0014, `docs/RELEASE.md`)
- [x] 배포용 빌드: R8, 서명 키는 CI 비밀값으로만, 1.0.0-rc3(코드 3)
- [x] 개인 학습용 자료가 들어간 배포 빌드 차단
- [x] 실행 검사: 에뮬레이터 설치·실행 + monkey 4000회
- [x] 충돌 기록(기기 안), 다음 실행 때 안내
- [x] 앱 정보: 개인정보 처리방침·오픈소스 라이선스·그림 출처
- [x] 연결 안 된 AI 첨삭 숨김(G18), 영어 열거형 이름 한국어로
- [x] targetSdk 36(Google Play 2026-08-31 요구)
- [ ] 소유자: 업로드 키·비밀값, Play 계정, 개인정보 처리방침 공개 주소, 실기기 확인, 누드 자료 기본값 결정

## 2026-12-16 커리큘럼 H03 얼굴과 표정 작성 (G01)
- [x] `authored_h03.py`: 루미스식 머리 구조 모형(구·옆면·중심선·눈썹선·삼등분, 회전·투영)과 측면 모형으로 15단원 작성
  - 단원마다 고유 이론, 단계 도해 3개, 오답 도해 1개, 가이드·독립 실습, 시연
  - 자체 점검: 다섯 눈 규칙, 아이의 눈높이, 올려다봄·내려다봄의 휨 방향, 분노·슬픔 눈썹 방향, 목표선이 캔버스 안
- [x] 품질 게이트: 고유 트랙 9/20 → 10/20 (이론 139 → 154/300)
- [x] 테스트: `h03AuthoredFaceExercises_constructionLinesScoreHighWhenTraced_andStayOnCanvas` (CI 대기)

## 2026-12-16 커리큘럼 H05 머리카락과 의상 작성 (G01)
- [x] `authored_h05.py`: 15단원
  - 머리카락: H03 머리 모형 위에 두께·덩어리·흐름선·곱슬 나선·광택 띠
  - 천: 장력선(두 지지점), 현수선(중력), 지그재그(압축), 부챗살(관절), 원뿔(치마), 두께 있는 주름(두꺼운 천)
  - 자체 점검: 머리 부피가 두개골 밖, 바깥 중력 주름이 더 깊음, 두꺼운 천의 주름이 더 적음, 바람 방향, 목표선이 캔버스 안
- [x] 도해를 렌더링해 확인하고 고침: 현수선 방향, 직모가 얼굴 앞을 가로지르던 것, 겹치던 두꺼운 주름, 마네킹 크기(H는 머리 하나 높이)
- [x] 품질 게이트: 고유 트랙 10/20 → 11/20 (이론 154 → 169/300)
- [x] 테스트: `h05AuthoredHairAndClothExercises_…` (H03과 같은 검사, CI 대기)

## 2026-12-16 커리큘럼 A02 웹툰과 만화 작성 (G01)
- [x] `authored_a02.py`: 15단원
  - 칸 격자·거터, 썸네일과 지평선, 페이지 칸 크기, 말풍선과 꼬리(읽는 순서), 시선 경로
  - 샷 크기, 칸을 넘는 동작 궤적, 앵글(지평선 높이), 집중선·속도선, 흑백 실루엣, 세로 스크롤 간격, 1점 투시 간소화 배경, 한 장면, 한 편
  - 이야기 발상·한 장면·한 편의 독립 실습은 체크리스트
- [x] 렌더링 확인 후 수정: 눈높이 지평선이 인물 눈을 지나도록, 문이 바닥선 안에, 집중선이 칸 안에서 시작
- [x] 품질 게이트: 고유 트랙 11/20 → 12/20
- [x] 테스트: `a02AuthoredWebtoonExercises_…` (CI 대기)

## 2026-12-16 커리큘럼 A03 실사 인물화 작성 (G01)
- [x] `authored_a03.py`: 15단원. H03 머리 모형에 광원을 적용해 명암선을 계산합니다.
  - 명암 경계(n·L=0), 중간톤 시작선(n·L=0.35)
  - 코 그림자(콧등을 광원 반대로 얼굴면에 투영)
  - 머리 덩어리 그림자 경계(구의 대원), 땅 그림자(마네킹을 땅에 투영)
  - 측정선: 다림줄, 측정 삼각형, 얼굴 각도선, E라인, 머리 단위 눈금
  - 피부 세 색 구역은 색 실습
- [x] 렌더링 확인 후 수정: 코 그림자가 얼굴 밖으로 나가던 것, 얼굴 띠의 턱 부분 홈, 3/4 먼 쪽 윤곽(뼈 기준점으로 들고남), 땅 그림자 길이
- [x] 품질 게이트: 고유 트랙 12/20 → 13/20
- [x] 테스트: `a03AuthoredPortraitExercises_…` (색 실습은 생성기가 예시 답 95점 이상을 확인)

## 2026-12-16 커리큘럼 A04 게임 일러스트·콘셉트 아트 작성 (G01)
- [x] `authored_a04.py`: 15단원
  - 형태 언어(원·사각·삼각), 마네킹 위 실루엣 변형, 역할별 어깨·골반 폭, 위 판이 아래 판을 덮는 어깨 갑옷, 손 폭 단위 무기 비례
  - 몬스터 뼈대(척추·세 덩어리·동물형 관절), 금속/천 하이라이트 폭, 턴어라운드 안내선, 환경 세 층 썸네일, 2점 투시 건물
  - 소품 정투상과 투상선, 점광원 광선과 그림자, 키 아트 삼각 구도와 유도선, 지평선 기준 인물 크기, 콘셉트 시트 칸 배치
- [x] 렌더링 확인 후 수정: 갑옷 겹침 방향, 점광원 광선을 한 직선으로, 중복 도해 하나
- [x] 품질 게이트: 고유 트랙 13/20 → 14/20
- [x] 테스트: `a04AuthoredConceptArtExercises_…` (CI 대기)

## 2026-12-16 커리큘럼 A05 애니메이션과 독립 창작 작성 (G01)
- [x] `authored_a05.py`: 15단원. 움직임은 모두 간단한 물리·기구학으로 계산
  - 24fps 둘씩 찍기 타이밍 차트, 중력과 반발 계수의 공 튀기기(높이비 = e²), 면적 유지 스쿼시·스트레치(속도 방향 기울임)
  - 예비 동작 점프(비행은 정확한 포물선), 단진동 시계추 간격(느려짐·빨라짐), 관절 각도 보간 동화(호)
  - 감쇠 파동이 뿌리→끝으로 늦게 전해지는 후속 동작, 마네킹 다리 IK 걷기 4원화(골반 물결), 눈꺼풀 곡선 혼합 깜빡임
  - 깃대에서 멀어지는 깃발 파동, 장면 타임라인, 썸네일 동세선, 어니언스킨 수정, 프레임 간 같은 색 셀 채색(COLOR_REGIONS 관계로 검사), 16:9 안전 영역
- [x] 자기 검사: 높이비, 면적, 간격, 팔 길이 유지, 후속 동작 지연, 걷기 골반 최저·최고, 파동 이동 방향, 캔버스 범위
- [x] 품질 게이트: 고유 트랙 14/20 → 15/20
- [x] 테스트: `a05AuthoredAnimationExercises_…` (CI 대기)

## 2026-12-16 커리큘럼 H02 인체 해부학 작성 (G01)
- [x] `authored_h02.py`: 15단원. 뼈는 랜드마크 선과 덩어리(머리통 원·턱, 흉곽 달걀·흉골·늑골궁, 척추 S자, 골반 기울기, 쇄골, 손·발 뼈 비율)로, 근육은 기시와 정지 사이의 방추형으로 직접 구성
  - 방추형은 부피를 유지: 짧아지면 두꺼워지고(길이 × 두께² 일정) 길어지면 가늘어짐 — 무릎·팔꿈치 굽힘(H02-14)에 적용
  - 회외/회내(요골이 척골 위로 X자), 너클 호와 손가락 마디 비율, 복사뼈 높이 차와 발 아치, 대전자로 모이는 중둔근 등
- [x] 자기 검사: C7이 쇄골 사이보다 높음, PSIS가 ASIS보다 높음, 넓적다리뼈 안쪽 기울기, 안쪽 복사뼈가 높음, 굽힘 시 근육 길이 변화, 캔버스 범위
- [x] 품질 게이트: 고유 트랙 15/20 → 16/20
- [x] 테스트: `h02AuthoredAnatomyExercises_…` (CI 대기)
- 한계: 의학 자료가 아닌 미술 해부학 단순화 도해. 실물 해부 스터디는 체크리스트(명세 §91)

## 2026-12-16 커리큘럼 H04 손과 발 작성 (G01)
- [x] `authored_h04.py`: 15단원
  - 손: 직접 만든 3D 손 모델(손바닥 판, 너클 호, 손가락 세 마디 1 : 0.62 : 0.48, 손목 가까이의 엄지 뿌리와 벌림·대립)을 관절 각도와 시점 회전으로 투영 — 손바닥 살집, 마디 굽힘, 엄지 대립, 펼친 손, 손등, 주먹, 원통 쥐기(마디가 원의 현), 단축, 제스처
  - 발: 발볼을 축으로 도는 옆모습 모델(뒤꿈치·쐐기·발가락), 위·발바닥 윤곽 — 세 덩어리, 발가락, 아치, 측면·발끝 서기, 운동화와 굽 높은 구두
- [x] 자기 검사: 마디 길이 감소, 가운뎃손가락 ≈ 손바닥 길이, 엄지 뿌리 위치, 쥔 관절이 원통 위, 뒤꿈치를 들어도 발 길이 유지, 캔버스 범위
- [x] 품질 게이트: 고유 트랙 16/20 → 17/20
- [x] 테스트: `h04AuthoredHandAndFootExercises_…` (CI 대기)

## S01 사물·재질·정물 직접 작성 (고유 트랙 18/20)

- 15단원, 구성선 추적 15개와 새 관찰·창작 체크리스트 15개. 반사띠·가림·접지선을 비교한다.
- 단계 및 오답 도해 60장 육안 검토, 구조·품질 검사 및 검증기 단위 테스트 통과. Android 추적 평가 회귀 테스트 추가.

## S02 동물과 생물 직접 작성 (고유 트랙 19/20)

- 15단원, 구성선 추적 15개와 새 관찰·창작 체크리스트 15개. 종별 관절·실루엣과 동세를 비교한다.
- 단계 및 오답 도해 60장 육안 검토, 구조·품질 검사 및 검증기 단위 테스트 통과. Android 추적 평가 회귀 테스트 추가.

## S03 환경과 배경 직접 작성 (고유 트랙 20/20)

- 15단원, 구성선 추적 15개와 새 관찰·창작 체크리스트 15개. 한 소실점으로 계산한 공간과 전후경·광원 관계를 비교한다.
- 단계 및 오답 도해 60장 육안 검토, 구조·품질 검사 및 검증기 단위 테스트 통과. Android 추적 평가 회귀 테스트 추가.

## 2026-12-17 펜 진단 화면 (사용자 실기기 피드백)
- 갤럭시 S26 울트라 실기기 피드백: 필압 정상, 지연 이질감 없음, 기울기는 안 되는 것 같음.
- [x] 설정 > "펜 진단 표시"(기본 꺼짐)를 켜면 일반(릴리스) 빌드 스튜디오에도 진단 버튼이 생김. 이전에는 개발용 빌드에서만 보였음.
- [x] 진단 패널: 입력 종류(펜/지우개 끝/손가락), 필압·기울기의 현재값과 패널을 연 뒤 최댓값, 방향, 기기가 기울기·방향 축을 보내는지, 현재 브러시가 기울기를 쓰는지, 한 줄 판정.
- [x] 기울기 지원 판정을 실제 기기 기준으로 수정: 이전에는 기기가 기울기 축을 선언하지 않아도 펜이면 지원한다고 간주했음. 이제 실제 입력 장치가 있으면 그 장치가 선언한 축만 믿고, 장치 정보가 없는 테스트용 이벤트만 펜=지원으로 둠.
- [x] 테스트: 설정 저장소 테스트에 `penDiagnosticsEnabled` 기본값·저장 확인 추가 (CI 대기).

## 2026-12-18 기기 테스트(에뮬레이터) 도입과 큰 작품 저장 메모리 부족 수정
- [x] `core/drawing/src/androidTest` 기기 테스트 7개 + `Device tests` 워크플로(API 36 Pixel 7 에뮬레이터, RAM 4GB): 저장 후 재열기 픽셀 일치, 자동 저장 5회 덮어쓰기, PNG의 MediaStore 저장, A4 300dpi 10레이어·4096² 4레이어 장시간 작업(획 처리 시간·메모리·저장·재열기), 타임랩스 720p·1080p MP4 인코딩과 갤러리 저장.
- [x] 첫 실행 결과: 7개 중 6개 통과. **4096² 4레이어 저장에서 Java 메모리 부족(OOM)** 발견 — `.artium` 저장이 레이어 PNG 전체를 Java 힙 버퍼에 만들었고(버퍼 증가 복사 포함), 불러오기도 모든 레이어 PNG를 한꺼번에 메모리에 읽었음.
- [x] 수정: 저장은 레이어 PNG·명령 기록을 압축 파일에 바로 쓰며 해시 계산(DigestOutputStream), 불러오기는 한 번 훑으며 레이어 PNG를 압축 파일에서 바로 수정 가능한 비트맵으로 디코딩(복사본 없음). 체크섬 검증은 그대로.

## 2026-12-18 앱 다시 열기·업데이트·화면 갱신 점검 (사용자 요청: "앱 리프레시" 세 가지 모두)
- [x] 앱이 백그라운드에서 정리된 뒤 다시 열기: 기존에는 가장 최근 저장 작품만 다시 열고 도구는 기본값으로 돌아갔음. 이제 `SavedStateHandle`로 열려 있던 작품·작업 탭·브러시·색·크기·불투명도·손떨림 보정을 되살림(`StudioRestoreState`). 단위 테스트 2개(정리 후 같은 작품·도구 복원, 새로 시작하면 최신 작품·기본 도구).
- [x] 새 버전 덮어 설치: 작품(`files/artworks`), 데이터베이스, 설정은 같은 서명 키로 업데이트하면 유지됨. 데이터베이스는 파괴적 이전을 쓰지 않으므로, 스키마 버전을 올리면 단계마다 이전 코드가 있어야 함을 확인하는 `MigrationChainTest` 추가. 커리큘럼은 앱 시작마다 새 내용으로 반영됨(진행 기록 유지).
- [x] 화면 갱신: 작품 목록·학습 진행·설정은 데이터베이스/설정 흐름을 구독해 바로 갱신되고, 작품 썸네일은 저장 시각이 바뀌면 다시 읽음 — 코드 확인, 문제 없음.
- [ ] 남은 위험(문서화): 테스트 APK는 공개 디버그 키로 서명됨. 정식 서명 키로 바뀐 첫 버전은 덮어 설치가 안 되어 지우고 새로 설치해야 하며, `allowBackup=false`라 지우면 앱 안 작품이 사라짐 → 그 전에 앱의 백업(ZIP) 또는 PNG 내보내기 필요.

## 2026-12-18 앱 아이콘 교체 (소유자 시안)
- [x] 소유자가 준 시안(검은 바탕, 리본 "A"가 펜 끝으로 끝나는 그림)으로 앱 아이콘 교체. 원본: `docs/store/app-icon-source.png`(소유자 제공).
- [x] 적응형 아이콘: 검은 배경 + 전경(밀도별 PNG, 108dp 캔버스에 그림 높이 50dp로 원형 마스크에서도 펜 끝이 잘리지 않게) + 테마 아이콘용 단색 레이어(Android 13+). 원형 아이콘도 같은 구성. 마스크 미리보기로 확인.
- [x] 스토어 등록용 512×512 아이콘: `docs/store/app-icon-512.png`.
- 이전에는 시안이 이 작업 세션에 전달되지 않아 반영되지 않았음(다른 대화에만 있었음).

## 2026-12-18 스튜디오 UI/UX 1단계 (단일 48dp 상단 바·접이식 패널·OLED 토큰)
- 스튜디오에서 앱 상단 바·작업 공간 탭·드로잉 툴바 3줄을 `StudioUnifiedTopBar` 한 줄(48dp)로 합쳤다. 폰은 핵심 4개(실행 취소·다시 실행·색상·레이어)+더보기 시트, 태블릿은 탭·도구·REC·내보내기를 한 줄에 둔다 (ADR-0015).
- 태블릿 보조 도구·색상/레이어 패널 접기/펼치기, 선택은 설정에 저장. 1100dp 미만은 보조 도구 패널 자동 접힘.
- OLED 토큰 `#000000/#0E0E10/#16161A/#1F1F24`(앱 다크 테마와 스튜디오 공통), 숫자 `tnum`, 툴·헤더 버튼 48dp, 제스처 가장자리 인셋.
- 테스트: `StudioChromeTest` 신규, `SettingsRepositoryImplTest`·`ArtiumShellTest` 확장. 저장·재열기·타임랩스·펜 진단·SavedStateHandle 복원 코드는 변경 없음.

## 2026-12-18 스튜디오 UI/UX 2단계 (ADR-0016)
- 실제 브러시 엔진 비트맵 미리보기(id+엔진 버전 캐시), S펜 기울기 타원 호버 커서, 방사형 퀵 메뉴(손가락 0.5초·S펜 사이드 버튼), 그리는 중 떠 있는 필 흐리게.
- 작품함 2/4열 카드 그리드(비율 유지 썸네일, `4096² · 4L` 배지, PNG/PSD 내보내기·복제), 타임랩스 단일 시트(배속·해상도·진행률·취소·보기/공유).
- 나중에 보정·스튜디오 모드·손잡이를 폰·태블릿 같은 위치·문구로.
- 미검증: 호버 커서와 사이드 버튼은 S펜 실기기 필요.

## 2026-12-18 스튜디오 UI/UX 3단계 (ADR-0017)
- 폰 상단 바 간단|전문가 토글(복원 상태 저장), 간단: 엄지 독 5개+세로 크기·불투명도 슬라이더, 전문가: 마이크로 도구 레일+Pro 하단 패널.
- 학습 레슨 → "스튜디오에서 열기" → 태블릿 Split-Pane / 폰 PiP, "캔버스 가이드로 보내기"(참고 레이어), 뒤로 가면 같은 레슨.
- 숫자 tnum 전수 적용, 다크 테마 tonal tint 제거, Galaxy급 디스플레이 스크린샷 추가.

## Studio 후속 수정 (main 6982b19 기준)

- PiP 경계·작은 화면 스크롤, 태블릿 커스텀 브러시, 간단 모드 표기, 가이드 삽입 직전 재검사, 불투명도 고정폭 숫자와 다크 선택색을 수정했다.
- Cloud Linux / JDK 21에서 `git diff --check`, `ARTIUM_REPO_PRIVATE=false python3 tools/content_validator/validate_curriculum.py --structure-only`, `python3 -m unittest discover -s tools/content_validator -p 'test_*.py'` 통과 (6건). Android 동작 검증은 대기 중이다.
- PR #28 첫 push CI에서 StudioPhase3Test의 PiP 복원 후 왼쪽 위치 검사가 실패했다. 최초 측정 전 계산한 이동 범위가 복원값을 덮어쓰지 않도록 두 크기가 모두 확인된 구성에서만 좌표 보정 효과를 시작한다. 테스트의 경계값은 그대로 유지했다.


## 2026-12-28 배포 전 안정화 후보 (ADR-0038)
- 복원 중 편집 보존, 웹툰 일괄 삽입 사전 검사, 글꼴 ID 검증·용량 제한, ZIP 체크섬 항목 누락 거부, 타일 임시 메모리 회수.
- 참조 이미지 원본 기관 라이선스 URL 6건 보완, OFL 글꼴 고지 화면 추가, 콘텐츠 품질 검사 필수화.
- Python 구조/품질 검사 및 검증기 6개 통과. Android 의존성 해석 실패로 로컬 Android 테스트는 실행하지 못함. CI와 실기기 검증 대기.

## 2026-12-28 파일 안전/Undo 반복 안정화 후보 (ADR-0039)
- `.artium`/PSD 사전 자원 검사, 애니메이션·웹툰 dirty 처리, 오래된 extras 저장 보호, 체크포인트 extras 복구, 제한된 Undo/Redo 래스터 재사용. Kotlin 2.1.21/Android API36으로 core:model·core:drawing 전체 컴파일, 독립 PSD·압축 파일 안전 JUnit 10개 통과. Android 회귀 검증 대기.

## 2026-12-28 작품 열기/복구 후속
- ZIP 체크섬이 정상이어도 누락된 애니메이션 프레임 또는 잘못된 웹툰 메타데이터를 거부. 애니메이션 프레임 픽셀을 실제 디코딩한 뒤에만 작업 중인 작품을 교체하고, 교체가 취소되면 준비한 비트맵을 반환한다.
- 체크포인트만 저장해도 원본 저장 상태가 깨끗해지던 문제를 수정. 뒤로가기 저장 중 새 편집이 발생하면 화면을 닫지 않는다. 기존 형식·캔버스 한도 유지.

## 2026-12-28 저장 스냅샷과 대용량 명령 기록
- 편집 기록을 1,024개 단위 append-only 블록으로 보관. 스냅샷은 꼬리와 길이만 캡처하여 전체 기록 복사 없이 고정된 접두부를 읽으며, 레이어·기록을 동일한 커밋 경계에서 획득한다. 파일 압축과 로그 순회는 잠금 밖에서 수행한다.
- 슬라이더/선 변형 미리보기는 저장하지 않으며, 제목 변경도 수정 리비전에 반영한다. 작업 종료 중 새 편집과 체크포인트 인식 방어를 유지한다.
- 실기기 펜 지연 및 전체 저장 시간, 수백만 실제 획의 렌더링 검증과 타일 기반 저장 포맷 확대는 별도로 필요하다.
- Kotlin 2.1.21/API36 core:model·core:drawing 컴파일 및 독립 JUnit 13개 통과(100만 항목 접두부/동시 append 포함). 별도 JVM 명령 참조 1,000만 개 스냅샷 마이크로벤치(도구 `tools/raster/JournalSnapshotProbe.kt`, 동일 객체 참조 반복, 렌더링·직렬화·파일 저장 제외): 기존 리스트 복사 p50 60.09ms / p95 73.18ms, 새 스냅샷 p50 0.000091ms / p95 0.000101ms. 펜 입력 지연이나 실제 1,000만 획 저장 성능을 뜻하지 않는다. Android 회귀 검증 대기.

## 2026-12-28 대형 캔버스 엔진 기반 1단계
- **현행 Studio에 반영:** 벡터 기록의 평면 블록 목록을 32진 영속 트리로 교체. 추가 시 오른쪽 경로만 복사하며 Undo 분기가 나머지 노드를 공유한다. 보수적 경계 계층으로 선 선택·빈 곳 지우기·교차 지우기 후보를 좁힌다. .artium v1의 레이어 JSON 및 명령 JSONL을 스트림으로 인코딩하고 벡터 메타데이터는 스트림에서 디코딩하여 전체 JSON 문자열·UTF-8 복사본의 동시 보유를 없앴다. 기존 형식, 체크섬·입장 제한 유지.
- **새 엔진의 격리된 기반:** ATJ1은 256×256 압축 타일을 디스크에 append하는 private staging 형식이다. 65,536까지 좌표, 레이어별 희소 키, 트랜잭션 체크섬/완결 표시, 중단된 꼬리 복구, 메모리 LRU와 디스크·인덱스 예산, 새 파일로 원자적인 compact checkpoint를 제공한다. 네이티브 브러시를 기존 좌표/시드로 타일에 그리는 경로와 작은 viewport normal 합성, row-streaming RGBA PNG 경로를 추가했다. **Studio의 일반 편집/저장 경로에는 아직 연결하지 않았다.** 기존 .artium은 손대지 않고 한도도 유지한다.
- 검증: 독립 코어 컴파일과 JUnit 18개(40K×40K 희소 100 레이어 ID, 멀리 떨어진 타일/경계, 디스크·인덱스 한도·중복 거부, 잘린 append 복구·완결 손상 거부, compact checkpoint, 40K×40 PNG, 취소 시 이전 파일 유지, 벡터 100만 참조 스냅샷, v1 1.2만 벡터/JSONL 호환, 기존 archive admission과 command log). 실제 Android 전체 픽셀 일치·회귀 검사 CI 대기.
- JVM `VectorTreeProbe` (반복된 동일 StrokeRecord 참조, flat 블록 목록 복사와 실제 트리 append 비교, 입력·합성·저장 제외): 1천만 참조 p95 1.918ms → 0.0025ms, 스레드 할당 약 781KB → 1KB/append. 10만 참조의 p50은 0.0037 → 0.0085ms로 느려진 측정도 있어 전체 성능 향상으로 과장하지 않는다.
- 다음 게이트: 원시/편집 벡터 데이터의 디스크 페이지 인덱스, sparse raster transaction undo/redo와 전역 레이어 메타데이터·스냅샷, 저장·복구와 실제 Studio viewport/live pen 연결, 샘플링 브러시/커스텀 팁/전체 블렌드·마스크·선택/변형·PSD/타임랩스 호환, 안전한 v1→새 파일 형식 전환. 현재 sparse 브러시는 최대 128 타일/획의 제한적 경로이고 PNG는 normal layer만 지원, export 동안 store 잠금을 유지하므로 UI 스레드에서 직접 호출하지 않는다. 정식 에디터 대형 캔버스는 위 통과 후 활성화한다.
- JVM `SparseTileJournalProbe` (-Xmx128m, 40K×40K, 100 레이어 ID/서로 다른 10,000 타일 주소, 동일 합성 패턴): 쓰기 약 5.98초, 파일 20,822,224바이트, 재열기 1.80초, 1,429개 32×32 영역 읽기 총 0.532초, 디코딩 캐시 1MiB. 압축 잘 되는 반복 패턴이며 실제 고밀도 그림/브러시 반응속도를 의미하지 않는다.
- 네이티브 회귀 검사에서 타일마다 따로 stamp를 그리면 Skia 안티앨리어싱 결과가 달라지는 것을 확인했다. ATP1은 premultiplied ARGB를 정확히 보존하고, 획 하나의 타일 정렬 작업 영역(최대 6Mi 픽셀)에 단일 native 렌더 후 분할 저장한다. 기존 소형 비트맵과 타일 경계 픽셀 완전 일치, 40K 모서리 단일 작업 패치와의 픽셀 일치 및 재열기, premultiplied 왕복이 로컬 API35 Robolectric native graphics 4개에서 모두 통과했다. 이보다 큰 획은 아직 원자적으로 거부되며 실제 입력 지연 검증은 별도다.

## 2026-12-28 희소 문서 기반 2단계
- ATJ1(일반 ARGB)/ATP1(native premultiplied ARGB) 타일 저널에서 Undo/Redo는 이전/다음 압축 타일의 불변 파일 위치를 복원한다. 한 번 실행당 36바이트의 체크섬 검증 action marker만 append하며, 최근 64개 편집을 재열기 후에도 유지한다. 새 편집은 redo 분기를 폐기하고, 디스크 한도 초과나 잘린 기록은 이전 정상 상태로 남는다.
- 관리형 레이어 이름·순서·투명도·가시성·삭제도 같은 원자적 저널과 Undo/Redo에 기록. 삭제한 타일은 Undo에 필요해 원본 파일에 유지되며 새 compact checkpoint에서 제외된다. ID는 단조 증가하여 삭제/Undo 후에도 재사용하지 않는다. 희소 occupancy 색인으로 viewport와 PNG 스트립에서 화면 밖/빈/숨은 레이어의 픽셀 작업을 생략한다.
- 격리된 `LargeCanvasSession` 실험 API는 새 .atj 파일 생성·열기, 한정된 브러시·레이어·viewport·내보내기·체크포인트·Undo/Redo를 묶는다. 기존 .artium과 일반 Studio 에디터에는 아직 연결하지 않으며 기존 크기/레이어 한도를 그대로 둔다. 다음 단계는 별도 debug 실험 편집 화면과 입력/뷰포트 작업 스레드 검증이다. 전체 마스크·샘플링 브러시·벡터 디스크 페이지·기존 형식 변환은 이후 게이트.

## 2026-12-28 대형 캔버스 디버그 실험실
- 관리형 ATP1 세션, 레이어 이동·투명도·가시성·Undo/Redo, native brush 40K 경계·재열기, 기존 코어 테스트까지 직접 JDK21/Kotlin2.1.21/API36 컴파일 후 API35 Robolectric native graphics 및 실제 폰트 자산 resource APK를 사용한 코어 208개 검사 전수 통과.
- Debug 빌드에만 별도 런처(Artium 대형 캔버스 Lab) 추가. 40,000×40,000 고정 실험 문서를 앱 전용 독립 .atj 파일에 저장하고 기존 Studio 작품은 접근하지 않는다. 입력 중 UI는 단순 선 미리보기, 펜을 떼면 작업 스레드에서 실제 타일 렌더·커밋·viewport 생성. 레이어 선택/추가/표시/투명도, 지우기, Undo/Redo, 좌표 이동, 재열기. 제한된 브러시와 normal 합성만 실험하며, 정식 Studio 기능 또는 실기기 10ms 달성 주장이 아니다.
- CI 기기 검사에 debug APK 설치, 별도 실험 화면 시작, 터치 스트로크 저장, 프로세스 강제 종료 후 같은 저널 길이로 재열기를 검증하는 smoke 추가. E2E CI 대기. UI 소스의 독립 API36 Kotlin 컴파일 및 manifest/Python 구문 검사는 통과.

## 2026-12-28 디스크 벡터 기반 3단계
- 기존 작품 형식과 분리한 실험용 .avdb SQLite 저장소: 원시 압력/기울기와 편집된 좌표를 포함하는 압축/CRC 검증 레코드, 512KiB 레코드·8MiB batch/page·128건 page 상한, 원자적 추가/변경/삭제 및 수정 후 cursor 무효화. B-tree 계층 격자로 중심선 교차 후보를 조회하고 넓은 영역은 순차 레이어 조회. 중심선 경계는 브러시의 실제 도포 범위가 아니므로 렌더러에 연결하려면 보수적 도포 경계 검증이 필요하다.
- 직접 Kotlin 컴파일 및 API35 Robolectric native SQLite 3개 + 순수 압축 JUnit 2개 통과. 정확한 내용의 1만 distinct 레코드 raw 4,753,056B → 압축 2,921,250B. 중복 batch 원자적 rollback, 음수/격자 경계/reopen, 편집 후 cursor, 손상/용량 제한 검증.
- 별도 opt-in `tools/raster/DiskVectorProbe.kt`, JVM -Xmx512m/native SQLite: 40K 분포/10레이어/**실제 서로 다른 100만 개 2점 StrokeRecord**에 원시 압력/기울기 및 편집 좌표/굵기 포함. DB 416,903,168B, 쓰기 77.20초, 재열기 17.61ms, 1,000회 512×512 viewport 후보를 끝까지 페이지 조회 p50 0.773ms / p95 1.512ms (16,519건 디코딩). 전체 화면 합성·실기기 펜 지연·10M 기록 검증은 아직 아님.
- 현재 일반 Studio는 기존 래스터와 벡터를 모두 유지한다. 대형 문서 저장소는 새 파일 전용이며 normal Studio/기존 .artium에는 연결하지 않았다. 벡터 렌더링, 편집/undo 역사, 기존 포맷 안전 전환과 래스터 타일 합성의 통합이 다음 단계다.

## 레이어 구조 비교 및 방향 (공식 제품 문서 2026-12-28 확인)
- [CLIP STUDIO PAINT](https://help.clip-studio.com/en-us/manual_en/180_layers/Vector_layers.htm): 벡터 선 편집, 굵기 변경, 교차점 eraser. 채우기·gradient·색 혼합은 래스터. [ibisPaint](https://ibispaint.com/lecture/index.jsp?no=191): 벡터 선화/래스터 채색 역할 분리. [Adobe Fresco](https://helpx.adobe.com/au/fresco/desktop/draw-paint-animate-and-share/layers.html): 브러시 종류에 따른 픽셀/벡터 레이어와 명시적 rasterize.
- [Krita 성능 설정](https://docs.krita.org/en/reference_manual/preferences/performance_settings.html): RAM 예산, 오래된 undo 디스크 이전, swap 한도. [Procreate 레이어 한도](https://help.procreate.com/articles/YB7CjQ-maximum-layer-limit): 캔버스 픽셀 및 기기 RAM에 따른 한도. 상용 제품의 비공개 구현은 추정하지 않는다.
- Artium: 선화는 편집 가능한 벡터, 채색/텍스처/색 혼합은 래스터, 벡터 원본 및 래스터 희소 타일은 디스크에서 페이지 단위로 접근. 기본 문서 호환성을 유지하고 사용자가 명시적으로 레이어 종류를 선택하도록 한다. 브러시별 지원 여부와 필요한 경우 채색 레이어 추가를 명확히 안내. 40K 크기 및 수백만 획의 실기기 10ms 목표는 리소스 예산과 실제 측정에 따라 단계적으로 검증하며 무조건 보장하지 않는다.

## 2026-12-28 디스크 벡터 단계 4~8 (ADR-0039~0043)
- 4~7단계(#49~#53) main 병합/Android·Release CI 통과. 선화/채색 레이어를 명시적으로 구분하고 기존 일반 Studio 한도를 유지. 허용된 기본 선화 브러시만 대상으로 고정 canonical 256px 타일 및 도포 여백, bounded cache, 변경된 타일만 무효화, 최신 요청 우선 백그라운드 worker를 추가했다. 일반 Studio에는 디스크 벡터 렌더러를 연결하지 않았다.
- #48 실제 1,000만 distinct 2점 기록 저장/조회: 4,191,424,512B, 삽입 847.453초, 재열기 27.267ms, 1,000회 512² 조회 p95 55.0718ms. 전체 렌더링은 별개다.
- #52 실제 100만 2점 기록/단일층/40K, native API35 512²: cold p95 93.14ms, warm p95 6.68ms. 100개 국소 편집 후 commit p95 6.00ms, 1/4 타일 갱신 p95 16.15ms vs 무캐시 p95 40.24ms, 100/100 canonical 픽셀 동일. 실기기 S펜 지연은 미확인.
- 8단계(#54) opt-in history mode, stroke/공간 색인/undo cursor를 동일 SQLite 트랜잭션에 저장. 지워진 획의 원래 seq와 순서를 복원하며 최근 128개 행동·64MiB raw+packed 예산(파일/WAL 부가 공간 제외)을 유지한다. 중간 획 제거/복원 픽셀 동일, 재열기 cursor/redo, 실패 rollback, redo 분기·보존 개수·손상 predecessor 검사: 독립 API35 native JUnit 15개 통과. #54 통합 head 830703d의 Android/Device/Release CI 모두 통과; 문서 포함 최종 head 13aa5f0의 세 CI 통과·리뷰 재검증 후 main 9169e23에 병합.
- 이전 .avdb 또는 .artium을 자동 변환하지 않는다. 기존 사용자 작품과 키는 그대로 보존한다. 대형 실험 저장/렌더러를 일반 라이브 Studio에 통합하기 전 실제 touch/재열기/UI, 혼합 래스터·벡터 합성/마스크·레이어 순서, 실제 밀집 장획·캐시 초과·실기기 입력을 검증할 것.

## 2026-12-28 대형 캔버스 9단계: 별도 벡터 선화 실험실 (ADR-0044)
- debug APK에만 별도 Artium 벡터 선화 Lab 런처: 40K 고정 개인 .avdb, 독립 파일 잠금, 단일 선화층, 512² 뷰포트, 원시 터치+렌더링 좌표, 백그라운드 저장/렌더링/Undo·Redo. 기존 .artium·일반 Studio는 접근/변환하지 않는다. 실제 터치가 View.x/y에 매핑되던 오류를 명시적인 문서 원점으로 수정했다.
- Android API36 Pixel7 에뮬레이터 실제 터치 smoke (PR #55 head e3e3c16, Device 52310070186): X0에서 537 nontransparent 픽셀, X512에서 510 픽셀, pan/undo 뒤 X0 원래 화면과 SHA256 동일, 강제 종료 후 실행 취소 상태 복원, redo 및 재종료 후 원본 SHA256 복원. Core instrumented 9개 통과, 공간 조회=1, 실제 direct/cache ink=1052/1052, undo/reopen/redo 픽셀 동일. Android CI와 Release smoke도 통과. 소스 병합용 최종 CI는 별도 확인.
- 입력 중 단순 프리뷰·작업 중 입력 대기 방식이다. 일반 작업실의 실제 continuous pen latency, 대규모 혼합 레이어, 확대/회전, 샘플링 브러시와 선택·변형 및 기존 문서 자동 이관은 완료 조건에 미달. 40K/수백만 획의 실기기 보장은 하지 않는다.

## 2026-12-28 디스크 벡터 10단계: 밀집 선화 스탬프 생략 (ADR-0045)
- 현대형 비샘플링 선화의 canonical 타일에 영향을 줄 수 없는 스탬프만 도포 생략. 타일 원점·거리 phase·스탬프 seed와 기존 brush/일반 Studio 호출 유지. 구형·지우개·샘플링/커스텀 팁은 불변이다.
- 동일 40K 문서의 서로 다른 1만 개 48점 획(48만 원시 좌표), 밀집 1천 획 및 그중 100개 약 2048px 길이로 측정. Native API35 -Xmx512m 16 sample/region: 밀집 cold p95 750.39→346.03ms, warm 10.49→5.26ms, 분산 cold 96.28→97.87ms(개선 없음). 32/32 canonical 픽셀 SHA256 동일. 실제 펜 지연이 아니며 density cold는 10ms를 넘는다.
- PR #56 head f420642의 Android/Device/Release CI 모두 SUCCESS. API36 에뮬레이터 core 9개 및 실제 40K 벡터 UI 검사 재통과 (Device 52310770300: X0 523 픽셀, pan X512 487 픽셀, undo/force-stop/redo/reopen 해시 일치). 병합용 최종 코드·문서 통합 검증 별도 확인.

## 2026-12-28 디스크 벡터 11단계: 한 viewport 내 decoded record 재사용 (ADR-0046)
- 동일 revision/session의 seq payload만 한 render 안에서 재사용. 기본 4MiB raw JSON 길이 합 및 1024개 부가 보관 상한; 페이지 순서/byte budget, 취소와 편집 후 캐시 격리 유지. JVM heap 바이트를 정확히 제한하거나 일반 Studio 경로를 바꾸는 기능은 아니다.
- 동일 40K/1만 distinct 48점 획의 순차 독립 native API35 JVM -Xmx512m 비교: 밀집 cold decode 9353→5053(4300회 재사용); p95 327.50→285.07ms, warm 8.32→4.08ms. 분산 cold 88.26→101.33ms(개선 없음). 32/32 전체 premul 픽셀 해시 동일, 각각 cached와 동일. 18개 native 회귀 및 새 1024개 상한 포함 store suite 8개 통과. 새 PR의 Android 전체 CI 및 실제 device/merge 검증은 대기.

## 2026-12-29 대형 캔버스 12단계: 래스터 채색·벡터 선화 혼합 viewport (ADR-0047)
- private 실험 래스터 저널(채색/마스크)과 디스크 벡터 선화의 canonical 픽셀을 실제 합성기로 연결. 바닥→위 순서, 17 blend 모드, opacity, mask, clipping의 Studio 규칙과 native 픽셀 유지. 한 백그라운드 worker·고정 lock 순서·1Mi 픽셀/4096 레이어 명세 임시 한도, 층별 비트맵 해제. 혼합 메타데이터/원자적 cross-file undo·일반 Studio·기존 작품 이관은 아직 아님.
- 40K 두 실제 저장소, 모서리 인근 300×240 viewport에서 모든 17 blend * 2 순서/배경 + zero-opacity·orphan clipping 36회 native premul 정확 일치. 재열기 독립 벡터 undo/redo, 취소·잘못된 좌표/레이어 ID 검사 포함 local API35 Kotlin2.1.21/Robolectric native JUnit 20개 통과. 별도 실제 Android instrumentation 추가, CI 실행/병합 검증 대기. 실기기 10ms 또는 수만 레이어 지원을 뜻하지 않는다.

## 2026-12-29 대형 캔버스 13단계: 빈 혼합 레이어 합성 생략 (ADR-0048)
- 실제 raster tile occupancy를 요청 ID로 제한, vector 전역 무기록 여부만 index로 확인해 비어 있음이 증명된 layer/mask의 bitmap 생성·합성 생략. 빈 clipping base와 base 없음의 차이, 숨김/opacity/17 blend, 편집 후 즉시 갱신 보존. 일반 Studio 미변경.
- native API35 local JUnit 26개 통과. 실제 40K 희소 파일, 1,024개 혼합 명세(래스터 512·벡터 512) 중 실제 그려진 층 2개, 벡터 200개 24점 획: 512² 8개 화면 cold/반복 혼합 측정, 전체 층 렌더 p95 6,365.91→193.82ms, p50 5,048.10→20.23ms, 8/8 정확 픽셀 동일. 4,096 명세(2,048+2,048, 그려진 2개) p50 52.55ms/p95 538.24ms, 2개만 렌더하는 동등 reference와 8/8 일치; 4,096 전체 unoptimized 시간은 미측정. 실제 밀집 레이어·물리 S펜 p95 10ms 미충족/미확인, Android CI 대기.

## 2026-12-29 대형 캔버스 14단계: 화면 밖 벡터층 공간 후보 생략 (ADR-0049)
- viewport canonical 타일 union+최대 brush 도포 여백을 기준으로 기존 공간 색인 EXISTS를 64층 단위 query, 전역 빈 층은 layer/seq index로 short-circuit. exact centerline bounds와 UNKNOWN 포함, grid 예산 초과 시 안전하게 기존 전역 existence로 돌아감. 기존 SQL/파일 schema 또는 일반 Studio 변경 없음.
- Native API35 JUnit 28개 PASS(147 ID batch 및 경계·긴 획·상태 변경·취소·fallback, 두 store 혼합 실제 premul 비교). Native -Xmx512m 실제 40K 1,024 혼합 명세 중 벡터 512층 모두 전역 데이터 보유(8,376개 24점 획, 근방 1개 벡터층+래스터 1개), 8개 화면 p50 2,765.97→32.77ms, p95 3,592.88→165.93ms, source 렌더 513→2. 희소 4,096 명세(그려진 2개) p50 67.15→22.69ms/p95 908.30→150.01ms. 각각 8/8 전체 premul 픽셀 배열 동일. 실 Android instrumentation 추가, CI 대기. 실제 밀집 다층/S펜 p95 10ms 미충족·미확인.

## 2026-12-29 대형 캔버스 15단계: 독립 혼합 레이어 메타데이터 파일 (ADR-0050)
- private .mixlab의 AML1 레이아웃(버전/길이/CRC32/strict UTF-8 JSON, 최대 2MiB·4096층). 안정적 ID·순서/이름/표시/투명도/17 blend/마스크/클리핑 저장. 전용 잠금, 새 파일 exclusive 빈 이름 예약 후 동기화 sibling atomic move 교체, revision 충돌·손상·source/mask membership 변경 거부. 기존 .artium/사용자 작품에 연결하지 않는다.
- Native API35 31 JUnit PASS: 메타데이터 편집 및 재열기와 두 실제 40K 실험 저장소의 동일 혼합 premul 픽셀, stale revision/동시 lock/중복 create/손상·잘림/소스 변경 거부 검증. Android API36 첫 검증에서 SELinux hard-link 거부 발견, exclusive 예약→atomic move 방식으로 수정·재검증 대기. 올바른 저장소 쌍의 신원 검증, cross-file transaction/전역 undo/토폴로지 변경은 미구현이며 물리 전원 손실 보장 아님.

## 2026-12-29 대형 캔버스 16단계: 화면 이동 혼합 픽셀 재사용 (ADR-0051)
- 한 이전 premultiplied viewport(최대 4MiB packed native row), 같은 revision/레이어/배경의 75% 이상 겹치는 정수 이동은 겹치는 픽셀 복사하고 노출 strip만 render. 동일 view는 native byte 복사, union 공간 후보 1개 revision/ID/포함영역 검증 재사용. raster append length·vector revision·metadata·배경 변경 시 전체 재검증, 취소/실패 partial 결과 미게시. 기존 일반 Studio/파일 한도 불변.
- Native API35 32 JUnit PASS. 실제 40K, 1,024 혼합 명세, 512 전역 populated 벡터층·8,376개 실제 24점 획, 512² 최초 1회 이후 2px 대각선 이동 120회: p50 32.43→1.95ms, p95 53.09→7.08ms, 120/120 전체 premul 픽셀 배열 동일. 매회 260,100/262,144 픽셀 재사용, 2,044 갱신. 최초 frame(별도, read 포함)은 146.79ms; 실제 S펜 input→display 및 밀집 최초/편집 render p95 10ms는 여전히 미확인/미충족. 실제 Android test 추가 및 CI 대기.

## 2026-12-29 대형 캔버스 17단계: 벡터 편집 후 혼합 composite 국소 갱신 (ADR-0052)
- 같은 view/레이아웃/배경, raster append length 불변, vector dirty journal 범위가 확인되면 화면의 25% 이하 국소 영역만 혼합 재합성. 원격·숨은 층 편집은 픽셀 변경 없음, revision journal 만료/unknown/큰 영역/래스터·metadata 변경은 전체 안전 경로. 후보 layer set도 변경 ID만 이전 보수 영역에서 재조회. 현재 vector tile 내부는 전체 획 재생이므로 병목은 남음.
- 실제 native API35 33 JUnit PASS. 40K 1,024 혼합 명세·8,376개 24점 획+120 실제 durable append, 120/120 전체 premul 배열 동일. commit p95 3.73ms, 전체 재합성 p50 44.40/p95 73.84ms→국소 37.53/61.63ms, 약99.47% 출력 픽셀 재사용. 편집 10ms 미충족. #61 Android hard-link 오류 exclusive reservation+atomic move로 고치고 빈 reservation 거부 검사 통과; 실제 Android 재검증 중. 일반 Studio·사용자 작품·제품 한도는 미변경.

## 2026-12-29 대형 캔버스 18단계: append-only vector tile replay (ADR-0053)
- 성공 append revision의 최초 seq 직전 값만 bounded dirty journal에 기록, cache tile은 실제 적용 revision 유지. 모든 사이 commit이 append인 경우만 seq 이후 indexed page를 기존 canonical crop premul seed 위에 정확히 재생. 삭제/교체/undo·redo/만료는 cold fallback; 실패·취소 partial 미게시.
- native API35 local 35 tests PASS(1 probe 포함). 40K 1024 혼합 명세/512 전역 populated vector/8,376 24점 초기 획 +120 durable append, 동일 국소 composite의 replay off→on p50 37.580→4.150ms, p95 57.100→7.997ms, 모든 120/120 premul 픽셀 동일. commit p95 2.042ms 별도. 실제 S펜 input→display/밀집 cold/undo·redo 10ms 미검증, 일반 Studio 한도 변경 없음. Android 실제 append parity test 추가, CI 대기.

## 2026-12-29 대형 캔버스 19단계: raster dirty tile 국소 혼합 합성 (ADR-0054)
- 성공 commit 및 tile undo/redo에만 file length 경계와 최대32×128 key의 runtime journal; metadata 및 그 history/만료/비연속 길이는 full fallback. mixed visible source/mask raster key와 vector dirty bounds union <=25%만 합성하고 원격/숨은 변경은 원본 frame 유지. 디스크 형식 및 일반 Studio 불변.
- native API35 35 회귀 +1 probe PASS. 실제 40K/1024 명세/8376 기존 24점 vector record, 120 실제 256² raster tile 수정: full→local p50 10.205→4.761ms, p95 27.385→14.270ms, 120/120 exact premul; 23,592,960 pixels reused, commit p95 5.417ms 별도. Android mask/undo pixel parity 추가, CI 대기. 물리 S펜/10ms 편집 목표 미검증·미충족.

## 2026-12-29 대형 캔버스 20단계: raster 정확한 픽셀 변경 범위 (ADR-0055)
- 이전 내용이 cache 또는 존재하지 않는 투명 tile로 증명될 때만 실제 canonical pixel diff bounding rect를 commit journal에 기록. 미변경·alpha-zero는 empty, 기존 tile cache miss/undo·redo는 전체 tile, unknown/만료는 full fallback. 기존 파일 형식/Studio 한도 불변.
- native API35 36 회귀 +1 probe PASS. 40K 1024 명세/8376 vector strokes, 120 실제 durable raster tile write 각 12×12 변경; 동일 512² viewport 비교 whole tile→exact rect p50 3.695→1.012ms p95 10.154→3.086ms, commit p95 2.695ms 별도. 120/120 exact premul, 31,440,000 pixels reused. Android actual mask 3×4 parity 추가 CI 대기. 전체 tile edit/밀집/Undo·Redo/물리 S펜 10ms 미검증.

## 2026-12-29 대형 캔버스 21단계: 최근 committed raster tile LRU prime (ADR-0056)
- 마지막 비투명 entry만 encode loop에서 detached canonical IntArray 최대256KiB 준비, sync/index/dirty 완료 뒤 기존 capacity LRU에 넣음. caller alias 없음, 오류/Undo·Redo/재열기 정상 경로, 디스크 스키마 불변.
- native API35 37회귀+1 paired probe 2회 PASS. 40K 1024 실제 혼합 명세/8376 실제 24점 벡터 획/두 raster store, 120 whole tile stripe writes 교대 측정: render p95 11.253→8.333/10.362→7.708ms, commit+render total p95 15.065→10.848/11.626→11.135ms, 각각 120/120 exact premul. 두 total p95는 10ms 미달; physical S펜/밀집 cold/Undo 미검증. Android 실제 detach/parity 추가 CI 대기.

## 2026-12-29 대형 캔버스 22단계: 검증된 벡터 history 상태 tile 캐시 (ADR-0057)
- commit 후 runtime action before/after state identity, undo/redo expected endpoint 확인 시만 과거 exact state ID 복원. 분기 action ID 재사용 시 edge 제거; unknown은 새 ID; 최대128 edges. 기존 32/64 tile LRU 전체 예산 공유, history 최대 절반, 현재 우선. evicted/unknown fallback, schema 변경 없음.
- Native API35 38회귀 +2 actual probes PASS. 40K 10K/100K 실제 distinct 48점 획(각 1천 hotspot, 100 long), 480K/4.8M 좌표. 10K dense p95 118.36→7.56ms, 분산 11.81→5.99. 100K dense 131.63→9.18ms, 분산 19.90→5.15ms, 40/40 각각 exact premul, optimized dirty tile rerender 0. Durable history mutation p95 5.31/2.06ms 별도, 100K cold dense draw+read 약803ms 여전히 병목. Android 실제 undo/redo/fork parity 추가 CI 대기.

## 2026-12-29 대형 캔버스 23단계: native packed premul 전송 (ADR-0058)
- 실제 channel byte offset 및 native byte order를 확인한 ARGB/ABGR row bulk IntBuffer 경로; 투명 apron/stride/offset/crop 및 premul 정확 유지. 미지원 layout/stride 기존 byte path fallback.
- native API35 39회귀 +1 paired 100K 48점 실제 벡터 probe PASS. 동일 history cache dense p50 3.946→1.027/p95 7.092→1.714ms, 분산 p95 5.183→4.916ms (각 40/40 exact). 20회 uncached 개별 view dense p95 316.180→283.319ms, 분산 40.516→24.039ms (각 20/20 exact). 물리 입력/최초 cold/밀집 10ms 미검증 또는 미달, Android parity/CI 대기.

## 2026-12-29 대형 캔버스 24단계: bounded cold tile union (ADR-0059)
- cold 2–4 tiles만 exact grid union, metadata only 사전256 records/기존 raw budget 증명 뒤 단일 ordered decode, per-record reach/bounds 재사용. 초과 payload decode 없이 원래 per-tile pages fallback. schema/normal Studio 불변.
- Native API35 40회귀+1 actual 100K/4.8M points cold probe PASS. 최종 분산 20/20 exact, p50 23.900→17.375/p95 34.929→28.697ms, dense 전20 fallback exact p95 325.200→319.600ms(노이즈 수준). 넓은 prototype dense p95 회귀 관찰 후 입장 상한 256으로 제한. 실제 Android parity 추가, CI 대기.

## 2026-12-29 대형 캔버스 25단계: latest-only 혼합 viewport worker (ADR-0060)
- UI submit/poll은 store lock 없이 최대4096 metadata snapshot 및 1 in-flight/1 pending/1 ready slot. CachedMixedViewport worker 소유, raster→vector lock 순서, edit 전 invalidate/commit 후 재submit 요구, close nonblocking/await background. 실제 Studio UI 미연동.
- Native API35 41회귀 +2 실제 probes PASS. 40K 4096 명세, vector2048층 모두 populated/101303 distinct 24pt(2431272 points), raster2048 중 1 painted. 120 rapid pan→119 stale 미전달, 마지막 동기 reference와 exact premul; 최종 near dense view submit p95 .00556ms (max .428ms), final-ready 897.86ms. 별도 far-end p95 .01495ms/831.39ms. 큐 제출시간이지 물리적인 화면 갱신 10ms 아님. RNG stamp 실험 p95 악화로 폐기, actual Android worker parity 추가 CI 대기.

## 2026-12-29 대형 캔버스 26단계: viewport-first 공간 index (ADR-0061)
- 새 private lineart store optional cells(level,x,y,layer,seq) covering index; 기존 파일 open에서 정확한 정의만 확인 no migration. 128+ layer에 공간 우선 raw row cap16384, exact bounds/UNKNOWN 및 requested ID 필터, overflow 기존 layer-first EXISTS. 동일 transaction/schema.
- Native API35 43 회귀+2 실제 probes PASS. 40K 4096 specs/2048 populated vector/101303 distinct 24점 기록, 40 paired views 후보 p95 75.56→5.43ms, 전체 cold p50 222.98→157.28ms p95 298.59→301.80ms, 40/40 exact. 첫 20회 후보 p95 80.07→6.23, 전체 p95 370.63→473.94(회귀), 디스크 +2.5%, write 시간 +1.7~2.4%. 전체 cold tail 개선 주장 안 함. Android 실제 parity 추가 CI 대기.

## 2026-12-29 대형 캔버스 27단계: actual alpha extent vector source crop (ADR-0062)
- immutable canonical tile alpha bounds lazy, exact state alias 공유. 비가림 base 불필요·mask 없는 vector source만 native premul union crop을 integer 위치에 합성; mask/clipping 기존 full fallback. Tile cache/파일/정규 Studio 한도 불변.
- Native 44 회귀+1 probe PASS. Actual 40K 4096 specs/101303 distinct 24pt, 40 paired cold views 40/40 exact. 누적 vector source output bitmap pixels 767295488→1486417(99.81%, RSS 아님). p50 148.07→124.59, p95 329.63→255.48ms; near p95 249.58→183.25, far 329.63→255.48. Android parity 추가 CI 대기, 실제 입력·초기 10ms 미달.

## 2026-12-29 대형 캔버스 28단계: conservative painted coverage로 vector source 조회 축소 (ADR-0063)
- spatial-first metadata bounds + durable layer reach union, 모든 candidate raw rows 확인, unknown/overflow/legacy proof 없음→full fallback. Unmasked/no-clipping source만 view와 intersect 후 canonical render; changed ID old proof 삭제, history 및 cache revision 보존. 스키마/normal Studio 불변.
- Native API35 45회귀+2 actual probes PASS. 4096 specs/101303 actual 24pt, 40 paired views 두 번 각각 exact. Tile renders 11783→809, attempted source region pixels 767295488→8509838. Far p50 83.83→49.74 / 84.93→57.73ms, far p95 452.56→382.88 / 190.55→119.25. 전체 p95 452.56→295.90 /190.55→193.12ms(반복에서 개선 없음). Dense 변동, physical 10ms/ordinary integration 미검증. Android parity 추가.

## 2026-12-29 대형 캔버스 29단계: 혼합 source간 canonical scratch 공유 (ADR-0064)
- mixed render 범위 1개 scratch bitmap/native byte buffer를 sequential vector source에 빌림. 매 tile clear, shape resize recycle, finally close; 기존 tile pixels/seed/AA/state/normal Studio 불변.
- Native API35 46회귀+2 실제 probes PASS. 4096 specs/101303 distinct24pt 40 paired views 두 번 40/40 exact. Scratch bitmap create 543→60, 전체 cold p95 340.91→153.61/234.12→155.64ms; far p95 340.91→77.83/175.16→61.40ms. Android 실제 pixel isolation 추가 CI 대기. 물리 S펜·초기10ms 미충족.

## 2026-12-29 대형 캔버스 30단계: 마스크 벡터 source의 정확한 crop (ADR-0065)
- Clipping 없는 vector의 실제 alpha crop과 동일 원본 좌표 mask만 읽고 기존 DST_IN 및 blend/opacity 유지. Clipping full fallback. Native 47 회귀 통과.
- 40K/4096 specs/101303 actual 24pt strokes 실제 alpha mask, 40 paired cold views 두 번 모두 exact. Mask 누적 read pixels 767295488→1486417(메모리 아님), 전체 p95 611.51→176.66 /635.69→181.37ms, far p95 611.51→66.33 /635.69→88.44. Android parity 추가. 이전 SRC crop transfer 실험 median 악화로 폐기.

## 2026-12-29 대형 캔버스 31단계: 클리핑 base/source 정확한 오프셋 crop (ADR-0066)
- Clipping base raw masked bitmap + integer document origin, zero-opacity/orphan/empty/absent base 기존 규칙 유지. Clipped source의 vector/raster viewport를 base와 intersect, DST_IN exact offset. Native 48 회귀 PASS.
- 실제 40K/4096 specs/100862 distinct 24pt strokes (10 hotspot layers), mask/clipping 40 cold paired views 두 번 모두 exact. Canonical render 7890→786, mask 누적 pixel reads 467927040→11881837. 전체 cold p95 429.44→201.21 /560.34→198.53ms, far 429.44→64.14 /560.34→57.55ms. Android parity 추가. 일반 Studio/물리 입력 미검증.

## 2026-12-29 대형 캔버스 32단계: 희소 canonical 타일 bounded compact cache (ADR-0067)
- 비영 packed extent만 저장, alpha 범위 별도, full seed 복원 및 공유 crop scratch 분리. 8MiB 추정 weight/4096 entries, history alias 이중 산정. Native49 회귀 통과.
- 40K/4096 specs/101352 actual 24pt strokes (1000 hotspot layers) 40 paired 반복 이동 두 번 80/80 exact. 전체 p95 749.12→51.54 /763.00→42.89ms, near p50 513.42→14.62 /536.18→13.52ms. Tiles21668→1794. Cold 20 paired exact, 전체 p95 751.44→835.99ms 회귀, far p95 73.22→51.02ms. Far 반복 median 여전히 일부 악화. Android parity 추가.
- Canvas per-stroke save/restore 실험은 정확하나 한 반복 median 악화로 폐기, ADR 기록. 일반 Studio·실제 입력 검증 미완.

## 2026-12-29 대형 캔버스 33단계: 동일 상태 분리 viewport LRU (ADR-0068)
- raster length/vector revision/layout/background 동일할 때만 exact frame hit. 기존 4MiB packed bytes/16 entries, 512² 네 장; 이전 프레임 동일 참조. 변경된 상태 다른 frame 미사용. Native50 회귀 PASS.
- 실제 40K/4096 specs/101352 distinct24pt strokes, 4 disjoint viewport 40 paired requests 두 번 모두 exact 36 hits/40. Warm revisit p95 22.18→1.14 /32.30→1.58ms, pixels recomposed10485760→1048576. Cold first4 변동, 물리 입력 성능 주장 안 함. Android parity 추가.

## 2026-12-29 대형 캔버스 34단계: 변경과 무관한 frame 및 작은 dirty patch 재사용 (ADR-0069)
- 동일 layout/background, 완전한 dirty proof만 rebind. 작은 영향 frame은 이전 revision 그대로 보존하고 재방문에 누적 proof patch; UNKNOWN/만료/큰 변경 폐기. Native51 회귀 PASS.
- 실제 40K/4096 specs/101352 distinct24pt strokes, 36 실제 vector edits 뒤 40 paired requests 두 번 exact. Unaffected revisit p95 40.15→7.13 /41.93→6.89ms; edited view p95 65.65→49.13 /51.00→35.18ms. Recomposition10485760→1061176. 전체 cold 포함 p95 개선 없음, 물리 입력 10ms 미충족. Android parity 추가.

## 2026-12-29 대형 캔버스 35단계: revision pair dirty proof render-local memo (ADR-0070)
- 동일 layout/background 및 store pair 검증 이후 이전 revision pair별 dirty rectangles 한 번만 계산, viewport별 intersection. Unknown/expired/full fallback 유지. Native51 회귀 PASS.
- 실제 40K/4096 specs/101352 distinct24pt, 36 edits/40 paired views 두 번 exact. Proof144→62, 같은 1,061,176 rendered pixels, unaffected p95 11.66→4.37 /7.09→3.54ms. Edited p95 46.04→30.95 /34.15→46.72ms(변동), cold 포함 p95 개선 없음. Android parity 추가.

## 2026-12-29 대형 캔버스 36단계: private bound store UUID 신원 확인 (ADR-0071)
- 신규 bound raster ATP2 UUID/CRC header와 vector AVH2 transactional UUID row. 기존 파일 migration 없음. 잘못된 mode/UUID와 누락/손상 파일 fail closed. Bound mixed render는 검증된 pair wrapper 전까지 차단.
- 최초 native52 중1 실패(SQLite 잘못된 mode의 read-write open 시 WAL header 변경) 확인 후 read-only preflight로 수정, 52/52 PASS. 잘못된 파일 bytes 보존 및 exact reopen 검증. Android 실제 검증 추가. Global atomic edit/undo, paired checkpoint, UI 미완.

## 2026-12-29 대형 캔버스 37단계: bound mixed document pair ownership (ADR-0072)
- 신규 .mixlab exclusive directory, AMB1 64-byte UUID/dims/CRC manifest 마지막 발행. 기존 layout lock, 양쪽 read-only ID preflight 후 writable open, 정확한 pair만 mixed 렌더. 개별 raster/vector 편집·layout 변경 지원, global atomic undo 미완.
- Native53 회귀 PASS. 같은 크기 foreign vector로 교체 + raster torn suffix에서 잘못된 pair 거부 전 바이트 변경 없음, 올바른 pair 복구 후 exact pixel reopen. 손상 manifest/누락/동시 owner/잘못된 source fail closed. Android 실제 테스트 추가.

## Private AVH4 ordered receipt (ADR-0089)
- Vector receipt + observed raster receipt + exact local action ID in one SQLite transaction. Explicit mode, no migration; rollback and wrong history ID fail closed. 80 native regressions passed; Android test source compiled.
- Two 240-edit AVH3/AVH4 probes with synthetic fixed counterpart: identical records/receipts; p50 1.903→2.161 / 2.062→2.359ms, p95 4.07→4.95 / 5.19→7.46ms. No standalone speedup; future real paired editor can remove separate intent fsync.

## Private ATP4 ordered pairing primitive (ADR-0090)
- Native API35 83 tests passed. Raster exact counterpart/order + existing atomic receipt, explicit bootstrap and exact history target. AVH4 actual paired native regression includes recovery-index prefix/tail and corrupted-sidecar fallback, pixel and record parity; no cross-store atomic multi-edit or global undo.
- Android index publication hard-link rejection verified via API36 logcat; fixed by exclusive CREATE_NEW with checksum verification and safe existing-cache atomic replacement. No source changes. Re-test pending.

## Private AMB4 single-store mixed commit (ADR-0091)
- Native 84 regressions PASS. Verified ordered pair, one target transaction without intent fsync, deferred repair until valid pair; actual Android test added. Existing AMB3 default retained; ordered layout/global history not implemented.
- Two actual 240-edit paired probes, 40K, exact four visible frames and reopen. Raster p50 4.645→3.796 / 4.295→3.284ms, p95 17.018→13.531 / 12.937→12.809ms. Vector p50 2.351→2.253 / 2.322→2.159ms, p95 6.559→5.453 / 6.086→5.280ms. Cumulative allocation ~208→195MB; intent log 19304→0 bytes. First redundant SQL readback candidate regressed, corrected. Not physical pen latency.

## Private direct full-tile brush workspace (ADR-0092)
- Native 85 regression tests passed. Tightly packed single-tile workspace borrowed synchronously; cache remains detached, complete source bytes and reopen exact, no extra retained array.
- Three actual 240 paired edits (187 single tile each). Single p50 3.057→2.948 / 3.165→2.890 / 3.354→3.009ms; p95 12.945→11.399 / 9.626→8.951 / 10.475→10.824ms. Overall p95 mixed, cumulative allocations consistently ~294→244MB; no physical latency claim.

## 2026-12-29 압축 tile prefix 복사 제거 (ADR-0093)
- 동기 staging에서 재사용 압축 버퍼의 유효 범위만 write/CRC, persistent metadata/cache에 배열 escape 없음. JVM 21 tests PASS; dense 7-tile spill·late invalid·undo/redo·exact reopen.
- 실제 60tx×3 paired, 각 31,881,345 byte exact. 누적 메모리 할당 약 32–35MB 감소; p50 0.86–1.01→0.74–0.93ms, p95 71.92–97.54→66.55–90.70ms. 실제 물리 펜 지연 아님. Android test CI 대기.

## 2026-12-29 래스터 stamp discovery 중복 렌더 제거 (ADR-0095)
- 기존 version1/2 footprint 생성·압력·기울기 근거 그대로, bounds callback 이후 discovery 전용 draw/grain/seed 생략. Native API35 23 tests PASS, 실제 240 brush edits×3 journal/reopen exact, p50 5.06–5.23→4.86–4.93ms, 누적 할당 11MB 감소. p95 변동 명시. Android 기기 CI 대기.

## 2026-12-29 고엔트로피 dense tile 빠른 저장 선택 모드 (ADR-0096)
- 기본 OFF. quota worst-case 충분할 때만 opaque high entropy sample 판정 후 zlib stored block, 기존 CRC/fsync/codec 유지. JVM 22 tests PASS; quota fallback byte exact 및 lossless reopen.
- 실제 60 tx×3 p95 68.95–89.74→12.56–24.80ms, cum allocation 24MB 내외 감소; 31.88→36.79MB 저장 +15.4%. 물리 pen 지연·Android CI·제품 적용 미검증.

## 2026-12-29 bounded stage memory 재사용 (ADR-0097)
- 동기 journal staging 전용 buffer 길이 reset, 1MiB 초과 capacity 보유 금지, close 해제, 기존 spill/CRC/fsync/rollback 불변. JVM23 tests PASS actual dense spill/late reject/shrink/reopen.
- 실제 60 tx×3 journal/reopen exact 31.88MB, 누적 할당 19–22MB 감소, p95 72.47–80.56→69.87–73.34ms, p50 변동. Android CI 대기.

## 2026-12-29 선택형 dense memory stage (ADR-0098)
- fastDenseStorage와 denseMemoryStage 둘 다 ON, quota worst-case 및 5–7 tile/5개 이상 opaque varied sample 조건일 때 <2MiB transient buffer 한 번 예약. >1MiB 비보유, 기존 file spill/CRC/fsync/rollback 불변. JVM24 PASS.
- 실제 60tx×3 dense storage 양쪽 ON exact 36.785MB, p95 12.69–20.35→8.89–14.10ms, 누적 할당 1.37–4.77MB 감소, p50 변동. 실제 S펜/Android CI 미검증.

## 2026-12-29 Android checkpoint 하드링크 안전 fallback (ADR-0099)
- CREATE_NEW no overwrite, staged payload sync→valid magic→sync, incomplete reservation 거부(빈 file 자동 초기화 금지), source 보존. JVM35 journal/managed/history PASS, native29 brush/session/journal PASS. Android app-private runtime 대기, 일반 Studio/format 불변.

## 2026-12-29 Studio Phase3 테스트 수명 정리 (ADR-0094)
- main Android CI 52418477429 XML에서 Compose @After resetMain과 late autosave delay 동시 접근 확인. 테스트 Main 정리를 Compose rule 바깥으로 이동하고 생성된 VM scope를 취소·join 후 reset. 제품 코드/검증 assertion 불변. CI 재검증 대기.

## ADR-0071 review follow-up
- Android SQLite corruption callbacks no longer delete private vector databases, including read-only identity inspection; damaged-copy byte-preservation regression added to native and device tests. CI pending.

## 2026-12-29 private deterministic stamp RNG skip (ADR-0100)
- 기본 public render 및 Pencil/Texture grain seed exact, private vector/raster deterministic brush만 unused RNG skip. Native102 PASS.
- 240 raster edits×3 exact journal/pixels cum allocation 11MB 감소; 10K actual 24pt/1000 hotspot cold 12 frames×3 exact p95 391–416→263–313ms, cum allocation 13MB 감소. 100K/10K hotspot 8 cold exact p50 1.739→1.666s, p95 2.567→2.568s (불변), cum allocation 69.6MB 감소. S펜·Android CI 미검증.

## 2026-12-29 cold canonical vector tile 병렬 파이프라인 (ADR-0101)
- 선택형(기본 OFF) 두 helper 독립 scratch, owner SQL 순차·raw page 1MiB·queue 1개/worker, 취소·join 및 canonical order publish. bound mixed opt-in 연결. 기존 warm/history/normal Studio 불변.
- 실제 10K distinct 24pt/1K hotspot cold 12 frames×3 exact p95 478–547→193–223ms, 100K/10K hotspot 8 frames×2 exact p95 2683–2693→1367–1452ms. owner alloc만 측정(총 RSS 아님), 실제 S펜 10ms 미검증.
- 최종 native API35 105 regression tests PASS, prefetch union/late cancel/warm reuse/bound mixed reopen pixel exact, AndroidTest 직접 compile PASS.

## 2026-12-29 exact durable vector tile snapshot (ADR-0102)
- 선택형 bound UUID·durable receipt·renderer ABI/SDK·SHA256, 최대32 canonical tile, stale/foreign/corrupt 거부, healthy close 저장. Native108 PASS; AndroidTest compile PASS.
- 실제 100K 24pt/10K hotspot previously rendered 4 views(16 tiles) 3회 reopen, exact pixels, full baseline 4.46–4.80s→29.89–30.25ms. 첫 복원 21–26ms, 나머지 .56–6.96ms, save47.77ms/4.19MB. 물리 pen/미표시 영역 cold 아님.
- 이전 #112 reverse 100K p95 2.54→1.53/2.73→1.35s 확인, 10K p95 first-order bias 명시. Adjacent union p95 inconsistent, full revert.

## 2026-12-29 lazy exact derived vector tile snapshot (ADR-0103)
- 선택형 v2 작은 체크섬 index + tile별 SHA256, 요청 영역만 읽기, payload 손상 tile만 재렌더, 미방문 tile 보존 및 새 sidecar index 갱신. Native API35 111 PASS; 실기기 미검증.
- 최종 실제 100K 24pt/10K hotspot 3회 reopen: 첫 7.58/9.04/8.67ms, 총 24.43/29.87/29.47ms (cold 4.70/5.38/5.07s), 12개 view 모두 exact. 앞선 동시 compile run 첫 14.39/8.06/12.02ms였으므로 항상 10ms 미만이라고 주장하지 않음. 저장22.54ms/4,195,272B, AndroidTest 직접 compile PASS.

## 2026-12-29 local edit 이후 정확한 derived tile 보존 (ADR-0104)
- 기존 same-session dirty proof가 겹치지 않는 타일만 재사용 및 새 receipt sidecar 저장. 겹침/expired/corrupt/stale는 기존 fallback. 최대 128 MRU 후보 및 4 revision memo, 32 tile/8MiB cap 유지.
- Native API35 113 PASS, direct AndroidTest compile PASS. 실제 100K distinct 24pt/10K hotspot, far append 1회 후 이전 4 view(16 tiles) 재개 exact 12/12. stale fallback 4.43–4.89s→22.62–27.25ms 전체, 최초 5.84–8.41ms, retag 32.45ms/4.19MB. 물리 스타일러스·새 영역 미검증.

## 2026-12-29 실제 수백만 벡터 획 부하 검증 (ADR-0105)
- Native API35, #115 소스: 40K 실제 24점 distinct 100만/200만, DB939.32MB/1880.38MB, count/quick_check 및 4/4 pixel parity. 200만 2만 hotspot cold p95 3831.15→2365.41ms. 밀집 최초 렌더 아직 10ms 미달.
- Bound history 실제 100만+1 stroke, undo/redo 4.89/0.84ms, 3×4 재개 exact, first 5.98–8.43ms, 전체 view 4.70–10.22ms, host peak RSS 689580KiB. 실제 물리 S펜·전체 앱/비제한 history 아님.

## 2026-12-29 선택형 무손실 compact vector payload (ADR-0106)
- 새 standalone private AVL2/AVR2만 명시 선택; V1 legacy fallback, strict CRC/length/flags/UTF8/finite/count 검증, conservative rawBytes charge. 기존 DB·일반 Studio 변경 없음.
- 100K distinct 24pt 3회 동일 source A/B, DB93,655,040→57,114,624B (39.0% 절감), append 약12–13% 개선, 8/8×3 pixel parity 및 10,075 queried records exact, DB count/quick_check. Owner-thread cumulative alloc 87–88% 감소; cold p95 mixed.
- Native119 및 추가 mixed fallback regression 통과, AndroidTest compile PASS. 대형 부하와 실제 Android CI 진행 중.
- 실제 compact 500만 distinct×24점(1.2억 좌표), 40K no-history/10K hotspot, DB2,881,253,376B, insert384.99s, COUNT/quick_check, cold pair exact4/4 p95 2633.17→1552.63ms, host child peak629664KiB. 1000만 저장량 약5.76GB는 선형 추정; 더 큰 테스트 볼륨에서 실제 검증 예정.
- 최종 stable tool-code/charge golden 및 mixed fallback 포함 Native120 PASS. 1000만 테스트용 workspace volume 실측 가능 공간 확인; 실기기 검증 아님.
