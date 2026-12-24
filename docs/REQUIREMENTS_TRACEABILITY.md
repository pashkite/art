# Artium 요구사항 추적표 (`REQUIREMENTS_TRACEABILITY.md`)

최종 갱신: 2026-12-01 (코드·콘텐츠 실사 감사 반영: F12/F16/F17/F18/F23 상태 정정)
이전 갱신: 2026-11-28 (v1.0.0-rc 통합 빌드 기준)
원칙: 실제 구현 파일, 자동 검증 결과, 실기기 필수 검증 항목을 정직하게 구분하여 기록합니다.

| ID | 요구사항 영역 | 구현 모듈 및 핵심 파일 | 자동 테스트 검증 | 완료 상태 |
|---|---|---|---|---|
| F01 | 앱 정체성·패키지(`com.pashkite.artium`)·정직한 RC 표기 | `app/build.gradle.kts`, `app/src/main/res/values/strings.xml`, `docs/KNOWN_ISSUES.md` | `assembleDebug`, `ArtiumShellTest` | 완료 (`1.0.0-rc`) |
| F02 | 멀티모듈(11모듈) Gradle 및 GitHub Actions CI | `settings.gradle.kts`, `gradle/libs.versions.toml`, `.github/workflows/android-ci.yml` | GitHub Actions CI (`lintDebug`, `testDebugUnitTest`, `:core:model:test`, `assembleDebug`) | 완료 |
| F03 | 핵심 도메인 모델·16종 `DocumentCommand`·이중 `StrokeRecord` | `core/model/src/main/kotlin/com/pashkite/artium/core/model/*` | `DocumentCommandSerializationTest`, `StrokeRecordAndCurriculumIdTest` | 완료 |
| F04 | 로컬 Room v1(14 엔티티)·DataStore·Keystore·30일 휴지통 | `core/data/src/main/kotlin/com/pashkite/artium/core/data/*` | `ArtiumDatabaseTest`, `SettingsRepositoryImplTest`, `SecretStoreImplTest`, `ProjectTrashAndCacheTest` | 완료 |
| F05 | 5탭 Material 3 적응형 셸 및 전체 화면 연동 | `app/src/main/java/com/pashkite/artium/ui/ArtiumApp.kt`, `ArtiumDestination.kt` | `ArtiumShellTest` | 완료 |
| F06 | 하이브리드 스타일러스 파이프라인·필압·기울기·호버·팜리젝션 | `core/drawing/.../input/StylusInputPipeline.kt`, `feature/studio/.../StudioCanvasView.kt` | `DrawingEngineAndVectorTest` (JVM/Robolectric) | 코드 완료 / 실기기 S펜 검증 대기 |
| F07 | 5종 타입 레이어·5종 블렌드·알파잠금·클리핑·마스크·타일 | `core/drawing/.../layer/LayerEngine.kt` | `DrawingEngineAndVectorTest` | 완료 |
| F08 | 벡터 선화 제어점 편집 및 교차점 지우개(S07-S08, B14) | `core/drawing/.../vector/VectorLineartEngine.kt` | `DrawingEngineAndVectorTest` | 완료 |
| F09 | 12종 프로 브러시·수채/유화/블렌더·팔레트·스포이트 | `core/drawing/.../brush/BrushEngine.kt` | `DrawingEngineAndVectorTest` | 완료 |
| F10 | 참조 레이어 스마트 채색·틈 닫기·선택·변형·리퀴파이·메시·HSB | `core/drawing/.../tools/SmartFillEngine.kt`, `SelectionAndDeformEngine.kt` | `DrawingEngineAndVectorTest` | 완료 |
| F11 | 도형 자동 보정(원본 보존)·대칭/원근 자·격자·확장 스케치보드 | `core/drawing/.../assist/DrawingAssistants.kt` | `DrawingEngineAndVectorTest` | 완료 |
| F12 | 200단계 Undo/Redo·원자적 저장·5+ 복구 체크포인트(B07) | `core/drawing/.../engine/DrawingEngineController.kt` | `DrawingEngineAndVectorTest` | 코드 완료 (2026-12-01, PR #4 병합 + 작업 유실 경로 4건 수정, `StudioViewModelTest` 회귀 5건) / CI·실기기 검증 대기 → `KNOWN_ISSUES` G02 |
| F13 | `.artium` ZIP(Anti-Zip-Slip/SHA-256)·PNG/JPEG/WebP/PSD | `core/drawing/.../codec/ArtiumDocumentCodec.kt` | `CodecTimelapseAndMediaTest` | 완료 |
| F14 | 편집 로그 타임랩스(T01-T08)·프라이버시 제외·H.264 MP4 | `core/drawing/.../timelapse/TimelapseEngine.kt` | `CodecTimelapseAndMediaTest` (JVM 스트리밍 파이프라인) | 코드 완료 / 실기기 MediaCodec 검증 대기 |
| F15 | 웹툰(컷/스크린톤/말풍선/세로분할)·프레임 애니메이션(GIF89a/PNG/MP4) | `core/drawing/.../media/WebtoonAndAnimationEngine.kt`, `feature/studio/.../StudioScreen.kt` | `CodecTimelapseAndMediaTest`, `StudioViewModelTest` | 완료 |
| F16 | 스튜디오 UX(초보자/전문가 즉시 전환·집중 모드·왼손 미러) | `feature/studio/.../StudioScreen.kt`, `StudioViewModel.kt` | `StudioViewModelTest` | 코드 완료 (2026-12-01, 뒤로가기 저장 후 이탈 `BackHandler`·툴바 화살표 통일) / CI·실기기 검증 대기 → `KNOWN_ISSUES` G02 |
| F17 | 300개 정규 한국어 단원·600개 실습·1500개 오프라인 시각 자산 | `core/content/src/main/assets/curriculum/*`, `CurriculumLoader.kt` | `CurriculumAndEvaluatorTest`, `validate_curriculum.py` | **미충족(진행 중)** — F01~F07·H01 120단원은 단원별 고유 이론·도해·실습·시범으로 재작성(2026-12-02, 품질 게이트에서 여덟 트랙 완전 고유 확인, F06 색 과제와 F07 명도·색 구도 과제는 `COLOR_REGIONS` 평가 — ADR-0002, H01은 직접 만든 마네킹의 구성선만 객관 평가). 나머지 180단원은 제목 치환 템플릿 → `KNOWN_ISSUES` G01 |
| F18 | 자동 콘텐츠 검증기 (300단원/600실습/DAG/SHA-256/중복) | `tools/content_validator/validate_curriculum.py` | CI 자동 실행 | 부분 구현 — 구조 검사는 완료. 콘텐츠 품질 게이트(Q1~Q4) 추가됨, 현재 콘텐츠로 **FAIL**(CI 경고로 노출, `KNOWN_ISSUES` CI-Q01) |
| F19 | 객관 기하 평가(원본 획 균일 호길이 샘플링)·안티치트·진단 | `core/content/.../ObjectiveEvaluator.kt` | `CurriculumAndEvaluatorTest` | 완료 |
| F20 | 5단계 숙련도·1/3/7/14일 간격 복습(패널티 없음)·UI01-UI04 | `core/content/.../MasteryAndSpacedRepetition.kt`, `feature/learning/*` | `CurriculumAndEvaluatorTest` | 코드 완료 (2026-12-01) — 숙련도·복습, 실습 캔버스·가이드 오버레이, 진단 10과제 실측/자가 점검/미측정 표시(`LevelDiagnosisTest`, `PracticeCanvasLogicTest`) / CI·실기기 검증 대기 → `KNOWN_ISSUES` G05, G06 |
| F21 | 크로키 15분 단계 수업(`30×6+60×4+120×4`)·108종 오프라인 풀 | `feature/practice/.../CroquisEngine.kt` | `PracticeEngineTest` | 완료 |
| F22 | 모작(트레이싱 분리 기록)·종이 스케치 촬영·보정·비교·자가 점검(B03) | `feature/practice/.../CopyStudyAndPaperSketchEngine.kt`, `PaperSketchTools.kt`, `PracticeHubScreen.kt`(종이 스케치 탭) | `PracticeEngineTest`, `PaperSketchToolsTest` | 구현(2026-12-03, 실기기 확인 대기). 2026-12-01 감사 때 '완료'였으나 종이 스케치 화면은 안내문뿐이었음 → `KNOWN_ISSUES` G12 |
| F23 | 3D 관절 마네킹(52관절·손가락 리깅 B09·20프리셋·입체 렌더, ADR-0006) | `feature/practice/.../Mannequin3DEngine.kt`, `MannequinSolidRenderer.kt`, `MannequinPoseStore.kt`, `tools/mannequin/build_mannequin.py` | `PracticeEngineTest`, `MannequinSolidRendererTest`, `MannequinPoseStoreTest` | 구현(2026-12-03, 실기기 확인 대기) — Blender 메시 + 스키닝 + 소프트웨어 렌더(명암·바닥 그림자), 회전·이동·확대, 시점·직교/원근, 빛, 관절별 회전, 포즈 저장·불러오기, PNG 저장. OpenGL ES 3.0 대신 소프트웨어 렌더 채택 → ADR-0006 |
| F22 | 모작(트레이싱 분리 기록)·종이 스케치 4점 원근 보정(B03) | `feature/practice/.../CopyStudyAndPaperSketchEngine.kt` | `PracticeEngineTest` | 완료 |
| F23 | 3D 관절 마네킹(52관절·손가락 리깅 B09·20프리셋·소프트웨어 입체 렌더, ADR-0010) | `feature/practice/.../Mannequin3DEngine.kt`, `MannequinRenderer.kt` | `PracticeEngineTest`, `MannequinKinematicsAndRenderTest` | 코드 구현(2026-12-04), 실기기 확인 대기 → `KNOWN_ISSUES` G03 |
| F23 | Studio 3D 구도 설정기(여러 인물·소품·IK·체형·카메라, ADR-0029) | `feature/practice/.../PoseScene.kt`, `PoseSceneRenderer.kt`, `feature/studio/.../PoseSceneOverlay.kt`, `PoseSceneSession.kt` | `PoseSceneTest`, `PoseSceneStudioTest` | 코드 구현(2026-12-24), 실기기 확인 대기 |
| F24 | 연습 허브(UI05/07-10/14) | `feature/practice/.../PracticeHubScreen.kt`, `PracticeViewModel.kt` | `PracticeEngineTest` | 완료 |
| F25 | 외부 자료실(105개 검증 링크·Wikimedia·SSRF/MIME/라이선스 보안) | `feature/library/.../ExternalSecurityAndCuratedLibrary.kt` | `LibrarySecurityTest` | 완료 |
| F26 | 멀티 레퍼런스 보드(PureRef형 B11·오프라인 저장) | `feature/library/.../LibraryScreen.kt` | `LibrarySecurityTest` | 완료 |
| F27 | 로컬 루브릭·선택형 AI(기본 OFF·10회/일·Keystore·폴백)·기록 | `feature/review/.../CritiqueAndAiEngine.kt`, `ReviewScreen.kt` | `CritiqueAndAiTest` | 완료 |
| F28 | 설정 및 SAF ZIP 백업/복원(비밀값 제외·원자적 롤백·UI18-19) | `feature/settings/.../SettingsScreen.kt`, `core/data/.../BackupRepositoryImpl.kt` | `BackupRepositoryImplTest` | 완료 (실기기 SAF 문서 선택기 검증 대기) |
