# Artium v1.0.0 구현 계획 (`IMPLEMENTATION_PLAN.md`)

- **프로젝트명**: Artium (아르티움) — *Learn. Practice. Create.*
- **패키지명 (`applicationId`)**: `com.pashkite.artium` (최초 빌드 전 고정 완료)
- **원격 저장소**: `https://github.com/pashkite/art`
- **릴리스 정책**: Galaxy S26 Ultra / Galaxy Tab S9 Ultra 실기기 S펜 검증이 완료되기 전까지 클라우드/에뮬레이터 검증 빌드는 정직하게 `1.0.0-rc`로 표기합니다.

## 1. 아키텍처 (11-모듈 단방향 Clean Architecture)
```text
:app (Single-Activity Compose 5탭 셸, Hilt DI)
 ├── :feature:learning  (온보딩, 진단, UI01–UI04)
 ├── :feature:practice  (UI05, 크로키 UI07–UI09, 모작 UI10, 3D UI14, 종이 스케치)
 ├── :feature:library   (UI11–UI13, Wikimedia/Pexels/SAF/공유, 멀티 레퍼런스 보드 B11)
 ├── :feature:studio    (UI06 드로잉, UI17 갤러리, UI20 웹툰/애니메이션, 타임랩스)
 ├── :feature:review    (UI15 크리틱/AI, UI16 학습 기록)
 └── :feature:settings  (UI18 설정, UI19 SAF 백업/복원)
        ▼ (모든 feature 모듈은 :core:* 인터페이스에만 의존 — :core:data 및 타 feature 직접 의존 금지)
 ├── :core:drawing      (하이브리드 Ink+Canvas 엔진, 레이어, 벡터/채색/변형, .artium/PSD, 타임랩스)
 ├── :core:content      (300단원/600과제 JSON·시각자료, 콘텐츠 검증기, 객관적 기하 평가, 숙련도/복습)
 ├── :core:data         (Room 14테이블, DataStore, Android Keystore, 30일 휴지통, SAF 백업/복원)
 └── :core:model        (순수 Kotlin 도메인 모델, ID/시간 유틸, 16종 DocumentCommand, Repository 인터페이스)
```

## 2. 마일스톤 로드맵
| 마일스톤 | 범위 | 핵심 산출물 | 상태 |
|---|---|---|---|
| **M1** | 기반, CI, 11모듈 골격 및 핵심 계약 | `.gitignore`, GitHub Actions CI, Gradle 8.11.1, `:core:model`, `:core:data`(14테이블·Keystore·SAF 백업/복원), `:app` 5탭 적응형 셸, 초기 문서 | 진행 중 (CI 검증 단계) |
| **M2** | 전문 드로잉 엔진, 스튜디오, 타임랩스, 웹툰/애니 | `:core:drawing`, `:feature:studio` (S01–S19, T01–T08, B06–B08, B13–B20) | 예정 |
| **M3** | 300단원/600과제 커리큘럼, 검증기, 객관적 평가 | `:core:content`, `:feature:learning`, `tools/content_validator` (C01–C08, B01–B02, B04–B05) | 예정 |
| **M4** | 연습 모드 (크로키, 모작, 3D 마네킹, 종이 스케치) | `:feature:practice` (B03, B09, B10, UI05/07–10/14) | 예정 |
| **M5** | 외부 자료실, 멀티 보드, AI/크리틱, 기록, 설정 | `:feature:library`, `:feature:review`, `:feature:settings` (B11–B12, UI11–13/15–16/18–19) | 예정 |
| **E2E** | 독립 요구사항 기반 E2E 테스트 트랙 (Tier 1–4) | `TEST_INFRA.md`, 불투명 박스 E2E 스위트, `TEST_READY.md` | 예정 |
| **M6** | 최종 통합, E2E 통과, Tier 5 하드닝 및 릴리스 문서 | `:app` 최종 연결, 전체 문서 12종, `1.0.0-rc` APK + SHA256 | 예정 |
