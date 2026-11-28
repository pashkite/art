# 알려진 문제 및 미검증 항목 (`KNOWN_ISSUES.md`)

Artium은 검증되지 않은 항목을 완료로 표기하지 않습니다. 현재 환경 제약과 실기기 검증 대기 항목을 투명하게 기록합니다.

## 1. 개발 환경 제약 (DevBox)
| 항목 | 내용 | 완화 및 검증 전략 |
|---|---|---|
| 오프라인 외부 레지스트리 제한 | DevBox 로컬 DNS는 `github.com`, `api.github.com`만 해석 가능하며 `repo1.maven.org`, `dl.google.com`, `services.gradle.org`에 직접 접속할 수 없음 | 모든 정식 빌드·린트·단위 테스트·APK 생성을 GitHub Actions(`ubuntu-latest`, `android-ci.yml`)에서 수행하고 결과를 검증 |
| KVM 미지원 (`/dev/kvm` 없음) | DevBox 환경에서 하드웨어 가속 Android 에뮬레이터 실행 불가 | JVM/Robolectric 테스트로 UI 및 Room/DataStore/백업 로직을 검증하고, 실기기 설치/동작 검증을 별도 체크리스트로 추적 |

## 2. 실기기 검증 필수 대기 항목 (1.0.0 정식 출시 차단 조건)
다음 항목은 에뮬레이터나 JVM 테스트로 대체할 수 없으므로 Galaxy S26 Ultra 및 Galaxy Tab S9 Ultra 실기기 검증 전까지 `1.0.0-rc` 표기를 유지합니다.
- [ ] Galaxy S26 Ultra / Tab S9 Ultra 실제 S펜 필압 곡선 및 기울기(Tilt) 반응 검증
- [ ] S펜 호버링 커서 및 팜 리젝션(손바닥 터치 방지) 실기기 검증
- [ ] 저지연 드로잉 입력 지연(Latency) 및 120Hz 화면 체감 성능 검증
- [ ] 대용량 캔버스(4096px+, 16+ 레이어) 실기기 메모리·발열·프레임 유지 검증
- [ ] 실제 안드로이드 SAF 문서 선택기 연동 및 대용량 ZIP 백업/복원 검증
- [ ] 실제 하드웨어 MediaCodec H.264 720p/1080p(및 4K 조건부) 타임랩스 MP4 인코딩 및 재생 검증

## 3. 마일스톤 진행에 따른 미구현 기능 (M1 기준)
- M2–M5에 배정된 드로잉 엔진, 300단원 커리큘럼, 크로키/모작/3D, 외부 자료실/AI/설정 UI는 현재 M1 단계에서 정직하게 "준비 중" 상태로 표시됩니다.
