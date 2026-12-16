# ADR-0014: 배포 준비 — 배포용 빌드, 실행 검사, 법적 고지, API 36

- **상태**: 채택
- **날짜**: 2026-12-16
- **계기**: 소유자 목표 "실배포가 가능하도록, 다른 사람들이 사용하는 데 문제가 없을 정도로"

## 1. 결정
1. **배포용 빌드**
   - R8 코드·리소스 축소, `isDebuggable = false`.
   - kotlinx.serialization·열거형 이름을 지키는 규칙(`proguard-rules.pro`).
   - 줄 번호는 남겨 충돌 기록을 읽을 수 있게 하고, `mapping.txt`는 CI 산출물로 보관.
2. **서명 키는 저장소에 넣지 않는다**
   - CI 비밀값(`ARTIUM_RELEASE_*`)으로만 받는다.
   - 없으면 서명 없는 빌드를 만들고, 검사용 사본만 공개 디버그 키로 서명한다.
3. **실행 검사(`release.yml`)**
   - 배포용 APK를 API 36 태블릿 에뮬레이터에 설치·실행한다.
   - 고정 시드 monkey 4000회를 돌리고, 충돌·ANR이 있으면 실패한다.
   - main, PR→main, 버전 태그, 수동 실행에서만 돌아 비공개 저장소 Actions 한도를 아낀다(ADR-0005).
4. **개인 학습용 자료 차단**: 배포용 빌드가 `personalUseOnly` 그림을 만나면 실패한다(ADR-0005를 빌드로 강제).
5. **충돌 기록**(`CrashLog`)
   - 기기 안에만 저장하고, 다음 실행 때 안내한다.
   - 공유는 사용자가 누를 때만 한다. 외부 충돌 수집 서비스는 쓰지 않는다(오프라인·외부 전송 금지 원칙).
6. **법적 고지**: 앱 설정 → 앱 정보에 개인정보 처리방침·오픈소스 라이선스·참고 그림 출처를 둔다. 문서 사본은 `docs/PRIVACY_POLICY.md`, `THIRD_PARTY_NOTICES.md`.
7. **정직한 기능**
   - 원격 호출이 연결되지 않은 AI 첨삭 화면을 숨긴다(G18).
   - 사용자에게 보이던 영어 열거형 이름(SYSTEM, KEEP_BOTH, FREE_DRAWING, OBJECTIVE)을 한국어로 바꾼다.
8. **targetSdk 36**
   - Google Play는 2026-08-31부터 새 앱과 업데이트에 Android 16(API 36) 이상을 요구한다.
   - Robolectric 4.14는 API 35까지만 지원하므로, 단위 테스트는 `robolectric.properties`로 API 35에서 돌린다.

## 2. 대안
- **Firebase Crashlytics 등 원격 충돌 수집**: 인터넷 권한·개인정보 수집이 생기고 AGENTS.md의 외부 전송 금지와 충돌해 기각했다.
- **서명 키를 저장소에 암호화해 넣기**: 키 노출 위험이 남아 기각했다. CI 비밀값만 쓴다.
- **monkey 대신 계측 UI 테스트 전부 작성**: 범위가 커 이번에는 monkey로 충돌·ANR을 넓게 잡는다. 화면별 계측 테스트는 후속 과제.
- **Robolectric 4.15 이상으로 올리기**: 모든 모듈 테스트 환경이 함께 바뀌어 위험이 커서 이번에는 API 35 고정으로 했다.

## 3. 소유자만 할 수 있는 것(AGENTS.md 승인 사항)
- 업로드 키 생성·비밀값 등록
- Play 개발자 계정(결제)
- 개인정보 처리방침 공개 주소
- 실기기 확인
- 성인 누드 참고 자료 기본값 결정

절차는 `docs/RELEASE.md` 2절에 있다.

## 4. 검증
- `Android CI`: lint, 단위 테스트(`CrashLogTest` 3개 포함), 디버그 APK.
- `Release build & device smoke test`: 배포용 APK·AAB 빌드, 에뮬레이터 실행 + monkey 4000회 무충돌.
