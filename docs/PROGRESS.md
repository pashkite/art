# Artium 개발 진행 현황 (`PROGRESS.md`)

- **최종 갱신**: 2026-11-28 (Milestone 1 구현 완료 및 CI 검증 진행)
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
  - 30일 소프트 삭제 휴지통 및 작품/휴지통 무손실 `clearCache()`
  - `BackupRepositoryImpl` (비밀값 제외 SAF ZIP 백업, Anti-Zip-Slip, 미래 스키마 거부, SHA-256 검증, 용량 검사, `KEEP_BOTH`/`MERGE_BY_ID`/`REPLACE` 충돌 전략, 실패 시 원자적 롤백)
  - Hilt `DataModule` 바인딩 및 5개 Robolectric/JVM 테스트 스위트
- [x] `:app` 5탭 Material 3 적응형 셸 구현:
  - `ArtiumApplication`, `MainActivity`, `ArtiumTheme` (Light/Dark, 중립 배경, Indigo 포인트, 14–16sp, 48dp 터치 영역)
  - 5개 탭(`홈`/`학습`/`연습`/`자료`/`기록`) + 홈 상단 `설정` 버튼, `WindowWidthSizeClass` 기반 하단 바 / 네비게이션 레일 전환
  - 정직한 M1 준비 중 화면 (가짜 버튼/더미 통계 없음) 및 `ArtiumShellTest`
- [ ] GitHub Actions CI (`lintDebug`, `testDebugUnitTest`, `:core:model:test`, `assembleDebug`) 녹색 통과 확인 (푸시 후 갱신)
