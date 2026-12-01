# Artium 테스트 결과 보고서 (`TEST_REPORT.md`)

- **테스트 날짜**: 2026-11-29
- **대상 버전**: `1.0.0-rc2` (`versionCode = 2`, 패키지 `com.pashkite.artium`)
- **검증 환경**: GitHub Actions `ubuntu-latest` (JDK 21 Temurin, Gradle 8.11.1, AGP 8.10.1, compileSdk 35, minSdk 29, Robolectric 4.14.1) + Python 3.12 콘텐츠 검증기
- **중요 구분**: JVM/Robolectric 자동화 테스트 결과(`PASS`)와 실제 갤럭시 탭/S펜 하드웨어 검증 필요 항목(`DEVICE VERIFICATION REQUIRED`) 및 에뮬레이터 부재로 미실행된 계측 테스트(`BLOCKED`)를 정직하게 구분합니다.

## 1. 실행 명령 및 상태 요약
| 검증 항목 | 실행 명령 / 도구 | 상태 |
|---|---|---|
| 300단원/600실습 콘텐츠 구조 검증 | `python3 tools/content_validator/validate_curriculum.py --structure-only` | **PASS** (개수·ID·참조 무결성만) |
| 콘텐츠 검증기 단위 테스트 (2026-12-01) | `python3 -m unittest discover -s tools/content_validator -p 'test_*.py'` | **PASS** 5/5 |
| 콘텐츠 품질 게이트 Q1~Q4 (2026-12-01) | `python3 tools/content_validator/validate_curriculum.py --quality-only` | **FAIL** — 이론 고유 16/300, 도해 4/1,200, 시범 13/300 (기준 90%). CI 경고, `KNOWN_ISSUES` G01/CI-Q01 |
| 전 11개 모듈 단위/통합/회귀 테스트 | `./gradlew --no-daemon --stacktrace testDebugUnitTest :core:model:test` | **PASS** (GitHub Actions CI) |
| Android Lint 정적 검사 | `./gradlew --no-daemon --stacktrace lintDebug` | **PASS** (GitHub Actions CI) |
| 디버그 APK 빌드 (`Artium-1.0.0-rc2-debug.apk`) | `./gradlew --no-daemon --stacktrace assembleDebug` | **PASS** (GitHub Actions CI) |
| Android 계측 테스트 (`connectedDebugAndroidTest`) | 하드웨어 가속 에뮬레이터(`/dev/kvm`) 및 실기기 미연결 | **BLOCKED** (환경 제약) |
| 갤럭시 탭 + S펜 실기기 검증 (기울기·MediaCodec MP4·MediaStore·SAF) | 실기기 설치 후 재검증 필요 | **DEVICE VERIFICATION REQUIRED** |

## 2. 문제별 RC2 자동화 테스트 내역
- **작품 저장·불러오기·자동 저장·PNG 투명/불투명 합성**: `GalleryExportAndPersistenceTest`, `StudioViewModelTest` (`PASS`)
  - 다중 레이어(벡터/래스터/숨김/불투명도/블렌드 모드) `.artium` 저장·복원 일치, `artworks/` 경로 저장(SAF ZIP 호환), 썸네일 생성, 다른 이름으로 저장, 이름 변경, 투명 배경 PNG 합성 검증.
- **SAF ZIP 백업·복원·보안**: `BackupRepositoryImplTest` (`PASS`)
  - Anti-Zip-Slip, SHA-256 검증, 손상 ZIP/미래 스키마 거부, 실패 시 원자적 롤백, 비밀값 제외 검증.
- **S펜 기울기·방향·히스토리컬 포인트 & 정상 기능 회귀**: `StylusTiltAndRegressionTest` (`PASS`)
  - `MotionEvent` `AXIS_TILT`·`AXIS_ORIENTATION`·`AXIS_PRESSURE`·히스토리컬 포인트 시간순 추출, `tilt == 0` 지원 기기 판별, `NaN`/무한대 정규화, 0°/30°/60° 연필 브러시 풋프린트 확대·타원형 회전 비교, G펜 비지원 유지, `ACTION_UP` 끝점 보존 및 팜 리젝션 회귀 통과.
- **타임랩스 녹화 및 MP4 검증**: `CodecTimelapseAndMediaTest`, `GalleryExportAndPersistenceTest`, `StudioViewModelTest` (`PASS`)
  - 녹화 상태 머신(`IDLE`→`RECORDING`→`PAUSED`→`CANCELLED`), T03 프라이버시(참고/비공개 레이어 제외), 1.5초 최종 정지 프레임, `Mp4VideoValidator`의 미존재/0바이트/손상 파일 거부 검증.
  - 실제 하드웨어 `MediaCodec` H.264 `COLOR_FormatSurface` 인코딩 및 갤럭시 갤러리 재생은 **DEVICE VERIFICATION REQUIRED**.
