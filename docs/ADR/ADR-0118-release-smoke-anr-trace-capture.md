# ADR-0118 — Preserve app-only ANR thread traces on failed release smoke

The API 36 tablet smoke observed two app input-dispatch ANRs: main after
#107 (seed 9090, MOVE), then #111 (seed 4242, DPAD_LEFT). The former
did not reproduce on its rerun. The latter's log has skipped frames and
a long NativeAlloc GC, but lacks the main-thread trace. Neither root
cause is established, and #111 must remain unmerged while investigating.

Keep the exact app implementation, seeds, 4,000 events per seed,
throttle and failure detection unchanged. After an app ANR has already
set FAIL, capture the OS trace paths from logcat, attempting normal
ADB first and adb root only if the disposable CI emulator explicitly
reports qemu and debuggable. This does not run on a user's device.
Extract only complete blocks whose Cmd line is exactly the app package;
discard raw multi-process trace files; retain app stack, optional R8
retraced copy and bounded package-specific status. If the trace is
unavailable, report that explicitly. No raw bugreport, credentials
or other process stacks are uploaded. Failure stays failure.

Validation: bash syntax, workflow YAML parse and a local fake-ADB
pass/fail fixture with complete, incomplete and unrelated process
blocks. Pass still succeeds, ANR exits 1, only the exact complete app
block is retained. Actual failure trace capture on Android is pending.


## 2027-01-01 후속 검증: 고정 시나리오

진단용 동일 앱 코드의 Release tablet 테스트는 2회(각 12,000개 입력) 성공. ANR 원인이나 영구 수정이 입증된 것은 아니다. 두 번째 실패 기록의 외부 원본 링크 호출은 Monkey가 거부했으며 실제 Chrome 전환으로 단정하지 않는다.

라이브러리 Compose 화면은 아직 `remember` 안에서 cold bitmap decode를 동기 실행한다. 이를 ANR 원인으로 단정하지 않고 별도의 깨끗한 release tablet에서 3회 cold process, 각 8번 서로 다른 그림 그리드 스크롤 및 4번 상세 열기/닫기(DPAD 포함)를 검증한다. 실제 표시된 그림 제목/상세 버튼으로 진행을 확인하고 gfxinfo framestats를 기록한다. 기존 3개 seed/각 4000회 Monkey는 별도 기존 job에서 그대로 실행된다. 추가 작업에서도 앱 ANR/FATAL 또는 UI 검증 실패를 오류로 처리하고 ANR 발생 시 앱 전용 스택을 수집한다. 테스트 에뮬레이터의 프레임 지표는 물리 S Pen 지연과 동일하지 않다.

검증: Python 구문/6개 접근성 선택·스크롤 단위 검증, 6개 모의 wrapper 성공·실패 경로 검증, YAML parse, 기존 smoke job 불변. 실제 추가 tablet 실행 대기. 원인 미확정 상태에서 앱 코드는 변경하지 않았다.


### 고정 UI 실행 1차 (2027-01-01)

Android/Device CI, release 빌드 및 기존 phone/tablet Monkey 모두 성공 (진단 적용 뒤 tablet 누적 36,000회). 신규 고정 UI job은 실제 자료실 접근까지 성공했지만 새 이미지가 보이는 스크롤 검증에서 실패했다. ANR/FATAL 없음, 완료된 프레임 측정 없음. 시작 직후 앱 로그는 236 skipped frames, 첫 화면 표시 5.489초 및 LOS GC를 보였으나 system_server/SystemUI도 느렸으므로 원인은 미확정. 스크롤 영역을 이미지 bounds 합계 대신 실제 scrollable 접근성 노드로 찾고, 카드 열 안에서 450ms 스와이프; 최대 3회의 bounded 재시도, 각 성공 단계에 전체 사이클에서 새 이미지가 실제 표시돼야 한다. 실패 시 관측한 앱 UI label·bounds만 기록하며 성공 횟수(24회)와 상세 12회 조건 유지. Python compile 및 5개 geometry/재시도/신규 이미지 assertion 통과; 실제 재실행 대기. 제품 코드와 원래 Monkey job 불변.

### Decision update (2027-01-02): development-only integration

The repository owner explicitly accepted documented residual risk for sequential development-main integration after each candidate passes the existing CI and review gates. This supersedes the earlier blanket merge hold, not the unresolved ANR diagnosis. The exact candidate 3759119a9fe2723ea48ce383e0b0e0eeaed17173 passed all five CI runs (53210743283, 53210743277, 53210743263, 53210743286, 53210736587), including course list, untimed croquis and copy reference UI, 24 new-card scrolls, 12 detail visits, and rapid cold navigation. 144,000 subsequent original tablet Monkey events completed without recurrence. Neither root cause nor physical S Pen p95 <=10 ms is established; emulator target UI p95 was 300 ms. Retain app-only trace capture and test strength. Any fresh ANR or regression pauses integration for diagnosis. No store release or expansion of normal Studio capacity is authorized by this decision.
