# 다음 작업 (`NEXT_TASK.md`)

## 1. 최종 통합 CI 통과 및 `main` 병합
- M2~M6 전체 통합 PR의 GitHub Actions CI(`validate_curriculum.py`, `lintDebug`, `testDebugUnitTest`, `:core:model:test`, `assembleDebug`, APK SHA-256) 녹색 통과 확인 후 `main` 병합.

## 2. 실기기 검증 (1.0.0 정식 출시 전환 전 필수)
GitHub Actions 산출물(`app-debug.apk`)을 Galaxy S26 Ultra 및 Galaxy Tab S9 Ultra에 설치하여 `docs/KNOWN_ISSUES.md`의 6개 실기기 체크리스트를 검증한 뒤 `1.0.0-rc` -> `1.0.0` 정식 버전을 태깅합니다.
