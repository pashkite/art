# ADR-0001: 기술 스택 고정, 11-모듈 구조 및 GitHub Actions CI 검증 체계

- **상태**: 채택 (Accepted)
- **날짜**: 2026-11-28

## 1. 배경 (Context)
Artium v1.0.0은 300개 단원 학습, 전문 드로잉/타임랩스/웹툰/애니메이션, 크로키/3D, 로컬 우선 저장소와 SAF 백업을 포함하는 대규모 Android Native 애플리케이션입니다. 또한 개발 환경(DevBox)은 외부 Maven/Google 레지스트리 접근과 `/dev/kvm`이 제한되어 있으며, GitHub(`pashkite/art`) 및 GitHub Actions는 정상 동작합니다.

## 2. 결정 (Decision)
1. **안정화 툴체인 버전 고정 (`gradle/libs.versions.toml`)**:
   - JDK 21 (바이트코드 타깃 JVM 17), Gradle Wrapper `8.11.1`, AGP `8.10.1`, Kotlin `2.1.21`, KSP `2.1.21-2.0.1`
   - `minSdk = 29`, `compileSdk = 35`, `targetSdk = 35`, `buildToolsVersion = "35.0.0"`
   - Compose BOM `2025.05.00`, Navigation/Lifecycle `2.9.0`, Room `2.7.2`, DataStore `1.1.7`, Hilt `2.56.2` (KSP 전용, KAPT 미사용), Coroutines `1.10.2`, Serialization `1.8.1`, AndroidX Ink `1.0.0`, Media3 `1.6.1`, Robolectric `4.14.1`.
2. **11-모듈 단방향 의존성 경계**:
   - `:app`, `:core:{model,data,drawing,content}`, `:feature:{learning,practice,library,studio,review,settings}`.
   - `:core:model`은 Android SDK 의존성이 없는 순수 Kotlin JVM 모듈로 유지하여 도메인 계약과 직렬화 테스트를 즉시 검증합니다.
   - 모든 `:feature:*` 모듈은 `:core:data`나 타 `:feature:*` 모듈에 직접 의존할 수 없습니다.
3. **정식 CI 검증 파이프라인 (`.github/workflows/android-ci.yml`)**:
   - 모든 푸시 및 PR에서 `./gradlew --no-daemon --stacktrace lintDebug testDebugUnitTest :core:model:test assembleDebug`를 실행하고 `app-debug.apk`와 SHA-256 체크섬, 테스트/린트 리포트를 아티팩트로 보존합니다.
   - `.github/workflows/export-gradle-cache.yml`을 통해 DevBox의 `gh run download` 도달 가능성 확인 및 필요 시 오프라인 캐시 추출을 지원합니다.
4. **정직한 RC 버전 표기**:
   - 실기기 S펜 검증 전까지 `versionName = "1.0.0-rc"`를 유지합니다.

## 3. 대안 검토 (Alternatives Considered)
- **단일 모듈(`:app`) 구성**: 초기 설정은 단순하나 병렬 개발 시 충돌 위험이 크고 `PRODUCT_SPEC.md`의 계층 분리 계약을 강제하기 어려워 기각.
- **KAPT 기반 Hilt/Room 처리**: Kotlin 2.1.x 환경에서 빌드 속도와 호환성이 떨어져 KSP(`2.1.21-2.0.1`)로 통일.

## 4. 검증 근거 (Verification)
- DevBox에서 시스템 Gradle 8.8을 이용해 오프라인으로 Gradle Wrapper `8.11.1`을 생성(`gradlew`, `gradle-wrapper.jar`)하여 재현성을 확보했습니다.
- GitHub Actions `android-ci.yml`에서 전체 11모듈 컴파일, 린트, `:core:model` JVM 테스트, `:core:data` 및 `:app` Robolectric 테스트, Debug APK 조립 및 SHA-256 생성을 자동 검증합니다.
