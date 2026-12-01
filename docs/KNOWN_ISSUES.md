# 알려진 문제 및 실기기 검증 추적 (`KNOWN_ISSUES.md`)

Artium은 자동화 테스트 통과와 실기기 검증 완료를 엄격히 구분합니다.

## 1. 1.0.0-rc 실기기 발견 결함 추적 (RC2 기준)
| 항목 | 상태 | 비고 |
|---|---|---|
| [문제 1] 작품 저장·불러오기·자동 저장·PNG 갤러리 내보내기 | **자동화 테스트 통과 / 실기기 검증 대기** | `filesDir/artworks/*.artium` 저장·불러오기·3.5초 자동 저장·`MediaStore.Images` PNG 내보내기 구현 및 단위 테스트 통과. 갤럭시 탭 실기기 재검증 대기. |
| [문제 2] S펜 기울기 및 방향 브러시 표현 | **자동화 테스트 통과 / 실기기 검증 대기** | `StylusMotionExtractor`·`BrushTiltDynamics`·`StrokeRasterizer` 타원형 측면 셰이딩 및 `DEBUG` 진단 HUD 구현·합성 테스트 통과. 실제 S펜 하드웨어 검증 대기. |
| [문제 3] 타임랩스 녹화 및 MP4 갤러리 저장 | **자동화 테스트 통과 / 실기기 검증 대기** | `COLOR_FormatSurface` `MediaCodec`+`MediaMuxer`, `Mp4VideoValidator`, `MediaStore.Video` 등록 및 UI 연결 완료. 실제 갤럭시 탭 하드웨어 인코딩·재생 검증 대기. |
| [정상 1] 펜을 뗄 때 선 끝점 입력 (`ACTION_UP`) | **실기기 검증 완료 (회귀 테스트 유지)** | 기존 로직 유지 및 회귀 테스트 확보. RC2 설치 후 재확인 권장. |
| [정상 2] 팜 리젝션 | **실기기 검증 완료 (회귀 테스트 유지)** | 기존 `InputFilterPolicy` 유지 및 회귀 테스트 확보. RC2 설치 후 재확인 권장. |

## 2. 개발 환경 제약 (DevBox / CI)
| 항목 | 내용 | 완화 전략 |
|---|---|---|
| KVM 미지원 (`/dev/kvm` 없음) | 로컬/CI 환경에서 하드웨어 가속 Android 에뮬레이터 계측 테스트(`connectedDebugAndroidTest`) 실행 불가 | JVM/Robolectric 단위·통합·회귀 테스트로 로직 검증 후 실기기 APK 검증으로 보완 |
| 오프라인 외부 레지스트리 제한 (DevBox) | DevBox에서는 GitHub Actions CI(`ubuntu-latest`)를 통해 정식 빌드·린트·테스트·APK 생성 수행 | 모든 PR에서 자동 CI 실행 및 `Artium-1.0.0-rc2-debug.apk` 아티팩트 제공 |

## 3. 구현·콘텐츠 미충족 항목 (2026-12-01 코드 실사 감사)
이전 문서는 아래 항목을 '완료'로 기록했으나, 코드와 번들 콘텐츠를 직접 측정한 결과 명세를 충족하지 못한다. 측정 명령은 `python3 tools/content_validator/validate_curriculum.py --quality-only`.

| ID | 영역 | 실제 상태 (측정 근거) | 위반 명세 | 해소 조건 |
|---|---|---|---|---|
| G01 | 300단원 커리큘럼 콘텐츠 (F17) | `generate_curriculum.py`가 `CURRICULUM.md`의 단원 제목을 고정 템플릿에 치환해 생성. 제목·ID·트랙 설명 제거 후 이론 본문 고유 **16/300**(285개 동일), 단계/오답 도해 기하 고유 **4/1,200**(모든 단원 STEP_1이 같은 선+사각형), 벡터 시연 획 고유 **13/300**. '1,500개 시각 자산'은 이미지가 아닌 JSON 항목 수 | PRODUCT_SPEC §0 '같은 절차를 이름만 바꾼 콘텐츠 금지', §1 '인체/전문 일러스트는 검증된 자료 또는 직접 제작 도해', '단순 텍스트와 빈 캔버스는 수업으로 세지 않는다' | 단원별 고유 이론·도해·시범 작성 후 품질 게이트 Q1~Q4 PASS |
| CI-Q01 | 콘텐츠 품질 게이트 (F18) | 검증기에 Q1(이론 고유성)·Q2(도해 기하 고유성)·Q3(시범 고유성)·Q4(오답 도해≠단계 도해) 추가, 기준 각 90%. 현재 콘텐츠로 Q1·Q2·Q3 **FAIL** | CURRICULUM C05 자동 검증 | G01 해소 후 CI의 `continue-on-error` 제거하여 차단 게이트로 전환. 기준 완화 금지 |
| G02 | 작품 저장·자동 저장 (F12, F16) | `main`의 `StudioViewModel`은 `ProjectRepository.upsert`로 메타데이터(`filePath`)만 기록하고, `ArtiumDocumentCodec`을 호출하는 앱 코드가 없어 그린 내용이 파일로 저장되지 않음. 뒤로가기 자동 저장 없음 | PRODUCT_SPEC §2 '뒤로가기 시 자동 저장 후 복귀', 작품 저장 오프라인 필수 | PR #4(`fix/1.0.0-rc2-device-validation`) 검토·병합 후 저장/복원 왕복 테스트 확인 |
| G03 | 3D 마네킹 렌더링 (F23) | 관절 계산·프리셋은 구현. 화면은 `Mannequin3DEngine.renderToBitmap`의 소프트웨어 투영(선·점)으로 표시. `MannequinGlRenderer.onDrawFrame`은 `glClear`만 수행하며 사용처 없음 → 'OpenGL ES 3.0 렌더러' 표기는 사실과 다름 | PRODUCT_SPEC 3D 기본 | 실제 메시/입체 렌더러 구현 및 연결, 또는 ADR로 소프트웨어 렌더 채택 근거 기록 |
| G04 | 테스트 커버리지 | 전체 `@Test` 42개. `:feature:learning`, `:feature:settings` 단위 테스트 0개. `:core:drawing`(약 4,200줄, 브러시·리퀴파이·메시·PSD·웹툰·애니메이션·타임랩스) 테스트 파일 2개 | AGENTS.md 단계별 관련 테스트 | 기능별 회귀 테스트 보강 |

## 4. 마일스톤 진행 현황 (v1.0.0-rc 기준)
- M1~M6의 모든 핵심 기능(전문 드로잉 엔진, 300단원/600실습 오프라인 커리큘럼, 크로키/모작/3D 손가락 리깅 마네킹, 외부 자료실/멀티 레퍼런스 보드, 선택형 AI/기록, 설정/SAF 백업 및 `:app` 전체 화면 연동)은 코드가 존재하고 JVM/Robolectric CI를 통과하지만, 3절 G01~G04는 명세 미충족 상태다. 정식 `1.0.0` 전환에는 2절 실기기 6개 항목과 3절 미충족 항목 해소가 모두 필요하다.

## 5. 1.0.0-rc2 실기기 재검증 대기 (정식 1.0.0 출시 차단 조건)
- [ ] 갤럭시 탭 `Artium-1.0.0-rc2-debug.apk` 업데이트 설치 및 작품 저장/불러오기/자동 저장 검증
- [ ] PNG 갤러리 내보내기(`Pictures/Artium`) 및 공유 검증
- [ ] SAF ZIP 백업·복원 실기기 검증
- [ ] S펜 기울기(0°/30°/60°)·방향·필압 동시 반응 및 디버그 HUD 검증
- [ ] 타임랩스 MP4 하드웨어 인코딩 및 `Movies/Artium` 갤러리 재생·공유 검증
- [ ] `ACTION_UP` 및 팜 리젝션 회귀 재검증
