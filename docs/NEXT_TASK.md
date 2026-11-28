# 다음 작업 (`NEXT_TASK.md`)

## 즉시 수행 작업 (M1 검증 완료 직후)
1. GitHub Actions CI (`android-ci.yml`) 통과 결과(커밋 SHA, 실행 ID, APK SHA-256) 및 `export-gradle-cache.yml` probe 다운로드 결과를 `docs/PROGRESS.md`에 반영합니다.
2. M1 독립 검증(Reviewer × 2, Challenger × 2, Auditor × 1)을 통과합니다.

## 다음 병렬 마일스톤 (M2 / M3 / M4 / M5 / E2E)
M1에서 `:core:model`과 `:core:data` 계약이 확정되므로, 다음 트랙을 파일 소유권 충돌 없이 병렬 착수할 수 있습니다.
- **M2 (`:core:drawing`, `:feature:studio`)**: 하이브리드 AndroidX Ink + 결정론적 Canvas 엔진, 5종 타입 레이어, 벡터 선화·교차점 지우개, 스마트 채색, 변형/리퀴파이, `.artium`/PSD 코덱, 편집 로그 타임랩스(T01–T08) 및 스트리밍 H.264 MP4 출력, 웹툰/프레임 애니메이션(UI20).
- **M3 (`:core:content`, `:feature:learning`, `tools/content_validator`)**: 20트랙 × 15단원(300단원) / 600+개 실습 과제 번들 콘텐츠 및 시각 자료·벡터 시연 에셋, 빌드 타임 콘텐츠 검증기, 객관적 기하 평가 엔진, 5단계 숙련도 및 간격 복습 UI(UI01–UI04).
- **M4 (`:feature:practice`)**: 크로키 타이머·15분 단계 수업(100+ 오프라인 풀), 모작 분할/오버레이, 종이 스케치 촬영 보정, 3D 관절 마네킹(손가락 리깅 포함, OpenGL ES 3.0).
- **M5 (`:feature:library`, `:feature:review`, `:feature:settings`)**: Wikimedia/Pexels/큐레이션 링크(100+개)·보안 필터·멀티 레퍼런스 보드, 로컬/선택형 AI 크리틱(기본 OFF)·학습 기록, 설정 및 SAF 백업/복원 UI.
- **E2E 트랙**: 요구사항 기반 불투명 박스 E2E 테스트 인프라(`TEST_INFRA.md`) 및 Tier 1–4 스위트 구축.
