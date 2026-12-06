# Artium 개발 진행 현황 (`PROGRESS.md`)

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
