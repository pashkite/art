# Artium 개발 진행 현황 (`PROGRESS.md`)

- **최종 갱신**: 2026-11-28 (M1~M6 전체 코드·300단원/600실습 콘텐츠·통합 연동 완료)
- **2026-12-01 감사**: 코드·콘텐츠 실사 결과 F12/F16/F17/F18/F23을 '부분 구현/미충족'으로 정정 (`docs/KNOWN_ISSUES.md` 3절 G01~G04, CI-Q01). 아래 [x] 중 해당 항목은 '코드 존재'를 뜻하며 명세 충족을 뜻하지 않는다.
- **현재 버전 표기**: `1.0.0-rc` (실기기 S펜·MediaCodec·SAF 검증 완료 전까지 정직한 RC 표기 유지)

## 완료된 마일스톤
### Milestone 1 — 기반, CI, 11모듈 골격 및 핵심 계약 (`main` `94304e6`, CI PASS)
- [x] `.gitignore`, Gradle Wrapper `8.11.1`, GitHub Actions CI, 11개 모듈 골격
- [x] `:core:model` (고정 ID 검증, 이중 `StrokeRecord`, 16종 `DocumentCommand`, 8개 Repository 인터페이스)
- [x] `:core:data` (Room v1 14엔티티, DataStore, Keystore AES-256-GCM, 30일 휴지통, Anti-Zip-Slip/SHA-256/롤백 지원 SAF ZIP 백업·복원)
- [x] `:app` 5탭 Material 3 적응형 셸 및 단위 테스트

### Milestone 2 — 전문 드로잉 엔진, 스튜디오, 타임랩스, 웹툰·애니메이션 (`:core:drawing`, `:feature:studio`)
- [x] 스타일러스 파이프라인(`ViewportTransform`, `PressureCurve`, `InputFilterPolicy` S펜전용/팜리젝션, `StrokeStabilizer` 원본 보존)
- [x] 5종 타입 레이어(`RASTER`/`VECTOR`/`REFERENCE`/`TEXT`/`GROUP`), 5종 블렌드 모드, 알파잠금, 클리핑, 마스크, 256px `TileGrid`
- [x] 벡터 선화 제어점 편집 및 교차점 지우개(`WHOLE`/`PARTIAL`/`INTERSECTION`), 1탭 채색 레이어 추가
- [x] 12종 프로 브러시, 수채화/유화/블렌더, 팔레트, 스포이트
- [x] 참조 레이어 스마트 채색(허용치·틈 닫기·확장·올가미 채색), 선택/변형/리퀴파이/메시/HSB·레벨
- [x] 도형 자동 보정(원본 보존), 대칭/원근/격자 가이드, 확장 스케치보드
- [~] ⚠ **부분(G02, 스튜디오 미연결)**: 200단계 Undo/Redo, 원자적 `.artium` 저장, 5+ 복구 체크포인트·수동 고정·복사 복원(B07)
- [x] `.artium` ZIP(Anti-Zip-Slip/SHA-256), PNG/JPEG/WebP, 기본 PSD 8BPS 입출력(미지원 요소 경고 포함)
- [x] 편집 로그 타임랩스(T01-T08: 512MB 예산 안전 일시정지, 참고/비공개 제외 프라이버시, 스트리밍 H.264 MP4 720p/1080p/조건부4K, 1.5초 정지, 무워터마크)
- [x] 웹툰(컷/스크린톤/한국어 말풍선/세로 분할 PNG) & 독립 프레임 애니메이션(24+프레임, 1-24fps, 어니언 스킨, PNG/GIF89a/MP4)
- [x] `:feature:studio` UI(UI06/UI17/UI20, 초보자/전문가 즉시 전환, 집중 모드, 왼손 미러) 및 단위 테스트

### Milestone 3 — 300단원 커리큘럼, 600실습, 검증기 및 학습 UI (`:core:content`, `:feature:learning`, `tools/content_validator`)
- [ ] ⚠ **미충족(G01)**: 20트랙 × 15단원 = 300개 정규 한국어 단원 & 600개 고유 실습 과제(`-G`/`-I`), 300개 벡터 획 시연, 1,200개 단계/오답 도해, 1,500개 SHA-256 자산 매니페스트
- [x] `tools/content_validator/validate_curriculum.py` 자동 검증기 (CI 연동)
- [x] `ObjectiveEvaluator` (원본 획 균일 호길이 샘플링, 안티치트, `RUBRIC_ONLY` null 점수) & 선택형 수준 진단
- [x] `MasteryScheduler` (5단계 숙련도, 1/3/7/14일 간격 복습, 스트릭 패널티 없음)
- [x] `:feature:learning` UI01-UI04 (홈 대시보드, 잠금 없는 20트랙 검색 맵, 벡터 시연 플레이어, 3단계 가이드 실습)

### Milestone 4 — 크로키, 모작, 3D 인체 마네킹 및 종이 스케치 (`:feature:practice`)
- [x] 108종 오프라인 착의 크로키 풀 & 15분 단계 수업(`30s×6+60s×4+120s×4`), 단조 시계, 백그라운드 일시정지(참고 이미지 유지)
- [x] 모작(분할/오버레이/트레이싱 분리 기록) & 종이 스케치 4점 원근 보정(B03)
- [~] ⚠ **부분(G03, OpenGL 렌더러 비어 있음)**: 52관절(양손 5손가락 마디 리깅 포함 B09) 3D 인체 마네킹, 관절 가동 한계, 20개 프리셋, OpenGL ES 3.0 렌더러, PNG 출력

### Milestone 5 — 외부 자료실, 멀티 레퍼런스 보드, AI/기록, 설정 (`:feature:library`, `:feature:review`, `:feature:settings`)
- [x] 105개 검증된 라이선스 명시 큐레이션 링크, Wikimedia Commons API, SSRF/MIME/용량/라이선스 보안 검증, PureRef형 멀티 레퍼런스 보드(B11)
- [x] 오프라인 자가 점검 루브릭, 선택형 AI(기본 OFF, 10회/일 한도, Keystore, EXIF 제거 다운스케일, 로컬 폴백), 학습 기록(UI15-16)
- [x] 전체 설정 및 SAF ZIP 백업/복원 UI(UI18-19)

### Milestone 6 — 최종 통합, CI 전체 검증 및 릴리스 문서
- [x] `:app` 5탭 + 스튜디오 + 설정 전체 실구현 연동 (임시 화면 제거)
- [x] `REQUIREMENTS_TRACEABILITY.md`, `TEST_REPORT.md`, `CONTENT_SOURCES.md`, `CHANGELOG.md`, `THIRD_PARTY_NOTICES.md` 작성
- [ ] GitHub Actions 최종 통합 PR CI 통과 및 `main` 병합
- [ ] Galaxy S26 Ultra / Galaxy Tab S9 Ultra 실기기 검증 (`docs/KNOWN_ISSUES.md` 참조)

### 2026-12-01 — 감사 및 콘텐츠 품질 게이트
- [x] `validate_curriculum.py`에 품질 게이트 Q1~Q4 추가 (`--structure-only` / `--quality-only`, 종료코드 1=구조, 2=품질)
- [x] `tools/content_validator/test_validate_curriculum.py` 단위 테스트 5개 (로컬 Python 3에서 PASS)
- [x] CI: 구조 검증(차단) + 검증기 단위 테스트(차단) + 품질 게이트(알려진 실패, 경고로 노출)
- [x] 추적표·KNOWN_ISSUES·NEXT_TASK 정정
