# Changelog

## [Unreleased] - 2026-12-01
### Added
- `validate_curriculum.py` 콘텐츠 품질 게이트 Q1~Q4(이론·도해·시범 고유성, 오답≠단계 도해)와 `--structure-only`/`--quality-only` 모드, 검증기 단위 테스트.
### Changed
- CI: 구조 검증과 검증기 테스트는 차단, 품질 게이트는 알려진 실패(CI-Q01)로 경고 노출.
### Fixed (문서 정확성)
- 추적표 F12/F16/F17/F18/F23을 실제 상태(부분 구현/미충족)로 정정, `KNOWN_ISSUES` 3절 G01~G04 신설. 1.0.0-rc 항목의 '300단원 콘텐츠'·'OpenGL ES 3.0 렌더러' 기술은 `KNOWN_ISSUES` 기준으로 읽어야 함.

## [1.0.0-rc] - 2026-11-28
### Added
- **M1 기반·데이터**: 11개 멀티모듈 Android 프로젝트(`com.pashkite.artium`), GitHub Actions CI, `:core:model` 16종 `DocumentCommand` 및 이중 `StrokeRecord`, `:core:data` Room v1(14 엔티티), DataStore, Android Keystore AES-256-GCM 비밀 저장소, 30일 휴지통, Anti-Zip-Slip/SHA-256/원자적 롤백 지원 SAF ZIP 백업·복원.
- **M2 전문 드로잉·스튜디오**: `:core:drawing` 스타일러스 입력 파이프라인, 5종 타입 레이어·5종 블렌드 모드·클리핑/알파잠금/마스크, 벡터 선화 제어점 편집 및 교차점 지우개, 12종 프로 브러시·수채/유화/블렌더, 참조 레이어 스마트 채색(틈 닫기·확장·올가미), 선택/변형/리퀴파이/메시/HSB, 도형 자동 보정(원본 보존)·대칭/원근 가이드·확장 스케치보드, 200단계 Undo/Redo, 5+ 복구 체크포인트(복사 복원), `.artium` ZIP & PSD 입출력, 편집 로그 타임랩스(T01-T08, 프라이버시 제외, 스트리밍 H.264 MP4), 웹툰(컷/스크린톤/말풍선/세로 분할), 독립 프레임 애니메이션(어니언 스킨/PNG/GIF89a/MP4), `:feature:studio` UI(UI06/17/20).
- **M3 커리큘럼·학습**: 20트랙 × 15단원 = 300개 정규 한국어 단원, 600개 고유 실습 과제(`-G`/`-I`), 300개 플레이어블 벡터 획 시연, 1,200개 단계/오답 도해, SHA-256 자산 매니페스트, `tools/content_validator/validate_curriculum.py` 자동 검증기, `ObjectiveEvaluator` 객관 기하 평가(원본 획 기준, 창작 `RUBRIC_ONLY` null 점수), 5단계 숙련도 및 1/3/7/14일 간격 복습(스트릭 패널티 없음), `:feature:learning` UI(UI01-UI04).
- **M4 연습·3D**: `:feature:practice` 108종 오프라인 착의 크로키 풀 및 15분 단계 수업(`30s×6+60s×4+120s×4`), 모작(트레이싱 분리 기록), 종이 스케치 4점 원근 보정(B03), 52관절(손가락 리깅 포함) 3D 인체 마네킹 + 20 프리셋 + OpenGL ES 3.0 렌더러.
- **M5 외부 자료실·AI·설정**: `:feature:library` 105개 라이선스 명시 큐레이션 링크, Wikimedia Commons API, SSRF/MIME/용량/라이선스 보안 검증, PureRef형 멀티 레퍼런스 보드(B11); `:feature:review` 오프라인 자가 점검 루브릭, 선택형 AI(기본 OFF, 10회/일 한도, Keystore, EXIF 제거, 로컬 폴백), 학습 기록; `:feature:settings` 전체 설정 및 SAF 백업/복원 UI.
- **M6 통합·문서**: `:app` 5탭 + 스튜디오 + 설정 전체 실구현 화면 연동, 요구사항 추적표·테스트 보고서·콘텐츠 출처·서드파티 고지 작성.

### Notes
- Galaxy S26 Ultra / Galaxy Tab S9 Ultra 실기기 S펜·MediaCodec·SAF 검증 전까지 정직한 릴리스 원칙에 따라 `1.0.0-rc` 표기를 유지합니다.
