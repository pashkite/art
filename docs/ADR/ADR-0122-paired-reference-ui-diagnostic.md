# ADR-0122: 동일 CI 에뮬레이터에서 자료실 decode 후보 A-B-B-A 비교

## 배경
ADR-0119와 ADR-0120은 별도 GitHub runners에서 실제 동일 자료실 시나리오 및 CI 모두 통과했다. A(b188446f) tablet startup 3299/2304/1548ms, grid frame p95 300/250/250ms; B(fba6379) startup 4797/2987/3004ms, grid p95 350/300/350ms. B의 grid 변경은 자료실 진입 전 startup에도 영향을 줄 수 있는 CPU/runner 편차와 분리해서 측정해야 한다. 기존 host JPG 70개 동등성/CPU caller 감소가 실제 tablet 화면 속도 개선을 의미하지 않는다.

## 결정
한 번만 PR #111에서 추가 진단 job을 실행한다. 기존 release build, Monkey, targeted reference UI, Android/device/screenshot 검증은 변경하지 않는다. 이전 성공한 release run 53159700248 (b188446f54c977573b29b3f6f76427a89695ba3b, smoke-input-330) 및 53167082102 (fba637952b38f6a8a266099a41fea467c65b9153, smoke-input-331)의 정확한 APK을 읽기 전용 CI 토큰으로 내려받는다. run head 및 성공 여부 검증, APK hash 기록. 동일 일회용 GitHub API36 tablet emulator에서 A→B→B→A 순서로 기존 3-cycle 스크립트를 그대로 실행한다. 각 arm 전 CI/qemu 조건 확인 후 해당 테스트 app만 제거하고 새로 설치한다. 각 arm 모든 결과 및 app ANR trace 독립 보존, 한 arm이라도 실패하면 실패. 양쪽 각각 6 cold startups, 48 new scrolls 및 24 details; 모든 cycle 원자료 및 cycle p95 중앙값(전체 frame pooled percentile 아님)을 기록한다. 시스템/GPU 지연이 여전히 가능하며 S Pen 검증이 아니다. 이전 APK artifacts의 보존기간은 2027-01-04까지이며, 이 임시 비교 job은 결과 확인 후 병합 전 제거한다.

## 검증
Bash syntax, Python compile, 원래 release YAML의 job/task 불변(추가 job만 존재), 실제 이전 log 형태 parser 검증 및 누락 detail 거부, fake ADB로 CI/qemu guard, 정확한 A-B-B-A 순서, 테스트 package만 uninstall, 실패 arm 결과 보존 및 후속 중단 확인. 실제 CI 비교 대기. 기존 ANR 원인 미확정/병합 보류 유지.

## 실제 비교 결과 (2027-01-02)
PR #111 head 06dd8aaae4344773405eef35fb80cd448f6d47b4, release run 53181588559 / paired job 164688250796 (SUCCESS), artifact 18419438847. Exact A/B archive digest 검증 및 APK SHA256 A=de893d107e4940e8b5349f7e7f722230b885b5bdfad668d9cdf9f6a25c3e9dcf, B=680c812803ae33d7cdceac8a69831c0fddc7b621fb9f4c4baef6498ac1ebce39. 동일 emulator에서 A1/B1/B2/A2 모두 3 cold processes, 24 new scrolls, 12 detail open/close 및 각 cycle 70 unique visible 확인.

| Arm | Startup TotalTime (ms) | Grid elapsed (s) | Cycle frame p95 (ms) |
|---|---|---|---|
| A1 | 4452 / 1988 / 2558 | 106.05 / 73.21 / 89.91 | 350 / 300 / 250 |
| B1 | 1937 / 1703 / 1546 | 77.15 / 92.41 / 75.84 | 250 / 200 / 250 |
| B2 | 1776 / 1566 / 1882 | 75.91 / 76.29 / 109.09 | 300 / 250 / 250 |
| A2 | 1993 / 1551 / 1470 | 73.47 / 90.19 / 73.68 | 250 / 250 / 250 |
| A/B median (6 cycles each) | 1990.5 → 1739.5 | 81.795 → 76.72 | 250 → 250 |

판정: 실제 grid 경과 중앙값 약 6.2% 감소, frame p95 중앙값 동일. 첫 A1 cold가 느리고 A2가 빨라지는 순서/시스템 warm-up 영향, 표본 적음, 양쪽 jank 98–100% 수준. 유의한 frame 개선이나 ANR 원인 해결이라고 주장하지 않는다. 실제 파일 동등성과 UI thread decode 제거 및 중복 작업 억제 근거로 B를 후보에 유지한다. 이 결과는 물리 펜 지연과 무관하다. 임시 hard-coded paired job 제거, 공통 진단 helper 및 측정 기록 보존. 기존 release workflow를 board parent 7d0adbfc03ce11ae387a18798a1558305686cc29의 정확한 blob으로 복원하고 CI 재검증. #111 이후 기존 ANR 보류 유지.

### 2027-01-02 paired parser review repair

A later separate rapid-navigation launch adds another `TotalTime` line. Extract only the three explicitly numbered `cycle=N launch=` blocks, reject missing/duplicate startup or cycle and preserve the existing frame, detail and success-marker checks. Seven host unittest cases pass (legacy, rapid launch, missing/duplicate time, duplicate cycle, incomplete detail, missing success marker). Replay actual targeted job 164865077105 log body excluding runner timestamp prefixes: measured 3651/2438/2755 ms, excluded 2908 ms rapid navigation. Original UI sampling unchanged. No fresh paired emulator performance claim.
