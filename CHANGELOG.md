# Changelog

## [Unreleased] - 2026-12-01
### Added
- `validate_curriculum.py` 콘텐츠 품질 게이트 Q1~Q4(이론·도해·시범 고유성, 오답≠단계 도해)와 `--structure-only`/`--quality-only` 모드, 검증기 단위 테스트.
### Changed
- CI: 구조 검증과 검증기 테스트는 차단, 품질 게이트는 알려진 실패(CI-Q01)로 경고 노출.
### Added
- 학습 실습 캔버스(필압·기울기 원본 기록, 가이드 3단계 오버레이, 되돌리기/지우기/다시 하기).
- 새 작품 캔버스 크기: 프리셋 7종 + 사용자 지정 가로×세로(px) 입력과 검증.
### Fixed (진단)
- 수준 진단이 고정 점수(65/65/60)를 쓰던 문제: 10과제 실측·자가 점검·건너뛰기로 교체, 기술별 근거와 미측정을 표시.
### Fixed (학습 기록)
- 그리기 영역이 없어 모든 실습 제출이 0점으로 기록되던 문제. 빈 제출은 기록하지 않고, 실습 시간은 고정 120초 대신 실제 경과 시간을 기록.
### Changed (커리큘럼 F05)
- F05 빛과 명암 15단원 재작성: 평행광으로 계산한 명암 경계·그림자 쪽 면·투영/접촉 그림자·반사광·하이라이트 경계를 객관 실습 28개로 평가, 실물 관찰 체크리스트 2개. 명도 자체는 자가 점검.
### Fixed (커리큘럼 F04 리뷰)
- F04-07-I 분할선 축 반전, F04-13 반사선이 실제 물체를 뚫고 보이던 문제, F04-10-G 채점 대상에 상자가 포함돼 만점 불가, F04-14-I 기준 자세 미제공.
### Changed (커리큘럼 F04)
- F04 원근법 15단원 재작성: 원근 카메라로 계산한 정답 선(소실점·눈높이·3점 투시·반사·단축)으로 객관 실습 29개, 장면 창작 체크리스트 1개.
### Changed (커리큘럼 F03)
- F03 입체와 공간 15단원 재작성: 실제 3D 입체에서 계산한 정답 선(보이는/숨은 모서리, 가림, 단면·등고선)으로 객관 실습 29개, 입체 창작 체크리스트 1개.
### Fixed (PR #5 리뷰)
- 타임랩스/애니메이션 MP4: OpenGL ES(EGL) 입력 렌더와 프레임 타임스탬프, 1080p를 1072로 줄이던 정렬 오류, 일시정지 구간 편집이 영상에 들어가던 문제, 취소 시 임시 파일 잔존.
- 다른 이름으로 저장 중 편집 유실, 휴지통 작품이 저장으로 복원되던 문제, 비활성 작품 이름 변경이 파일에 반영되지 않던 문제, 스마트 채우기·제스처 Undo 후 자동 저장 누락, 실습 캔버스에서 펜 사용 후 손가락 입력이 계속 막히던 문제.
### Changed (커리큘럼 F02)
- F02 관찰과 형태 15단원 재작성: 관찰 모델을 캔버스에 표시하는 객관 실습 27개와 과제별 체크리스트 실물 관찰 3개.
- 실습 캔버스에 관찰 모델 표시, 기억 과제 모드, 좌우 반전 보기 추가. 루브릭 평가는 과제별 체크리스트를 표시.
### Changed (커리큘럼 F01)
- F01 선과 도형 15단원을 단원별 고유 이론·도해 60개·G/I 실습 30개·시범으로 재작성. 도해 프리미티브(POLYLINE·DOT·ARROW·점선·굵기) 추가, 렌더러 균일 스케일.
- 평가기 `geom-eval-1.1.0`: 다중/3차 곡선 경로와 커버리지, 회전 타원, 필압 순서 판정.
### Fixed (작품 저장 안전성, rc2 위 수정)
- 새 작품 생성 시 이전 작품 대신 빈 캔버스가 저장되던 경쟁 조건, 작품 열기 시 미저장 편집 덮어쓰기, 뒤로가기 시 저장 누락·취소, 시작 시 자동 복원이 먼저 그린 획을 덮어쓰던 문제 수정.
### Fixed (문서 정확성)
- 추적표 F12/F16/F17/F18/F23을 실제 상태(부분 구현/미충족)로 정정, `KNOWN_ISSUES` 3절 G01~G04 신설. 1.0.0-rc 항목의 '300단원 콘텐츠'·'OpenGL ES 3.0 렌더러' 기술은 `KNOWN_ISSUES` 기준으로 읽어야 함.

## [1.0.0-rc2] - 2026-11-29
### Fixed (갤럭시 탭 + S펜 실기기 테스트 기반 결함 수정)
- **작품 저장·불러오기·자동 저장·PNG 내보내기**:
  - `filesDir/artworks/<id>.artium` 경로에 다중 레이어·메타데이터·썸네일을 원자적으로 저장하고 다시 열어 편집할 수 있도록 `DrawingEngineController`·`StudioViewModel`·`StudioScreen` 연동 완료(SAF ZIP 백업/복원과 100% 호환).
  - 편집 후 3.5초 디바운스 Mutex 백그라운드 자동 저장, `ON_STOP` 백그라운드 플러시, 앱 재실행 시 최근 작품 자동 복원 구현.
  - Android 10+ `MediaStore.Images`(`Pictures/Artium`, `IS_PENDING`, 실패 시 정리) 기반 PNG 내보내기(흰 배경/투명 배경 선택, 갤러리 보기·공유 지원) 구현.
- **S펜 기울기 및 방향 브러시 표현**:
  - `StylusMotionExtractor`에 `InputDevice.getMotionRange()` 축 지원 판별, 히스토리컬+현재 `AXIS_TILT`/`AXIS_ORIENTATION` 수집, `NaN`/무한대 방어, 캔버스 회전 보정 추가.
  - `BrushTiltDynamics` 및 `StrokeRasterizer` 확장으로 연필·목탄·마커·붓·수채·유화 브러시에서 기울기·방향에 따른 타원형 측면 자국 및 농도/질감 변화 구현(기존 `ACTION_UP` 종료 처리 및 팜 리젝션 로직 보호).
  - 디버그 빌드 전용(`BuildConfig.DEBUG`) S펜 실시간 기울기·방향·필압 진단 HUD 추가.
- **타임랩스 녹화 및 H.264 MP4 갤러리 저장**:
  - `Mp4VideoEncoder`를 기기 호환성이 높은 `COLOR_FormatSurface` + `createInputSurface()` + 16px 정렬 + `BUFFER_FLAG_CODEC_CONFIG` 필터링 방식으로 안정화.
  - `Mp4VideoValidator`(`MediaExtractor`/`MediaMetadataRetriever`) 유효성 검증 후 `MediaStore.Video`(`Movies/Artium`)에 MP4 등록 및 즉시 재생/공유 버튼 제공.

## [1.0.0-rc] - 2026-11-28
### Added
- **M1 기반·데이터**: 11개 멀티모듈 Android 프로젝트(`com.pashkite.artium`), GitHub Actions CI, `:core:model` 16종 `DocumentCommand` 및 이중 `StrokeRecord`, `:core:data` Room v1(14 엔티티), DataStore, Android Keystore AES-256-GCM 비밀 저장소, 30일 휴지통, Anti-Zip-Slip/SHA-256/원자적 롤백 지원 SAF ZIP 백업·복원.
- **M2 전문 드로잉·스튜디오**: `:core:drawing` 스타일러스 입력 파이프라인, 5종 타입 레이어·5종 블렌드 모드·클리핑/알파잠금/마스크, 벡터 선화 제어점 편집 및 교차점 지우개, 12종 프로 브러시·수채/유화/블렌더, 참조 레이어 스마트 채색(틈 닫기·확장·올가미), 선택/변형/리퀴파이/메시/HSB, 도형 자동 보정(원본 보존)·대칭/원근 가이드·확장 스케치보드, 200단계 Undo/Redo, 5+ 복구 체크포인트(복사 복원), `.artium` ZIP & PSD 입출력, 편집 로그 타임랩스(T01-T08, 프라이버시 제외, 스트리밍 H.264 MP4), 웹툰(컷/스크린톤/말풍선/세로 분할), 독립 프레임 애니메이션(어니언 스킨/PNG/GIF89a/MP4), `:feature:studio` UI(UI06/17/20).
- **M3 커리큘럼·학습**: 20트랙 × 15단원 = 300개 정규 한국어 단원, 600개 고유 실습 과제(`-G`/`-I`), 300개 플레이어블 벡터 획 시연, 1,200개 단계/오답 도해, SHA-256 자산 매니페스트, `tools/content_validator/validate_curriculum.py` 자동 검증기, `ObjectiveEvaluator` 객관 기하 평가(원본 획 기준, 창작 `RUBRIC_ONLY` null 점수), 5단계 숙련도 및 1/3/7/14일 간격 복습(스트릭 패널티 없음), `:feature:learning` UI(UI01-UI04).
- **M4 연습·3D**: `:feature:practice` 108종 오프라인 착의 크로키 풀 및 15분 단계 수업(`30s×6+60s×4+120s×4`), 모작(트레이싱 분리 기록), 종이 스케치 4점 원근 보정(B03), 52관절(손가락 리깅 포함) 3D 인체 마네킹 + 20 프리셋 + OpenGL ES 3.0 렌더러.
- **M5 외부 자료실·AI·설정**: `:feature:library` 105개 라이선스 명시 큐레이션 링크, Wikimedia Commons API, SSRF/MIME/용량/라이선스 보안 검증, PureRef형 멀티 레퍼런스 보드(B11); `:feature:review` 오프라인 자가 점검 루브릭, 선택형 AI(기본 OFF, 10회/일 한도, Keystore, EXIF 제거, 로컬 폴백), 학습 기록; `:feature:settings` 전체 설정 및 SAF 백업/복원 UI.
- **M6 통합·문서**: `:app` 5탭 + 스튜디오 + 설정 전체 실구현 화면 연동, 요구사항 추적표·테스트 보고서·콘텐츠 출처·서드파티 고지 작성.

### Notes
- Galaxy S26 Ultra / Galaxy Tab S9 Ultra 실기기 S펜·MediaCodec·SAF 검증 전까지 정직한 릴리스 원칙에 따라 `1.0.0-rc` 표기를 유지합니다.
