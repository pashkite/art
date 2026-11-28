# Artium 개발 진행 현황 (`PROGRESS.md`)

- **최종 갱신**: 2026-11-28 (Milestone 1 구현, Iteration 2 보안·안정성 강화 및 CI 녹색 검증 완료)
- **현재 버전 표기**: `1.0.0-rc` (실기기 S펜 검증 전까지 RC 유지)

## 완료된 마일스톤 및 작업
### Milestone 1 — 기반, CI, 11모듈 골격 및 핵심 계약
- [x] `.gitignore` 구성 (`.agents/`, 빌드 산출물, 키스토어/비밀값 제외 확인)
- [x] Gradle Wrapper `8.11.1` 오프라인 생성 (`gradlew`, `gradlew.bat`, `gradle-wrapper.jar`)
- [x] GitHub Actions CI 워크플로 구성 (`.github/workflows/android-ci.yml`, `.github/workflows/export-gradle-cache.yml`)
- [x] 11개 Gradle 모듈 골격 및 단방향 의존성 경계 구축 (`gradle/libs.versions.toml`, `settings.gradle.kts`, `build.gradle.kts`)
- [x] `:core:model` 구현 (순수 Kotlin JVM):
  - UUID 및 고정 커리큘럼 ID 검증기 (`F01-01`..`A05-15`, `-G`/`-I`)
  - UTC `epochMillis` 및 로컬 날짜 그룹화 (`TimeUtils`, `ClockProvider`)
  - 이중 `StrokeRecord` (`rawPoints` + `renderedPoints` 분리 보존)
  - 16종 `@Serializable` 통합 `DocumentCommand` 봉인 계층
  - `ExerciseSessionContract`, `UserSettings`, `BackupModels`, `SecretStore`, 8개 Repository 인터페이스
  - 단위 테스트 (`DocumentCommandSerializationTest`, `StrokeRecordAndCurriculumIdTest`)
- [x] `:core:data` 구현 (Android Library):
  - `ArtiumDatabase` (Room v1, `exportSchema = true`, 14개 엔티티, FK, 인덱스, 6개 DAO, `@Upsert` 적용)
  - `SettingsRepositoryImpl` (DataStore Preferences, 명세 기본값 일치)
  - `SecretStoreImpl` (Android Keystore AES-256-GCM + 테스트용 `JvmAesGcmSecretCipher`, `noBackupFilesDir` 격리)
  - 30일 소프트 삭제 휴지통 및 작품/휴지통 무손실 `clearCache()` (보호 디렉터리·심볼릭 링크 이탈 방지 가드 포함)
  - `BackupRepositoryImpl` (비밀값 제외 SAF ZIP 백업, 8 KB 스트리밍 해시·압축 I/O, Anti-Zip-Slip, `KEEP_BOTH` 보호 디렉터리 경로 격리 및 최신 `SkillProgress` 보존, 전 엔트리 1:1 SHA-256 검증·중복 엔트리 거부, 오버플로 안전 용량 검사 및 매니페스트/스냅샷 `schemaVersion` 교차 검증, 실패 시 원자적 롤백)
  - Hilt `DataModule` 바인딩 및 5개 Robolectric/JVM 테스트 스위트 (적대적 보안·회귀 테스트 5건 추가)
- [x] `:app` 5탭 Material 3 적응형 셸 구현:
  - `ArtiumApplication`, `MainActivity`, `ArtiumTheme` (Light/Dark, 중립 배경, Indigo 포인트, 14–16sp, 48dp 터치 영역)
  - `app/build.gradle.kts` 릴리스 린트 활성화 (`checkReleaseBuilds = true`, `abortOnError = true`)
  - 5개 탭(`홈`/`학습`/`연습`/`자료`/`기록`) + 홈 상단 `설정` 버튼, `WindowWidthSizeClass` 기반 하단 바 / 네비게이션 레일 전환
  - 정직한 M1 준비 중 화면 (가짜 버튼/더미 통계 없음) 및 `ArtiumShellTest`
- [x] GitHub Actions CI (`lintDebug`, `testDebugUnitTest`, `:core:model:test`, `assembleDebug`) 녹색 통과 확인 (`m1-iter2-hardening` Run `46151243493` 및 `main` 병합 CI 검증 완료)
