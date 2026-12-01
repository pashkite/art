# 다음 작업 (`NEXT_TASK.md`)

최종 갱신: 2026-12-01 (코드·콘텐츠 감사 반영). 근거: `docs/KNOWN_ISSUES.md` 3절.

## 1. PR #4 검토·병합 (G02 작품 저장)
- `fix/1.0.0-rc2-device-validation`: 스튜디오 저장/불러오기/자동 저장, MediaStore PNG/MP4 내보내기, S펜 기울기. CI 통과 상태.
- 병합 후 '그리기 → 뒤로가기 → 재진입 시 내용 유지' 왕복 테스트가 있는지 확인하고, 없으면 추가.

## 2. 커리큘럼 콘텐츠 재작성 (G01, CI-Q01) — 최우선 대형 작업
- 단원별 고유 이론(그 단원의 구조를 실제로 설명), 단계 도해 3개 이상·오답 도해 1개 이상의 단원 고유 기하, 단원 고유 벡터 시연을 작성.
- 트랙 단위로 진행(F01부터). 각 트랙 완료 시 `python3 tools/content_validator/validate_curriculum.py --quality-only`로 측정값 기록.
- 300단원 모두 Q1~Q4 PASS 시 `android-ci.yml`의 품질 게이트 `continue-on-error` 제거.
- 생성 스크립트를 쓰더라도 제목 치환이 아니라 단원별 원본 데이터(구조 설명·도해 좌표)를 입력으로 해야 한다.

## 3. 3D 마네킹 렌더러 (G03)
- 입체 메시 렌더 구현·연결, 또는 소프트웨어 투영 채택 시 ADR 작성 및 문서의 'OpenGL ES 3.0' 표기 정정.

## 4. 테스트 보강 (G04)
- `:feature:learning`, `:feature:settings`, `:core:drawing` 브러시/변형/PSD 회귀 테스트.

## 5. 실기기 검증 (1.0.0 정식 전환 필수)
- `docs/KNOWN_ISSUES.md` 2절 6개 항목. 1~4 해소 전에는 `1.0.0-rc` 유지.
