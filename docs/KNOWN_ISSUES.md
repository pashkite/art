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

## 3. 정식 1.0.0 출시 차단 조건 (실기기 검증 대기)
- [ ] 갤럭시 탭 `Artium-1.0.0-rc2-debug.apk` 업데이트 설치 및 작품 저장/불러오기/자동 저장 검증
- [ ] PNG 갤러리 내보내기(`Pictures/Artium`) 및 공유 검증
- [ ] SAF ZIP 백업·복원 실기기 검증
- [ ] S펜 기울기(0°/30°/60°)·방향·필압 동시 반응 및 디버그 HUD 검증
- [ ] 타임랩스 MP4 하드웨어 인코딩 및 `Movies/Artium` 갤러리 재생·공유 검증
- [ ] `ACTION_UP` 및 팜 리젝션 회귀 재검증
