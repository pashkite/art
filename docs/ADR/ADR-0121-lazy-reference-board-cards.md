# ADR-0121: 레퍼런스 보드 카드를 개별 lazy item으로 표시

## 배경
기존 자료실 보드는 보드 전체를 하나의 LazyColumn item으로 만들고 그 안에서 모든 board.items를 동기적으로 구성·이미지 디코드했다. 큰 보드에서는 화면에 카드 몇 개만 보여도 모든 카드의 composition 및 decode가 발생한다. ADR-0120 grid/detail 백그라운드 decode의 다음 독립 후보이다.

## 결정
메모 입력, 각 보드 헤더, 각 카드를 개별 LazyColumn item으로 구성한다. 일반 카드 key는 보드/항목 ID 기반으로 삭제 이후에도 안정적이며, 이전 데이터에 중복 ID가 있으면 별도 위치 포함 key로 충돌을 피한다. ID 중복 검사만 목록당 한 번 수행하며 카드 UI와 이미지 로딩은 실제 lazy compose될 때만 실행한다. ADR-0120의 키별 백그라운드 decode/캐시를 보드에서도 사용한다. 이미지 출처/라이선스/흑백/메모/삭제 액션 및 데이터 모델, 저장 경로, 현재 권한 불변. 스크롤로 이동한 뒤 이전 그림이 남지 않도록 image/state key를 유지한다.

## 검증 및 한계
실제 소스 diff/구조 검사 통과. App Robolectric Compose 회귀에서 실제 2,000개 메모+두 번째 보드, 중복 ID, 미표시 항목이 처음에는 composition semantics에 없음, index 1502로 직접 스크롤 및 정확한 toggle 대상, index 2003으로 두 번째 보드 이동 및 정확한 remove 대상 확인하도록 추가. 아직 Android CI 실행 전이며 실제 Compose 결과나 성능 수치로 주장하지 않는다. 보드 데이터 전체 JSON/중복 검사 비용은 남아 있고, 타임드 크로키의 동기 이미지 경로를 무작정 변경하지 않는다(타이머 준비/프리페치 별도 필요). ANR 원인/실기기 10ms 미확정, 병합 hold 유지.
