# 알려진 문제 및 실기기 검증 추적 (`KNOWN_ISSUES.md`)

## 2026-12-29 래스터 검증된 재열기 색인 (ADR-0088)

100K 실제 raster tx (256 active tile) cache-hit 187~190ms; cache missing/invalid full replay 16~17초, 250K cache entries/64MiB upper cap; source prefix SHA 비용은 compressed bytes에 비례. Process crash 전 cache 미작성시 full replay, hostile tamper/power loss 보장 아님. Brush+fsync host p95 10.2~10.9ms, 물리 S Pen/display 미검증. Android CI/normal Studio/global undo 미완.

## 2026-12-29 packed raster 검증 (ADR-0087)

10K actual history 6 pairs exact, 재열기 p50 1.96~2.01초; 100K 후속 미측정, 순차 전체 이력 replay 여전히 병목. Android CI/physical S Pen 미검증. Optional index 다음 단계.

## 2026-12-29 래스터 decoder/reopen (ADR-0086)

100K 실제 raster transaction (256 active tile; 전부 distinct stroke/full render 아님) 2 reopen pairs exact, host 25.12~25.51초로 여전히 느림. 누적 allocation -99.1%는 RSS가 아님. Bounded index checkpoint 필요, normal Studio/실기기/Android 신규 CI 미완.

## 2026-12-29 래스터 brush work arrays (ADR-0085)

Targeted native71, 실제 480 pairs byte exact, caller allocation ~272MB/240 감소. Host brush p95 9.19~9.31ms; AMB3 추가 내구성 포함 p95 raster10.44~10.97ms/벡터6.78~7.44ms. 물리 S Pen 표시 지연 미확인, Android CI 대기; normal Studio 미변경.

## 2026-12-29 AMB3 단일 store intent (ADR-0084)

글로벌 Undo/Redo·layout action·multi-store 원자성·checkpoint 미지원. AMJ1 1GiB 한도, 시작시 linear scan, power-loss/외부 동시 수정 보장 아님. Native70 +480 실제 mixed pairs exact. Extra fsync로 raster p95 12.11~14.34ms, vector p95 5.93~6.33ms (host, physical 아님). Android CI 대기, AMB1/2 기존 유지.

## 2026-12-29 vector output native transfer scratch (ADR-0083)

Native65/48 exact, 24회 host allocation 약15.5~15.7MB 감소. Full cold p95 329→350/349→343ms, 회귀 포함; 여전히 밀집 cold 10ms 미충족. 물리 S Pen 미확인, Android CI 대기.

## 2026-12-29 래스터 encoder scratch (ADR-0082)

Native64/480 brush pairs byte exact. 고정 ~525KiB Java workspace+zlib native, 기존 cache budget과 별도. Host 누적 allocation -22.9%; p95 10.57~11.56ms, physical input/display 미측정. Android CI 대기.

## 2026-12-29 래스터 memory staging (ADR-0081)

Native63, 실제 480 paired brush edit byte exact/reopen. 압축 payload 1MiB 초과는 디스크 spill; p95 9.16~14.17ms는 host brush/fsync만 포함, 물리 펜/화면 프레임 미측정. Android CI 대기.

## 2026-12-29 ATP3 작업 수신증 (ADR-0080)

새 bound pair에 두 독립 durable receipt가 생겼지만 cross-file intent/recovery와 global undo, checkpoint는 미완. Native62, 실제 480 paired commit exact; host 측정, 실제 펜 10ms 검증 아님. Android CI 대기. AMB1/ATP2는 이관 없이 기존 유지.

## 2026-12-29 AVH3 작업 수신증 (ADR-0079)

신규 bound vector의 durable sequence/nonce만 제공. Raster receipt·paired intent journal·global undo·실제 cross-file atomicity 미완. Native60 PASS, cloud append p95 3.87~4.21ms(물리 입력 아님), Android CI 미검증.

## 2026-12-29 혼합 Lab 연속입력 (ADR-0078)

8획/32,768점 capped 대기, 예고 없이 앱 종료하면 미저장 대기 획은 손실 가능. 순차 durable commit이며 글로벌 원자적 undo 미지원. Native59 PASS, 실제 rapid-touch CI pending. 실제 S Pen 10ms 미검증.

## 2026-12-29 부분 work clear (ADR-0077)

48/48 actual exact/native58 PASS; cold hotspot p50 217~239ms, overall p95 353~375ms. 실제 Android 신규 경로/물리 S Pen 미검증. 혼합 UI는 저장 중 입력 대기, 글로벌 undo 및 normal Studio 미완.

## 2026-12-29 좁은 cold tile 전달 (ADR-0076)

Native57, actual 48/48 exact; 24회 native read 약0.20GB. Hotspot cold p50 252~254ms, p95 510~574ms로 10ms 미충족; Android CI와 물리 S Pen 미검증.

## 2026-12-29 canonical crop native read (ADR-0075)

48/48 exact, 실제 native byte traffic 84.9% 감소. Cold 전체/far p95 일부 회귀; physical S Pen 10ms 및 Android 신규 경로 미검증. 일반 Studio 미변경.

## 2026-12-29 다수 벡터층 cold batch (ADR-0074)

48/48 실제 픽셀 동일. Hotspot cold p50 약 325~336ms, p95 약539~637ms, 전체 p95 약457~636ms. Far p95/overall p50 일부 회귀; 10ms 목표는 cold 미충족. Android CI 및 실제 S Pen 미검증.

## 2026-12-29 혼합 Lab 통합 제한 (ADR-0073)

40K debug-only 혼합 Lab은 두 층의 개별 durable edit만 지원. 통합 실행 취소/원자적 혼합 액션·checkpoint, 사용자 프로젝트 이관, production Studio 연결, 배포 및 실제 S Pen p95 10ms는 미완. 임시 preview는 단순 선이고 저장 중 입력을 받지 않는다. Native54 PASS, actual emulator UI CI pending.

## 2026-12-28 출시 안정화 후보 (ADR-0038)

구조·콘텐츠 품질 재측정에서 20/20 트랙, Q1~Q4 모두 통과(CI의 경고 예외 제거). 아래 과거 G01·CI-Q01 수치는 이 시점의 상태가 아니다. 참조 그림 384개 해시와 398개 강좌 메타데이터 구조 확인, Wellcome 이미지의 누락 라이선스 URL 6개 보완. Android 신규 회귀 테스트 CI 및 실기기 검증은 대기 중이며, 정식 서명은 아직 미설정이다.

## 2026-12-28 대형 캔버스·실제 입력 미충족 (ADR-0044~0046)

별도 debug-only 40K 래스터/벡터 선화 실험 화면의 에뮬레이터 터치·재열기 및 벡터 Undo/Redo 픽셀 복원은 확인했다. ADR-0047에서 두 격리 파일의 제한적 혼합 viewport(17 blend, opacity, mask, clipping)를 로컬 native 픽셀로 검증했으나, ADR-0050의 독립 혼합 레이아웃 파일에 순서/이름/표시/투명도/블렌드/마스크/클리핑을 영속화했으나 실제 저장소 쌍의 신원 검증, topology 변경 및 전역 undo, 일반 Studio의 변형/샘플링 브러시/출력/기존 작품 이관은 미완이다. 기존 각 변 8192/총면적 4096²/64층 한도 유지. 10M distinct 2점 기록 저장은 검증했지만 10M 기록 전체 렌더링·수만 레이어·실제 Galaxy Tab S Pen 입력→표시 p95 10ms는 미충족/미확인이다. 10K 48점 밀집 획에서 한 viewport decode 재사용 후 native cloud cold p95 285ms, warm 4.1ms(16개 화면); 분산 cold는 개선되지 않음. ADR-0048 희소 혼합 명세 1,024개(그려진 층 2개) render p95 194ms, 4,096개 p50 52.55ms/p95 538ms; 모든 층이 밀집된 문서의 성능은 미확인. ADR-0049 화면 밖 populated 벡터 512층/1,024 혼합 명세 p95 166ms, 4,096 희소 명세 p50 22.7ms/p95 150ms. 동시에 밀집된 화면의 수천 레이어 및 실제 물리 S펜은 여전히 미확인. ADR-0051 동일 실제 1,024 명세/8,376획 cloud native 2px pan p95 7.08ms(120회)로 목표 이하, 최초 프레임 약147ms, ADR-0052 국소 벡터 편집 p95 61.63ms(120회), 실제 펜·GPU·열·밀집 편집 10ms 목표는 미확인/미충족. 실제 대형 문서의 메모리·GPU·열·입력 검증 및 안전한 통합 이전에 제품 한도 상향/정식 배포 금지.

## 화면 이미지 타일 갱신 (ADR-0027)

4K 래스터 층은 쉬지 않고 이어서 Undo·Redo하면 여전히 층 전체 복사를 기다린다(ADR-0028). 마스크·클리핑·보정·글자·톤·컷 층이 있어도 바뀐 타일만 합성한다(ADR-0036, ADR-0037). 기기의 GPU 업로드를 포함한 화면 갱신 시간은 미측정이다.

보정 레이어의 값을 바꾸는 동안에는 캔버스 전체를 다시 계산한다. 3000² 커브가 JVM(4코어)에서 약 90ms여서 큰 캔버스의 슬라이더는 기기에서 끊겨 보일 수 있다(기기 미측정). 획을 그릴 때는 바뀐 타일만 계산한다.

## 활성 벡터 층 타일 버전 (ADR-0026)

벡터 캐시는 4K에서 최대 144 MiB까지 쓴다. 기기 메모리와 화면 갱신은 미측정이다.

## Undo·Redo 뒤 하위 합성본 유지 (ADR-0025 보완)

하위 층을 바꾸는 Undo·Redo는 전체를 다시 합성한다. 기기 수치는 미측정이다.

## 펜 시작 하위 합성본 (ADR-0025)

4K 하위 합성본은 64 MiB 전체 예산을 사용한다. 활성 층 재생, 복사 비용, 기기 RSS와 실제 입력 지연은 미확인이다.

## 분산 벡터 측정 준비

4K 분산·경계·장거리 획과 10만 획에서의 성능 및 메모리 사용은 미검증이다. 국소 획 측정치를 일반화하지 않는다.

## 벡터 합성 타일 (ADR-0024)

64층 국소 벡터 실험의 합성 p95는 여전히 214.1ms이고 최대 RSS는 618.1→640.5 MiB였다. 밀집 획, 마스크, 기기별 영향을 별도로 확인해야 한다.

## 혼합 문서 재검증 (ADR-0023)

재측정한 혼합 Undo p95는 11.929→13.051ms다. 복원 비용의 대부분은 래스터 경로이며 차이 원인은 미확인이다. 아래 12회 결과는 최초 관찰이다.

## 획 확정 시간 (ADR-0022)

20층 혼합 문서에서 12회 Undo 평균이 0.56→6.37ms, Redo는 1.72→3.29ms로 늘었다. 원인과 기기 영향은 미확인이다. 전체 레이어 복사와 확정 뒤 합성이 남아 있다.

## 대형 문서 미지원 (ADR-0018~0021)

실시간 하위 캐시는 마스크·클리핑·벡터·텍스트가 아래에 있으면 전체 합성으로 돌아간다. 긴 대칭 획에서 타일 재구축, 활성 레이어 임시 이미지와 전체 화면 버퍼의 피크, 기기별 입력 지연은 검증 대기다.

벡터 경계 검사는 전체 목록을 훑는다. 밀집 교차점의 선분 비교, 저장 JSON, 원시 포인트와 명령 이력, 64 MiB 캐시 초과 시 재렌더 비용이 남는다. 화면 후보 처리와 희소 다층 합성은 벤치마크 전용이다. 벡터 제어점 편집 명령은 확인했으나 Studio UI 조작은 미검증이다.

실행 취소의 비교 버퍼와 파일 교체 경로는 개선했다. 앱에는 전체 레이어 복사와 전체 픽셀 비교, 3.5초 자동 저장, 강제 종료 시 남는 임시 파일, 디코딩 전 자원 검사 부족과 백업 복원 2 GiB 한도가 남아 있다. 밀집 편집의 패치 수 증가와 원자 교체 미지원 저장소의 오류 처리를 실기기에서 확인해야 한다. 희소 체크포인트는 내부 단일 레이어 실험이다. 8K 정사각형 이상 제품 지원·강제 종료 복구·출력·기기 성능은 미검증이다. 직접 입력 제한은 각 변 8192, 총 4096² 픽셀이다.

Artium은 자동화 테스트 통과와 실기기 검증 완료를 엄격히 구분합니다.

## 1. 1.0.0-rc 실기기 발견 결함 추적 (RC2 기준)
| 항목 | 상태 | 비고 |
|---|---|---|
| [문제 1] 작품 저장·불러오기·자동 저장·PNG 갤러리 내보내기 | **자동화 테스트 통과 / 실기기 검증 대기** | `filesDir/artworks/*.artium` 저장·불러오기·3.5초 자동 저장·`MediaStore.Images` PNG 내보내기 구현 및 단위 테스트 통과. 갤럭시 탭 실기기 재검증 대기. |
| [문제 2] S펜 기울기 및 방향 브러시 표현 | **자동화 테스트 통과 / 실기기 검증 대기** | `StylusMotionExtractor`·`BrushTiltDynamics`·`StrokeRasterizer` 타원형 측면 셰이딩 및 `DEBUG` 진단 HUD 구현·합성 테스트 통과. 실제 S펜 하드웨어 검증 대기. |
| [문제 3] 타임랩스 녹화 및 MP4 갤러리 저장 | **자동화 테스트 통과 / 실기기 검증 대기** | `COLOR_FormatSurface` `MediaCodec`+`MediaMuxer`, `Mp4VideoValidator`, `MediaStore.Video` 등록 및 UI 연결 완료. 실제 갤럭시 탭 하드웨어 인코딩·재생 검증 대기. |
| [정상 1] 펜을 뗄 때 선 끝점 입력 (`ACTION_UP`) | **수정, 실기기 재확인 필요 (2026-12-24)** | Studio 캔버스가 `ACTION_UP` 좌표를 쓰지 않아, 이동 이벤트가 밀리면 획 끝이 잘렸다. 뗀 위치까지 잇도록 고쳤고 `StudioCanvasInputTest`로 확인한다. |
| [정상 2] 팜 리젝션 | **실기기 검증 완료 (회귀 테스트 유지)** | 기존 `InputFilterPolicy` 유지 및 회귀 테스트 확보. RC2 설치 후 재확인 권장. |

## 2. 개발 환경 제약 (DevBox / CI)
| 항목 | 내용 | 완화 전략 |
|---|---|---|
| KVM 미지원 (`/dev/kvm` 없음) | 로컬/CI 환경에서 하드웨어 가속 Android 에뮬레이터 계측 테스트(`connectedDebugAndroidTest`) 실행 불가 | JVM/Robolectric 단위·통합·회귀 테스트로 로직 검증 후 실기기 APK 검증으로 보완 |
| 오프라인 외부 레지스트리 제한 (DevBox) | DevBox에서는 GitHub Actions CI(`ubuntu-latest`)를 통해 정식 빌드·린트·테스트·APK 생성 수행 | 모든 PR에서 자동 CI 실행 및 `Artium-1.0.0-rc2-debug.apk` 아티팩트 제공 |

## 3. 구현·콘텐츠 미충족 항목 (2026-12-01 코드 실사 감사)
이전 문서는 아래 항목을 '완료'로 기록했으나, 코드와 번들 콘텐츠를 직접 측정한 결과 명세를 충족하지 못한다. 측정 명령은 `python3 tools/content_validator/validate_curriculum.py --quality-only`.

| ID | 영역 | 실제 상태 (측정 근거) | 위반 명세 | 해소 조건 |
|---|---|---|---|---|
| G01 | 300단원 커리큘럼 콘텐츠 (F17) | `generate_curriculum.py`가 `CURRICULUM.md`의 단원 제목을 고정 템플릿에 치환해 생성. 제목·ID·트랙 설명 제거 후 이론 본문 고유 **16/300**(285개 동일), 단계/오답 도해 기하 고유 **4/1,200**(모든 단원 STEP_1이 같은 선+사각형), 벡터 시연 획 고유 **13/300**. '1,500개 시각 자산'은 이미지가 아닌 JSON 항목 수 | PRODUCT_SPEC §0 '같은 절차를 이름만 바꾼 콘텐츠 금지', §1 '인체/전문 일러스트는 검증된 자료 또는 직접 제작 도해', '단순 텍스트와 빈 캔버스는 수업으로 세지 않는다' | 단원별 고유 이론·도해·시범 작성 후 품질 게이트 Q1~Q4 PASS. **진행: 9/20 트랙 완료(F01~F07, H01, A01; 2026-12-03)** — `authored_*.py`에 단원별 고유 이론·도해·G/I 실습 작성. H01은 직접 만든 2D 마네킹(`figure2d.py`: 머리 단위 길이와 관절 각도의 정기구학, 관절 제한 검사로 불가능한 자세 차단)과 3D 입체로 그린 도해를 쓰며, 마네킹 관절에서 정확히 계산되는 구성선(동세선·세 덩어리·골반/어깨 기울기·척추 흐름·등신 눈금·목 밑점 수직선·자세별 마네킹·몸통 비틀기 상자·단축 윤곽)만 객관 평가 29개, 실제 모델 크로키는 체크리스트(명세 §91: 자동 해부학 채점 금지). F07 구도는 지시문이 구체적 배치를 정하고(예: 수평선은 아래 삼분선, 낮 풍경은 멀수록 밝게) 그 배치를 평가: 배치 그리기 18개는 LINE_SEGMENTS, 명도·색 설계 11개는 COLOR_REGIONS(구멍 있는 영역 지원)로 객관 평가하고, 같은 주제를 다른 구도로 재구성하는 종합 실습 1개는 체크리스트. F06은 새 평가 유형 `COLOR_REGIONS`(ADR-0002: 영역별 칠한 색의 색상·채도·지각 명도와 영역 간 관계 측정, 연습 캔버스 팔레트·자유 색 선택)로 29개 색 과제를 객관 평가하고, 생성 시 예시 답이 95점 이상인지·영역 겹침이 없는지 자기 검증(실물 컬러 정물 1개는 체크리스트). F05는 `light3d.py`(평행광의 명암 경계, 그림자 쪽 면, 바닥 투영 그림자와 가림, 접촉 그림자, 반사광 영역, 하이라이트=빛·시선 중간 방향)로 빛이 정하는 **경계선**을 계산해 28개 실습을 객관 평가하고, 칠한 명도 자체는 자동 평가하지 않음(지시문에 명시, 실물 2개는 체크리스트). F04는 `solid3d.PerspectiveCamera`(핀홀 원근, 소실점, 시점 기준 보이는 면, 위·아래 기울인 3점 투시)로 정답 선을 계산해 29개 실습을 객관 평가. F03은 `solid3d.py`(실제 3D 입체의 평행 투영, 보이는/숨은 모서리, 입체 간 가림, 단면·등고선의 보이는 부분)로 정답 선을 계산해 29개 실습을 객관 평가. F02는 관찰 대상 모델(`reference`)을 캔버스에 표시하고 27개 실습을 객관 평가(외접 형태, 실루엣·대칭·반전 옮기기, 음의 공간, 보이는 윤곽, 도형 분해, 기억 재구성), 실물 관찰 3개는 과제별 체크리스트. A01(일본풍 캐릭터)은 직접 만든 애니메이션풍 머리·몸 구성(`anime2d.py`: 두개골 원 → 턱(중심에서 1.3R) → 눈선(0.15R 아래) → 눈 상자·눈꺼풀 스타일 → 머리카락 볼륨·앞머리 덩어리, 등신 차트)으로 도해와 정답선을 계산해 선 과제 16개를 객관 평가하고, 셀 채색·부드러운 채색·림라이트·배색 8개는 COLOR_REGIONS로 객관 평가, 자기 캐릭터 표정 시트·완성 일러스트 2개는 체크리스트. 품질 측정(2026-12-03): 고유 이론 139/300, 고유 도해 544/1,200, 고유 시연 140/300. 나머지 11개 트랙(165단원)은 여전히 템플릿 |
| CI-Q01 | 콘텐츠 품질 게이트 (F18) | 검증기에 Q1(이론 고유성)·Q2(도해 기하 고유성)·Q3(시범 고유성)·Q4(오답 도해≠단계 도해) 추가, 기준 각 90%. 현재 콘텐츠로 Q1·Q2·Q3 **FAIL** | CURRICULUM C05 자동 검증 | G01 해소 후 CI의 `continue-on-error` 제거하여 차단 게이트로 전환. 기준 완화 금지 |
| G02 | 작품 저장·자동 저장 (F12, F16) | **2026-12-01 코드 해소, CI·실기기 확인 대기.** PR #4(rc2)가 `.artium` 저장·불러오기·3.5초 자동 저장·`ON_STOP` 플러시를 연결했으나, 검토 결과 작업 유실 경로 4개가 있었음: ① 새 작품 생성 시 이전 작품 저장이 문서 초기화 *뒤에* 실행되어 빈 캔버스가 저장됨 ② 다른 작품(또는 같은 작품) 열기 시 미저장 편집을 저장 없이 덮어씀 ③ 뒤로가기(제스처·툴바 화살표)에 저장 처리가 없고, 화면 이탈로 `viewModelScope`가 취소되면 진행 중 저장도 중단 ④ 앱 시작 시 최근 작품 자동 복원이 사용자가 먼저 그린 획을 덮어씀. 수정: 전환 전 저장을 같은 Mutex 안에서 선행·실패 시 전환 취소, `BackHandler`+`saveBeforeExit`(저장 완료 후 이탈, 실패 시 화면 유지), 툴바 화살표를 시스템 back dispatcher로 통일, 저장 쓰기를 `NonCancellable`로 보호, 자동 복원은 손대지 않은 캔버스에만 적용. 회귀 테스트 5개 추가(`StudioViewModelTest`) | PRODUCT_SPEC §2 '뒤로가기 시 자동 저장 후 복귀', 작품 저장 오프라인 필수 | CI 통과 + 실기기에서 '그리기 → 뒤로가기 → 재진입' 내용 유지 확인 |
| G03 | 3D 마네킹 렌더링 (F23) | **2026-12-03 코드 해소(ADR-0006), CI·실기기 확인 대기.** Blender로 직접 만든 인체 메시(근육 형태, 손가락 마디, 정점 7,902·삼각형 15,200)를 선형 블렌드 스키닝으로 포즈에 맞춰 변형하고, 소프트웨어 래스터라이저로 명암·바닥 그림자·윤곽선을 그림. 비어 있던 OpenGL 렌더러는 삭제. 무릎이 앞으로, 팔꿈치가 뒤로 꺾이던 관절 방향 오류를 고치고 프리셋 값을 바로잡음(팔짱 프리셋 재작성). 화면: 한 손가락 회전, 두 손가락 이동·확대, 시점 프리셋, 직교/원근, 빛 방향·높이, 그림자 켜기/끄기, 관절 고르기(손가락 포함)와 X/Y/Z 회전, 내 포즈 저장·불러오기·지우기, 1600px PNG 저장. 한계: 큰 굽힘에서 관절 부위가 조금 가늘어짐(스키닝 방식 한계), 얼굴은 방향 표시(코·턱)만, 갤럭시 탭에서 렌더 속도 미측정 | PRODUCT_SPEC 3D 기본 | 실기기에서 조작 속도·PNG 저장 확인 |
| G04 | 테스트 커버리지 | 전체 `@Test` 42개. `:feature:learning`, `:feature:settings` 단위 테스트 0개. `:core:drawing`(약 4,200줄, 브러시·리퀴파이·메시·PSD·웹툰·애니메이션·타임랩스) 테스트 파일 2개 | AGENTS.md 단계별 관련 테스트 | 기능별 회귀 테스트 보강 |
| G05 | 학습 실습 화면에 그리기 캔버스 없음 (F20, UI04) | `LearningScreen.ExercisePracticeView`에는 지시문·가이드 단계 선택·제출 버튼만 있고 그리기 영역이 없다. 제출 시 `practiceController`의 획(항상 0개)을 평가해 모든 시도가 `EMPTY_STROKES` 0점으로 기록되고 숙련도에도 0점이 반영된다. 가이드 단계(전체/핵심 점/없음)도 화면에 그려지지 않는다 | PRODUCT_SPEC §1 '가이드 실습', UI04 '가이드 단계, 캔버스, 기준 보기, 결과 제출 및 저장' | **2026-12-01 코드 해소, CI·실기기 확인 대기.** `PracticeCanvas`(1080×1080 실습 좌표, S펜 필압·기울기·히스토리 포인트 원본 기록, 손바닥 거부, 두 손가락 시 획 취소) + 가이드 수준별 오버레이(전체: 목표 경로+핵심 점, 핵심 점만, 없음) + 되돌리기/모두 지우기/다시 하기. 빈 제출은 시도·숙련도에 기록하지 않음. 실제 경과 시간 기록(기존 120초 고정값 제거). 참고: `DrawingEngineController.undo()`는 `getAllRecordedStrokes()`에서 되돌린 획을 빼지 않으므로 실습은 이 목록을 쓰지 않음 |
| G06 | 수준 진단 점수 하드코딩 (UI01 진단) | `LearningViewModel.runDiagnosis`가 실제 측정 없이 `lineScore = 65, circleScore = 65, perspectiveScore = 60` 고정값을 추천 엔진에 넣는다. 사용자는 자신감 슬라이더와 목표 트랙만 고른다 | AGENTS.md '가짜 기능 및 점수 금지', PRODUCT_SPEC §1 진단(직선 3·원 3·상자·명암·동세·자유 과제, 미측정 표시) | **2026-12-01 코드 해소, CI·실기기 확인 대기.** 진단 10과제(직선 3·원/타원 3·상자 투시 1은 `PracticeCanvas` 획을 `ObjectiveEvaluator`로 실측, 명암·동세·자유 과제는 그린 뒤 자가 점검). 과제마다 건너뛰기, '전체 건너뛰기' 지원. 결과는 기술별 측정/자가 점검/미측정과 과제별 근거, 총합 점수 없음. 미측정은 추정값으로 채우지 않고 추천 근거에서 제외(선·원 모두 미측정이면 명세대로 기초 F01 추천). 한계: 상자 투시 평가는 각 선이 소실점·수평·수직 중 하나에 맞는지만 보므로, 상자 형태 자체의 완성도는 측정하지 않음 |
| G07 | 성인 누드 참고 자료 기본 표시 (ADR-0003) | 제품 소유자 지시로 기본 켜짐으로 변경(설정에서 끌 수 있음). 미성년·성적 자료는 수집하지 않음 | PRODUCT_SPEC §65 원안(명시적 선택 후 표시)에서 변경 | 스토어 배포 전 콘텐츠 등급 설문에 예술적 누드 포함 신고 |
| G08 | PSD 교환 (STUDIO_SPEC 교환 형식) | 2026-12-02 레이어 PSD 구현. 남은 한계: 벡터·글자 레이어는 픽셀로 저장, 그룹은 풀어서 저장, 레이어 마스크는 픽셀에 합침, 투명 잠금 미저장, 16비트·CMYK·PSB·ZIP 압축 PSD는 불러오지 못함, 큰 캔버스(예: 4096² × 레이어 10개)는 메모리 사용이 큼(레이어마다 전체 캔버스 배열). 클립 스튜디오·포토샵·이비스페인트·인피니트 페인터 실제 앱에서 열어 보는 확인은 아직 안 함(독립 파서 psd-tools로만 확인) | STUDIO_SPEC '레이어 이름·순서·투명도', 'PSD 전체 호환 주장 금지' | 실기기에서 각 앱으로 열기 확인, 메모리 측정 |
| G09 | 타임랩스 기본 녹화 (T01) | 2026-12-02 자유 그림·웹툰 기본 켜짐. **2026-12-03 일부 해소(CI·실기기 확인 대기):** 일시정지·녹화 꺼짐 동안의 편집 번호를 작품 옆 파일(`<id>.timelapse-gaps.txt`)에 저장해, 작품을 다시 열어도 그 구간은 영상에서 빠짐. 이 파일 저장이 실패해도 작품 저장은 막지 않음. 작품 영구 삭제 시 함께 삭제. 설정에 '새 자유 그림·웹툰 타임랩스 자동 녹화' 추가. 이 기능 이전에 저장된 작품은 기록이 없어 전부 녹화된 것으로 취급. **남은 것:** 학습 실습·크로키 캔버스는 타임랩스 녹화 자체가 없음(개별 ON/OFF·크로키 세션별 영상 미구현) | T01, T03 | 학습·크로키 캔버스 녹화와 세션별 영상 |
| G10 | 개인 학습용 자료 (ADR-0005) | 저장소가 아직 공개 상태라 `personalUseOnly` 자료는 넣지 않음(CI가 막음). 소유자가 비공개로 전환해야 함(이 작업 환경은 저장소 설정 변경 권한 없음). 이 자료가 든 APK는 배포 금지 | ADR-0005 | 비공개 전환 확인 후 소유자 자료 추가 |
| G11 | 단원 그림 자료 범위 | 300단원 중 133단원에 그림 있음(F01~F07, H01 + 소유자 표의 공개 라이선스 자료로 A01·A04·H02·H03 15단원 추가, 2026-12-03). 나머지 167단원은 없음. H02~H05·A02~A05·S01~S03 165단원은 단계 도해도 공통 틀(기준축→비례→명암) 그대로임. 미술관 후보 171점은 서브컬처 목표와 맞지 않아 넣지 않음. 위키미디어 원본 2점(EXT-035, EXT-038)은 요청 제한(HTTP 429)으로 아직 못 받음 | 명세 §65 | 과정별로 앱이 직접 그린 도해와 채점 기준을 작성(A01부터) + 저장소 비공개 전환 후 소유자 자료 |
| G12 | 종이 스케치 화면 (B03, F22) | **2026-12-03 코드 해소, CI·실기기 확인 대기.** 이전에는 보정 함수만 있고 화면은 안내문뿐이었는데 추적표에 '완료'로 적혀 있었음. 이제:
- 사진 고르기(권한 불필요한 사진 선택기)와 카메라 촬영(시스템 카메라 앱, 카메라 권한 선언 없음, 카메라 앱이 없으면 안내)
- 종이 자동 찾기(밝기 Otsu + 가장 큰 밝은 영역)와 네 모서리 직접 끌기(확대경)
- 원근 보정, 90° 회전, 연필 선·종이 정리
- 원본과 나란히 보기·겹쳐 보기
- 5항목 자가 점검(직접 매긴 1~5, 앱 점수 아님)과 메모
- 앱 내부 저장, 사진 앱 저장(선택), 목록·삭제

한계:
- AI 자동 평가 없음(외부 전송 없음 원칙)
- 자동 찾기는 종이가 배경보다 확실히 밝을 때만 동작(흰 책상 위 흰 종이는 직접 맞춰야 함)
- 원본 비교는 모작 원본 목록에서만 고름 | BENCHMARK B03 | 실기기 촬영·보정 확인 |
| G13 | 되돌리기 기록 메모리·타임랩스 되돌리기 반영 (F12, T03) | **2026-12-04 코드 해소, CI 통과, 실기기 확인 대기.** ① 명령마다 모든 레이어 비트맵을 깊은 복사해 되돌리기 스택에 보관 → 1080² 캔버스 200단계에 레이어 1개 약 0.93 GB, 3개 약 2.8 GB(오래 그리면 앱 종료 위험). 자동 저장도 매번 전 레이어 복사 ② 재생기가 되돌리기 마커를 무시 → 되돌린 획이 MP4에 나오고 마지막 장면이 캔버스와 다름. 마커 대상 ID가 직전 기록 항목을 가리킴, `getAllRecordedStrokes()`가 되돌린 획 포함. 수정: ADR-0008(바뀐 사각형만 저장하는 `LayerUndoHistory`, 256 MB 상한, 저장 시 복사 제거, `DocumentCommandHistory.effectiveCommands`로 재생). 회귀 테스트 `DocumentCommandHistoryTest` 5개, `UndoHistoryAndTimelapseTest` 7개 | PRODUCT_SPEC 100단계 이상 되돌리기, STUDIO_SPEC 타임랩스 최종 장면 | CI 통과 + 실기기에서 수백 획 작업 시 메모리·펜 반응 및 되돌린 획이 MP4에 없는지 확인 |
| G14 | 실시간 캔버스 성능 (F12) | **2026-12-04 코드 개선, CI 통과, 실기기 측정 대기.** ① 합성할 때마다 모든 래스터 레이어 비트맵 복사 ② 벡터 레이어는 합성할 때마다 모든 획을 다시 그림 ③ S펜 호버 위치를 `CanvasState`에 넣어 펜을 띄우기만 해도 스튜디오 화면 전체가 주사율로 재구성. 수정: ADR-0009(복사 없는 합성, 새 획만 그리는 `VectorLayerCache`, 호버를 캔버스 로컬 상태로). 회귀 테스트 `CompositorCacheTest` 3개. 실제 프레임·지연 수치는 실기기에서 아직 측정하지 않음 | 펜 반응 | 실기기에서 레이어 여러 장·긴 벡터 선화·호버 상태의 펜 반응 확인 |
| G15 | 그리기 도구 공백 (클립스튜디오·이비스 대비) | **2026-12-04 코드 구현, CI 통과, 실기기 확인 대기.** 이전 상태: 확대·이동·회전 없음, 그리는 중 실제 브러시 미표시, 레이어 삭제·순서·불투명도·병합 화면 없음, 팔레트 외 색 선택 불가, 선택·변형·필터·이미지 불러오기·그라데이션·도형·텍스트·자·레이어 PSD 없음, 웹툰·애니메이션은 캔버스와 연결되지 않음. 수정 내용: ADR-0011. 남은 한계(ADR-0011 §3): CMYK는 색 관리 없이 단순 변환, Lab PSD 미지원, 클라우드는 구글 드라이브 백업 파일 방식(ADR-0007, 실시간 동기화 아님) | UI06 스튜디오, B01~B20 | 실기기에서 제스처·펜 반응·각 도구 동작 확인 |
| G16 | 외부 강좌 카탈로그 (명세 §87) | **2026-12-06 코드·데이터 추가, CI 확인 대기.** 닷츠 후보 424개 중 원본이 열리는 398개를 자료실 "외부 강좌" 탭에 넣음(링크만, 확인일·확인 방법·무료/유료·로그인 표시). 남은 것: ① F01~F07·H01 과정에는 아직 강좌가 없음(이번 조사 범위 밖) ② 77개는 무료/유료가, 71개는 로그인 여부가 "미확인" ③ Proko 13개·John Muir Laws 13개는 사이트가 자동 요청을 막아 확인 못 해 제외 ④ 링크가 나중에 깨지는지 다시 확인하는 기능 없음(확인일만 표시) | 명세 §87 | F 과정·H01 강좌 조사, 미확인 칸 채우기, 주기적 링크 재확인 |
| G17 | 펜을 떼면 선이 바뀜 (소유자 실기기, 2026-12-16) | **2026-12-16 코드 해소, CI 대기, 실기기 확인 대기.** 원인: 확정할 때 보정을 다시 계산(끝점 당김·곡선 분할), 미리보기를 모든 레이어 위에 덧그림. 수정: ADR-0013(보인 점 그대로 저장, 활성 레이어 사본에 직접 그리고 바뀐 사각형만 재합성, '나중에 보정' 선택). 남은 한계: 문지르기·유화 붓은 그리는 동안 윤곽선만, 대칭 복사본 겹침부 1~2단계 반올림 차이 가능, 펜을 댈 때 아래 레이어 합성 1회 | 펜 반응, B01 | 실기기에서 펜을 떼기 전후 차이 없음, 큰 캔버스 첫 자국 지연 |
| G18 | AI 첨삭이 실제로 연결되지 않음 | **2026-12-16 화면에서 숨김.** 설정에서 API 키를 받고 켜게 되어 있었지만 원격 호출(`remoteInvoker`)이 연결된 적이 없어 늘 로컬 루브릭 결과로 대체됐다(가짜 기능 금지 위반). 앱에 인터넷 권한도 없다. 배포판에서 혼란을 주지 않도록 설정의 AI 카드와 평가 화면의 'AI 첨삭' 버튼을 없애고 '기기 안 점검'으로 안내. 코드(`OptionalAiCritiqueCoordinator`)는 남김 | PRODUCT_SPEC §91-92 선택형 AI | 실제로 제공하려면: 제공자 선정, 인터넷 권한·개인정보 방침 갱신, 전송 동의 화면, 실호출 테스트 |
| G19 | 연습 탭을 열면 앱이 꺼질 수 있음 | **2026-12-16 해소.** 배포 검사(에뮬레이터 monkey, API 36)에서 발견. `PracticeViewModel`의 `init`이 Main.immediate 코루틴을 시작하는데, 설정이 이미 읽혀 있으면 생성자 안에서 끝까지 실행돼 아직 만들어지지 않은 `_uiState`를 읽어 NullPointerException. 같은 형태(초기화 순서)로 `LearningViewModel`의 누드 자료 설정값이 기본값으로 덮일 수 있던 것, `StudioViewModel.framePngCache`도 함께 `init` 위로 옮김. 회귀 테스트 `PracticeViewModelInitTest` | 앱 안정성 | 배포 검사 monkey 통과 |

## 4. 마일스톤 진행 현황 (v1.0.0-rc 기준)
- M1~M6의 모든 핵심 기능(전문 드로잉 엔진, 300단원/600실습 오프라인 커리큘럼, 크로키/모작/3D 손가락 리깅 마네킹, 외부 자료실/멀티 레퍼런스 보드, 선택형 AI/기록, 설정/SAF 백업 및 `:app` 전체 화면 연동)은 코드가 존재하고 JVM/Robolectric CI를 통과하지만, 3절 G01~G04는 명세 미충족 상태다. 정식 `1.0.0` 전환에는 2절 실기기 6개 항목과 3절 미충족 항목 해소가 모두 필요하다.

## 5. 1.0.0-rc2 실기기 재검증 대기 (정식 1.0.0 출시 차단 조건)
- [ ] 갤럭시 탭 `Artium-1.0.0-rc2-debug.apk` 업데이트 설치 및 작품 저장/불러오기/자동 저장 검증
- [ ] PNG 갤러리 내보내기(`Pictures/Artium`) 및 공유 검증
- [ ] SAF ZIP 백업·복원 실기기 검증
- [ ] S펜 기울기(0°/30°/60°)·방향·필압 동시 반응 및 디버그 HUD 검증
- [ ] 타임랩스 MP4 하드웨어 인코딩 및 `Movies/Artium` 갤러리 재생·공유 검증
- [ ] `ACTION_UP` 및 팜 리젝션 회귀 재검증

## Studio 후속 수정 검증 대기

Cloud Linux에서 Android SDK가 없고 `services.gradle.org` 이름 해석 실패로 Gradle 8.11.1을 받지 못했다. `:feature:studio:testDebugUnitTest` 및 StudioPhase3Test 지정 실행은 빌드 시작 전 중단됐다. 폰·태블릿·S펜 실기기 검증도 미실행이다.

## ADR-0039 후보 (2026-12-28)
원본 파일 포맷 유지, 디코딩 전 예산/PNG/식별자/그룹 검사와 PSD 입력 길이 검증, 큰 단일 래스터의 반복 Undo/Redo 복사 재사용, 애니메이션/웹툰 단독 편집 자동저장. 새 Android 회귀 검증 대기. 저장 가능한 모든 대형 문서가 저메모리 기기에서 열리는 것은 아니며 타일 기반 디스크 저장 및 10ms 실기기 측정은 별도 과제다.

- ADR-0053: cloud 동일 viewport의 append replay p95 8.00ms는 물리 S펜 지연이 아니다. 삭제/교체/history/저널 만료에는 기존 전체 canonical tile 재생. 최초 밀집 화면, 수백만 실제 획, 전역 혼합 undo/redo, 래스터 dirty composite, 실제 기기 통합은 미검증/미구현.

- ADR-0054: 실제 120 raster 갱신에서 cloud p95 14.27ms로 10ms 미달; tile 전체를 보수적으로 다시 혼합한다. metadata/unknown history full fallback, 실제 기기 및 혼합 전역 atomic undo 미검증.

- ADR-0055: old tile cache가 있거나 투명일 때만 정확 rect 보장. Cache miss/undo·redo는 whole tile; 작은 12×12 변경 cloud p95 3.09ms와 전체 tile p95 14.27ms는 별도 workload이며 실제 S펜 속도가 아님.

- ADR-0056: recent tile 캐시 prime 후 전체 타일 재합성 p95 7.71~8.33ms이나 durable commit+render 직접 p95 10.85~11.14ms; 실제 기기 input→display 및 밀집 다층/undo 목표는 미충족.

- ADR-0057: 100K 실제 48점 벡터 기록의 반복 40회 exact history restore dense p95 9.18ms/분산5.15ms는 cached render만; 100K 최초 cold dense draw+read 약803ms. 100K 전체를 동시에 표시한 것이 아니며 cache eviction/새 branch/임의 undo 및 실제 입력 지연은 기존 fallback. #65 phone monkey navigation IllegalStateException 및 Lab launch timeout 발견, 정확한 새 raster parity는 통과. CI 재시도와 안정성 원인 검증 필요.

- ADR-0058: native packed 전송으로 100K 실제 데이터의 cached history dense p95 1.71ms 측정(저장 별도). uncached dense canonical p95 283.32ms/분산24.04ms로 10ms 미달. 실제 Android byte-layout 검증 대기.

- ADR-0059: cold sparse 그룹 union은 제한된 후보에만 적용. 최종 분산 cold p95 28.70ms, dense는 fallback 319.60ms로 10ms 미달. Dense stamp/replay와 실기기/일반 Studio 통합 남음.

- ADR-0060: 4096 specs, 101303 actual 24-point vector strokes async 제출 p95 .00556ms이나 최종 cold 화면 준비 약898ms. 일반 Studio UI 미연동, 쓰기 전 invalidation 소유자 계약·cross-file atomic 및 실제 기기 입력 검증 남음. RNG/원형 stamp fast experiment는 p95 회귀로 미채택.

- ADR-0061: 4096 specs/101303 actual records spatial admission p95 5.43ms이나 전체 cold p95 301.80ms; tail 개선 없음, 개별 source raster/composite 및 밀집 brush 비용 남음. 기존 store index 자동 migration 하지 않음.

- ADR-0062: tight source bitmap crop preserves exact pixels; mask/clipping still full viewport; cumulative source output pixels are not peak memory. Full cold mixed p95 255.48ms remains above10ms, physical S Pen and ordinary Studio integration not verified.

- ADR-0063: painted coverage 기반 tile render 수 11783→809 및 far cold median 일관 감소; 전체 cold p95는 반복에서 193.12ms, dense p95 개선 불확실. Mask/clipping full fallback, hardware input and product limits remain unverified.

- ADR-0064: shared vector scratch actual cold p95 153.61~155.64ms (far 61.40~77.83ms) 개선했으나 10ms 미달. Scratch allocation count is not peak memory, no ordinary Studio/hardware input claim.

- ADR-0065: 마스크 있는 비클리핑 벡터도 exact tight crop; 실제 4096 specs/101303 strokes masked cold p95 176.66~181.37ms, dense 200.19~206.71ms로 10ms 미달. Clipping full fallback; mask read count는 RSS가 아님. 실제 S Pen/일반 Studio 미검증.

- ADR-0066: 실제 clipping 4096 specs/100862 strokes cold p95 198.53~201.21ms, near 211.87~235.12ms로 10ms 미달. Viewport rectangle crop은 정확한 픽셀 테스트 검증, 모든 레이어가 한 화면에 밀집된 상황/실제 GPU·S Pen 미검증. 기존 제품 한도 유지.

- ADR-0067: 1000 populated hotspot layers 반복 near median 13.52~14.62ms, p95 55.08~64.53ms. Fresh cold near median626ms, 전체 p95 835.99ms(이전751.44ms 대비 회귀). Far 반복 median 일부 악화, cache weight는 추정값이지 RSS 아님. 물리 입력 및 일반 Studio 통합 미완.

- ADR-0068: same-state disjoint cached revisit p95 1.14~1.58ms는 캐시 히트/복사만 해당. First four unseen view p95 376~403ms(4개 표본), 수정/미방문 프레임·실제 S펜 지연 10ms 미충족/미측정. 4MiB packed cap, 일반 Studio 미연동.

- ADR-0069: 다른 화면의 변경과 무관한 revisit p95 6.89~7.13ms, edited-view p95 35.18~49.13ms. Cold 포함 p95 321~358ms로 기존 대비 개선 없음. Durable edit 시간 별도, 물리 입력 및 normal Studio integration 미검증.

- ADR-0070: unaffected frame revision-proof p95 3.54~4.37ms, edited view p95 30.95~46.72ms(두 번째 반복 회귀). Cold 전체 p95 약278~291ms, 실제 device pen/ordinary Studio 미검증.

- ADR-0071: bound store UUID primitive만 구현. 두 저장소의 pair ownership/binding manifest, cross-file durable transaction/undo/checkpoint와 debug UI 미완. Bound mixed compositor는 fail closed. 기존 파일·제품 한도 유지.

- ADR-0072: bound pair identity/manifest와 worker owner 구현. 동일 UUID의 이전 snapshot 혼입은 global transaction revision protocol 없이는 검증 불가; 파일간 atomic edit/undo 및 paired checkpoint, normal Studio/UI/실제 S Pen 미완. 일반 제품 한도 유지.

- AVH4 is an isolated ordered receipt primitive only; mixed ATP4/AMB4, global history, layout ordering and physical pen latency are not verified. The extra SQLite metadata has measurable standalone cost.

- ATP4/AVH4 ordered pair primitive is not a coordinated editor yet; no normal Studio migration or cross-store transactional guarantee. Physical pen latency still requires hardware.

- AMB4 is an opt-in isolated worker; global undo/redo and layout changes disabled. Host raster commit p95 remains above 10ms; no physical pen/display guarantee.

- Direct full-tile brush path lowers cumulative allocation and median, but mixed-workload p95 varies; real Android and physical pen latency remain unverified.

- ADR-0093: actual dense 7-tile synchronous durable transactions remain far above 10ms (p95 66–91ms); compressed prefix copy removal lowers cumulative allocation without changing bytes. Physical pen latency not measured.

- ADR-0095: exact bounds-only discovery improves median in native raster brush workload; p95 varied (11.36–13.57ms), not physical pen or arbitrary dense canvas.

- ADR-0096: dense stored-zlib experimental opt-in only (default legacy encoder). Actual random-dense p95 12.56–24.80ms, file +15.4%; heuristic may inflate other patterns further. Quota worst-case guarded, physical S펜 and product integration unverified.

- ADR-0097: retained stage capacity <=1MiB/store (additional retained memory); cumulative alloc decreases ~19–22MB across 60 tx, p50 varies; dense CPU compression remains >10ms, actual S펜 separate.

- ADR-0098: dual opt-in dense stage transient buffer <2MiB; actual paired p95 8.89–14.10ms but not always <=10ms, default disabled and no physical S펜 validation.

- ADR-0099: exclusive checkpoint fallback on denied hard links uses invalid magic until full payload synced; interrupted destination may remain invalid and needs a new path, source unchanged. Android actual runtime CI pending; directory-entry power loss not guaranteed.

- ADR-0100: private deterministic seed skip reduces allocation, actual 100K/10K hotspot cold p95 ~2.57s unchanged; not universal speedup or physical pen. Dense cold render remains major bottleneck.

- ADR-0101: opt-in two cold vector workers reduce 100K/10K hotspot cold p95 to ~1.37–1.45s, still far above 10ms. Additional scratch and bounded pages; actual device memory/latency unverified, normal mode unchanged.

- ADR-0102: derived exact receipt snapshot optional/default OFF, <=8MiB raw retained file. Already-painted 16 tiles loaded collectively, first restore 21–26ms, subsequent 0.56–6.96ms; unseen cold tiles and physical S펜 remain separate; hostile direct DB modification outside receipt proof.

- ADR-0103: 선택형 derived snapshot v2는 요청 tile만 읽고 검증한다. 기존 v1은 원본 artwork 변경 없이 재생성된다. 미캐시 영역, 물리 S펜은 별도이며 32 tile 한도는 변하지 않는다.

- ADR-0104: 영속 derived tile 보존은 같은 열린 source session에서 갱신 전 receipt 검증 및 bounded dirty proof가 있을 때만 가능. 오래된 receipt로 직접 다시 열거나 proof 만료 시 cold fallback. 일반 Studio 미적용.

- ADR-0105: 200만 distinct 24점 저장/밀집 4 frame 검증, 100만 bound history 검증. 1000만×24점/물리 S펜/전체 app·많은 레이어 테스트는 미충족, cold p95 여전히 초 단위.

- ADR-0106: lossless compact mode는 새 standalone no-history lineart만, 기존 파일 기본형과 bound history 미적용. 실제 100K cold tail mixed; 39% 저장·87–88% 누적 owner allocation 감소는 실기기 RSS/펜 입력과 다름.

- ADR-0118: release 태블릿 Monkey seed9090 및 seed4242에서 별도 input-dispatch ANR 발생. 첫 재실행은 통과했지만 원인 미확정. 반복 증상에 대한 앱 스택 진단을 먼저 수행하고 회귀 검증 전 #111 이후 병합 보류.

- ADR-0118 후속: 진단 head의 동일 tablet Monkey 총 24,000회 통과는 재현하지 못한 결과이며 원인 수정이 아님. 자료실 cold 이미지 decode의 UI thread 실행에 대한 독립 측정 대기.

- ADR-0118 고정 UI 첫 실행은 스크롤 검증 실패(ANR/FATAL 없음); cold startup 프레임 지연 관측, 원인 미확정. 별도 재현 계속.

- ADR-0119: stream/IO 후보 host exact parity와 할당 감소 확인, 최초 JIT parse 시간 증가 가능. Android startup 및 ANR 근본 원인/실기기 측정 미완료.

- ADR-0120: grid/detail cold decode background 후보 host parity 및 Android CI/고정 UI 성공. 동일 runner 비교 frame p95 중앙값 불변. 다른 화면 동기 decode 남음. 기존 ANR 원인과 물리 S Pen 목표 미확정.

- ADR-0121: board per-card lazy 후보 CI 5개 성공 및 uncached app test task 성공(개별 XML 미확인). 전체 board JSON 로딩 및 id 중복 검사 O(n)은 남음. 실제 장시간 대형 보드/ANR 원인 및 실기기 지연 미확정.

- ADR-0122: 동일 runner paired 비교 12 cold/96 scroll/48 detail 성공, grid elapsed median 81.795→76.72s, per-cycle frame p95 median 250→250ms, 높은 jank와 순서 효과. 실제 별도 targeted cold startup 최대 6406ms. ANR 이후 원래 Monkey 96K 성공은 원인 해결 증거 아님. 임시 CI job 제거, 기존 release gate 복원 후 재검증. 병합 보류 및 물리 S Pen 미확인.

- ADR-0123: manifest/홈 및 lesson thumbnail candidate host parity 성공, Android native/실제 화면 대기. Async completion까지 기존 fallback, 다른 sync callers 남음. 108K 이후에도 ANR 원인 미확정. 물리 S Pen 미검증.

- ADR-0124: cold 자료실 진입 및 레슨 reference IO 분리 후보 CI 대기. 다른 동기 Course/Practice load 남음. 120K 원래 Monkey 성공 후에도 ANR 원인 미확정, 실제 펜 별도.

- ADR-0125: 강좌/비시간제 연습 후보 host course exact 확인, Android CI/실제 화면 대기. 시간제 croquis active pose 동기 decode 및 타이머 준비성 남음. 132K 기존 Monkey 통과 후에도 ANR 원인 미확정, 물리 S Pen 미검증.

- ADR-0125 verified 2027-01-02: actual Android/Device/Release/screenshots and untimed UI passed; 144K original tablet Monkey events after ANR without recurrence are not proof of root-cause repair. Physical S Pen and dense frame performance unresolved.

## 2027-01-02 잔여 ANR 위험 / 개발용 main 한정 통합 결정

두 실제 tablet input-dispatch ANR (seed9090, seed4242)의 근본 원인은 미확정이다. 최신 #111 3759119a9fe2723ea48ce383e0b0e0eeaed17173에서 Android/Device/Release/UI/push CI 5개 모두 성공, 기존 tablet Monkey 누적 144K 무재발은 해결 증거가 아니다. 실제 target UI frame p95 300ms, GPU 측정 제한과 높은 에뮬레이터 jank; 물리 S Pen 10ms 미확정. 소유자는 이 잔여 위험 기록 후 검증된 개발용 main 단계별 병합만 승인했다. 정식 배포 금지, 신규 ANR/회귀 시 중단 및 진단, 기존 테스트/추적 유지. 기존 문서의 병합 보류 문구는 위 조건부 결정으로 대체하나 문제 해결 표시는 하지 않는다.

- ADR-0122 review repair: paired summary previously counted the separate rapid launch. Numbered startup extraction fix tested against actual successful diagnostic output and malformed fixtures. No new paired emulator run; ANR cause and physical latency unresolved.
