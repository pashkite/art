# ADR-0125: 강좌 목록과 비시간제 연습 이미지 cold IO 분리

## 배경
ADR-0124 actual CI 5개 성공, 3 home covers/24 scroll/12 detail 및 네 번째 빠른 cold 자료실 진입 14 actual cards. tablet Monkey 추가 12K (ANR 이후 132K 재통과), 원인 미확정. CourseCatalog 첫 253,723-byte JSON readText/parse가 composition에서 실행되고 Practice 첫 manifest 조회와 미리보기/모작 JPEG decode도 Main에 남아 있었다.

## 결정
CourseCatalog는 기존 순서/링크/metadata/empty fallback 유지하며 stream decode, cachedAll은 memory-only, allInBackground는 coroutine Mutex 및 IO worker. CourseList는 준비 후 기존 filters/track chips 표시, 동일 filter key마다 반복 계산하지 않는다. 실제 외부 URL 열기 동작 불변. Practice init은 공유 reference catalog을 background에서 준비하고 기존 adult filter/순서/첫 모작 선택으로 publish. 크로키 시작 버튼은 manifest 준비 완료까지만 비활성화(빈 catalog fallback은 기존과 같이 허용). Preview/모작 선택 썸네일 240px 및 비시간제 full view 1280px는 기존 bounded bitmapInBackground로 이동, 동일 이미지/크기/그레이스케일/반전/격자/alpha/credits 유지. 로딩 중에는 명시적인 로딩 상태, missing fallback 유지. 시간제 croquis active pose의 기존 동기 렌더 계약/타이머는 변경하지 않는다. 이후 timer+image readiness 명확한 통합 검증 없이 active pose까지 비동기화하지 않는다.

## 검증
- JDK21/Kotlin2.1.21 실제 CourseCatalog + host asset stub: 398 complete records 순서/값/20 track filters 동일, ID/URL unique, 8회 × 24 동시 cold 요청당 open 1/caller open 0, 같은 list identity, missing fallback exact. Sync caller allocation 약2.453–2.462MB, async 최초1.167MB/이후18.7–19KB (worker 제외); sync 2.65–22.57ms, async total 4.64–59.53ms (24 coroutine 총 대기, 직접적인 처리 시간 개선 주장이 아님). Native Android parity test 추가.
- 기존 PracticeViewModelInitTest에서 실제 초기화 await 및 순서/선택/preview/미시작 상태 검증, scope cancel/join 후 Main dispatcher 정리. Android CI 대기.
- 기존 targeted 3 home/24 scroll/12 detail/rapid cold nav 검증 그대로, 이후 actual 강좌 숫자/제목, croquis preview title, copy thumbnail/full title+author 검증 추가. 원본 링크나 타이머는 실행하지 않음. 실제 접근성 label 검증, Python syntax/9 selector mock checks 성공, 실제 CI 대기.
- 원래 Monkey 불변, ANR 보류 유지. 남은 timed pose readiness 및 real S Pen 검증 별도. 이 단계 이후 새로운 추정 기반 수정 반복보다 실제 재현/앱 thread 근거를 우선한다.
