# ADR-0124: 빠른 자료실 진입과 레슨 참고 카드 cold IO 분리

## 배경
ADR-0123의 실제 Android CI 5개 성공. Home cover 3회 준비(3.06/2.10/2.05초, UIAutomator 조회 포함), cold TotalTime 2980/2209/2247ms, 기존 grid 24 scroll/12 detail 통과 및 tablet Monkey 12K 성공. 120K 원래 이벤트 이후 ANR 재현 안 됨은 원인 해결 증거가 아니다. 사용자가 홈 cover 준비 전에 자료로 이동하면 LibraryViewModel constructor의 images.all()이 cold manifest 또는 다른 worker의 manifest lock을 Main에서 기다릴 수 있다. LessonReferencesCard는 각각의 960px 이미지를 composition 중 직접 읽고 있었다.

## 결정
기본 LibraryScreen은 같은 process-wide catalog 준비 후 Hilt ViewModel을 생성한다. cachedAll은 메모리 조회만 하고, cache miss는 기존 allInBackground coroutine Mutex/IO 경로를 이용한다. 기다리는 동안 화면 표시/뒤로 이동 가능, UI가 사라지면 효과 취소. 기존 VM 주입 경로, 실제 필터·라이선스·저장/보드 동작은 변경하지 않는다. 레슨 참고 카드는 기존 manifest 첫 ID 매칭, actual 960px, 크기·출처·수정 문구·원본 링크 보존; catalog/bitmap을 기존 learning coroutine helper로 분리. 이미지 미준비 상태는 기존 없는 그림과 동일한 텍스트/link 표시; decode 완료 후 실제 그림 표시. 시간제 croquis 변경 없음.

## 검증
- actual asset ANA-001/ANA-002 non-nude distinct title/URL, 첫 자료 modificationNote 존재 확인. 실제 Compose 회귀 추가: 이미지 표시/수정 문구/원본 URL, 두 번째 자료 전환 시 이전 이미지 제거 및 새 이미지 표시, 없는 ID에서는 링크만 유지. 테스트 UriHandler는 로컬 기록만 하고 외부 링크를 열지 않는다. CI 실행 대기.
- 기존 target UI 3 cold/24 scroll/12 detail + 3 실제 Home cover 검증 그대로. 별도 네 번째 cold process에서 home cover 대기 없이 자료 탭으로 이동, 실제 이미지와 scrollable grid 확인. 접근성 지연 때문에 manifest cold 상태 보장하지 않음. Python syntax PASS. 실제 CI 대기.
- 기존 ANR hold/실기기 S Pen 미검증 유지. 위 변경은 다른 화면에서 cold IO를 줄이는 독립적인 후보이며, 이미 발생한 ANR의 원인으로 단정하지 않는다.
