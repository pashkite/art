# ADR-0122: 동일 CI 에뮬레이터에서 자료실 decode 후보 A-B-B-A 비교

## 배경
ADR-0119와 ADR-0120은 별도 GitHub runners에서 실제 동일 자료실 시나리오 및 CI 모두 통과했다. A(b188446f) tablet startup 3299/2304/1548ms, grid frame p95 300/250/250ms; B(fba6379) startup 4797/2987/3004ms, grid p95 350/300/350ms. B의 grid 변경은 자료실 진입 전 startup에도 영향을 줄 수 있는 CPU/runner 편차와 분리해서 측정해야 한다. 기존 host JPG 70개 동등성/CPU caller 감소가 실제 tablet 화면 속도 개선을 의미하지 않는다.

## 결정
한 번만 PR #111에서 추가 진단 job을 실행한다. 기존 release build, Monkey, targeted reference UI, Android/device/screenshot 검증은 변경하지 않는다. 이전 성공한 release run 53159700248 (b188446f54c977573b29b3f6f76427a89695ba3b, smoke-input-330) 및 53167082102 (fba637952b38f6a8a266099a41fea467c65b9153, smoke-input-331)의 정확한 APK을 읽기 전용 CI 토큰으로 내려받는다. run head 및 성공 여부 검증, APK hash 기록. 동일 일회용 GitHub API36 tablet emulator에서 A→B→B→A 순서로 기존 3-cycle 스크립트를 그대로 실행한다. 각 arm 전 CI/qemu 조건 확인 후 해당 테스트 app만 제거하고 새로 설치한다. 각 arm 모든 결과 및 app ANR trace 독립 보존, 한 arm이라도 실패하면 실패. 양쪽 각각 6 cold startups, 48 new scrolls 및 24 details; 모든 cycle 원자료 및 cycle p95 중앙값(전체 frame pooled percentile 아님)을 기록한다. 시스템/GPU 지연이 여전히 가능하며 S Pen 검증이 아니다. 이전 APK artifacts의 보존기간은 2027-01-04까지이며, 이 임시 비교 job은 결과 확인 후 병합 전 제거한다.

## 검증
Bash syntax, Python compile, 원래 release YAML의 job/task 불변(추가 job만 존재), 실제 이전 log 형태 parser 검증 및 누락 detail 거부, fake ADB로 CI/qemu guard, 정확한 A-B-B-A 순서, 테스트 package만 uninstall, 실패 arm 결과 보존 및 후속 중단 확인. 실제 CI 비교 대기. 기존 ANR 원인 미확정/병합 보류 유지.
