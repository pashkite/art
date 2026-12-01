# Artium 테스트 결과 보고서 (`TEST_REPORT.md`)

- **대상 버전**: `1.0.0-rc` (패키지명 `com.pashkite.artium`)
- **검증 환경**: GitHub Actions `ubuntu-latest` (JDK 21 Temurin, Gradle 8.11.1, AGP 8.10.1, compileSdk 35, Robolectric 4.14.1) + Python 3.12 콘텐츠 검증기
- **중요 구분**: 아래 자동 테스트는 모두 JVM/Robolectric 및 CI APK 빌드 기준이며, **실기기 S펜·하드웨어 MediaCodec·실제 SAF 문서 선택기 검증은 미실행(대기)**으로 정직하게 분리 표기합니다.

## 1. 자동 검증 실행 명령
1. `python3 tools/content_validator/validate_curriculum.py --structure-only`
   - 결과: **PASS** (300단원, 600 고유 실습, 320 기술, 300 벡터 시연, 1,200 도해, 1,500 SHA-256 매니페스트, 비순환 선수 DAG) — 개수·ID·참조 무결성만 검사
1-1. `python3 -m unittest discover -s tools/content_validator -p 'test_*.py'` (2026-12-01 추가)
   - 결과: **PASS** 5/5 (로컬 Python 3, CI에서도 실행)
1-2. `python3 tools/content_validator/validate_curriculum.py --quality-only` (2026-12-01 추가)
   - 결과: **FAIL** (종료코드 2) — 이론 고유 16/300, 도해 기하 고유 4/1,200, 시범 고유 13/300 (기준 각 90%). CI에서 경고로 노출, `KNOWN_ISSUES` G01/CI-Q01
2. `./gradlew --no-daemon --stacktrace lintDebug testDebugUnitTest :core:model:test assembleDebug`
   - 범위: 전 11개 모듈 컴파일, Android Lint, 단위/통합/UI 테스트, `app-debug.apk` 및 SHA-256 생성

## 2. 모듈별 테스트 스위트 현황
| 모듈 | 테스트 클래스 | 검증 항목 | 환경 |
|---|---|---|---|
| `:core:model` | `DocumentCommandSerializationTest`, `StrokeRecordAndCurriculumIdTest` | 16종 `DocumentCommand` JSON 직렬화, 고정 커리큘럼 ID, 이중 `StrokeRecord` | JVM |
| `:core:data` | `ArtiumDatabaseTest`, `SettingsRepositoryImplTest`, `SecretStoreImplTest`, `ProjectTrashAndCacheTest`, `BackupRepositoryImplTest` | Room 14테이블, DataStore 기본값, AES-256-GCM 암호화, 30일 휴지통/캐시 격리, SAF ZIP 백업·복원·Anti-Zip-Slip·롤백 | Robolectric |
| `:core:drawing` | `DrawingEngineAndVectorTest`, `CodecTimelapseAndMediaTest` | 뷰포트/팜리젝션/필압/안정화, 벡터 교차점 지우개, 스마트 채색(틈 닫기), 100+ Undo/Redo, 체크포인트/복사복원, `.artium` ZIP, PSD 입출력, 타임랩스 프라이버시/최종정지, 웹툰 세로분할, 애니메이션 GIF89a | Robolectric |
| `:core:content` | `CurriculumAndEvaluatorTest` | 300단원/600실습/1500자산 로딩, 객관 기하 평가(직선/원/`RUBRIC_ONLY` null), 1/3/7/14일 간격 복습(스트릭 패널티 없음) | Robolectric |
| `:feature:studio` | `StudioViewModelTest` | 초보자/전문가 즉시 전환 시 캔버스 보존, 집중 모드, 레이어/웹툰/애니메이션 상태 | Robolectric |
| `:feature:practice` | `PracticeEngineTest` | 108종 착의 크로키, 15분 단계 수업(900초), 백그라운드 일시정지, 모작 트레이싱 분리, 종이 스케치 4점 원근 보정, 3D 마네킹 52관절(손가락) 및 20프리셋 | Robolectric |
| `:feature:library` | `LibrarySecurityTest` | 105개 큐레이션 링크, SSRF 사설IP/로컬호스트/비HTTPS 차단, MIME/용량/라이선스 허용 목록 | JVM |
| `:feature:review` | `CritiqueAndAiTest` | 선택형 AI 기본 OFF, 10회/일 할당량 초과 로컬 폴백, 엄격한 JSON 스키마 파싱, EXIF 제거 다운스케일 | Robolectric |
| `:app` | `ArtiumShellTest` | 스마트폰 하단바 / 태블릿 네비게이션 레일, 5탭·스튜디오·설정 화면 이동 | Robolectric |

## 3. 실기기 검증 대기 항목 (미실행 — `1.0.0` 정식 전환 필수 조건)
- Galaxy S26 Ultra / Galaxy Tab S9 Ultra 실제 S펜 필압·기울기·호버링·팜 리젝션·120Hz 입력 지연
- 대용량 캔버스(4096px+, 16+ 레이어) 실기기 메모리·발열·프레임 유지
- 하드웨어 MediaCodec H.264 720p/1080p(및 조건부 4K) 타임랩스 MP4 실기기 인코딩/재생
- 실제 안드로이드 SAF 문서 선택기 대용량 ZIP 백업/복원
