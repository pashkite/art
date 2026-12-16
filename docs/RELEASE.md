# 배포 안내 (`RELEASE.md`)

최종 갱신: 2026-12-16. 목표: 다른 사람이 설치해 써도 문제없는 배포판.

## 1. 앱에 이미 갖춰진 것
| 항목 | 내용 | 확인 방법 |
|---|---|---|
| 배포용 빌드 | R8 코드·리소스 축소, `isDebuggable = false`, 버전 1.0.0-rc3(코드 3) | `release.yml` |
| 대상 Android 버전 | `targetSdk = 36`(Android 16). Google Play는 2026-08-31부터 새 앱·업데이트에 API 36 이상을 요구한다. Robolectric 테스트는 API 35로 실행(4.14 지원 범위) | `app/build.gradle.kts`, `robolectric.properties` |
| 서명 키 | 저장소에 넣지 않는다. CI 비밀값으로만 받고, 없으면 서명 없이 빌드(검사용) | `app/build.gradle.kts` |
| 개인 학습용 자료 차단 | `personalUseOnly` 그림이 하나라도 있으면 배포용 빌드 실패(ADR-0005). 현재 0개 | `checkNoPersonalUseMaterials` |
| 실행·충돌 검사 | 에뮬레이터(API 36 태블릿·휴대폰)에 설치·실행 후 고정 시드 3개 × 무작위 조작 4000회, 충돌·ANR이 있으면 실패 | `release.yml`, `.github/scripts/smoke-test.sh` |
| 충돌 기록 | 기기 안에만 저장, 다음 실행 때 안내, 사용자가 원할 때만 공유 | `CrashLog`, `CrashLogTest` |
| 개인정보 | 인터넷 권한 없음, 위험 권한 없음, 수집 정보 없음 | `docs/PRIVACY_POLICY.md`, 앱 설정 → 앱 정보 |
| 라이선스 고지 | 오픈소스 라이선스·참고 그림 출처를 앱 안에서 표시 | 앱 설정 → 앱 정보, `THIRD_PARTY_NOTICES.md` |
| 정직한 기능 | 연결되지 않은 AI 첨삭 화면을 숨김(KNOWN_ISSUES G18) | 설정·평가 화면 |
| 백업 | 백업 파일 내보내기·복원, 구글 드라이브 백업. 백업에 앱 실제 버전 기록 | 설정 → 백업 |

## 2. 출시 전에 반드시 남은 것 — 소유자만 할 수 있음
AGENTS.md에 따라 계정 생성·결제·키 입력·공개는 소유자 승인 사항이라 에이전트가 하지 않았다.

1. **업로드 키 만들기** (한 번만. 잃어버리면 같은 앱으로 업데이트를 못 하니 안전한 곳에 백업)
   ```bash
   keytool -genkeypair -v -keystore artium-upload.jks -alias artium -keyalg RSA -keysize 4096 -validity 10000
   ```
   ```bash
   base64 -w0 artium-upload.jks > artium-upload.jks.b64
   ```
2. **GitHub 비밀값 4개 등록** (저장소 → Settings → Secrets and variables → Actions)
   - `ARTIUM_RELEASE_KEYSTORE_BASE64`: 위 `.b64` 파일 내용
   - `ARTIUM_RELEASE_STORE_PASSWORD`, `ARTIUM_RELEASE_KEY_ALIAS`(`artium`), `ARTIUM_RELEASE_KEY_PASSWORD`
   - 등록하면 `release.yml`이 서명된 `app-release.apk`와 `app-release.aab`를 만든다.
3. **Google Play Console 개발자 계정**(등록비 25달러, 본인 확인). 새 개인 계정은 출시 전에 비공개 테스트(테스터 12명 이상, 14일)가 필요할 수 있다.
4. **개인정보 처리방침 공개 주소**: `docs/PRIVACY_POLICY.md`와 같은 내용의 웹 페이지를 만들어 두었다(claude.ai 아티팩트 https://claude.ai/artifact/9g7WP58RGqVwojmFRTEt8C, 현재 소유자만 볼 수 있음). 소유자가 그 페이지의 공유 메뉴에서 "링크가 있는 모든 사람" 공개로 바꾼 뒤, 그 주소를 Play Console에 입력한다. 다른 공개 위치에 올려도 된다.
5. **실기기 확인**: `docs/KNOWN_ISSUES.md` 1·5절과 G02~G17. 통과 전에는 이름에 `rc`를 유지한다(AGENTS.md).
6. **성인 누드 참고 자료 기본값 결정**: ADR-0003에 따라 기본 켜짐이다. 일반 공개 시에는 콘텐츠 등급(예술적 맥락의 비성적 노출)이 올라갈 수 있다. 기본값을 끔으로 바꿀지 소유자가 정한다.
7. **정식 버전 표시**: 5가 끝나면 `versionName`을 `1.0.0`으로 바꾸고 `v1.0.0` 태그를 붙인다(`release.yml`이 태그에서도 실행됨).

## 3. Play Console 입력 초안
### 3.1 데이터 보안(Data safety)
- 데이터 수집: **아니요**(어떤 사용자 데이터도 수집·공유하지 않음)
- 이유: 인터넷 권한이 없고, 모든 데이터는 기기 안에 저장됨. 내보내기·공유·드라이브 백업은 사용자가 직접 고른 곳으로 기기의 다른 앱이 처리.
- 데이터 암호화 전송: 해당 없음(전송 없음)
- 데이터 삭제 요청: 앱 삭제 또는 '앱 데이터 삭제'로 모두 지워짐

### 3.2 콘텐츠 등급 설문 참고
- 폭력·도박·약물·사용자 간 소통·위치 공유: 없음
- 노출: 미술관 소장 고전 조각·인체 습작의 비성적 노출(설정에서 끌 수 있음, 2-6 참조)
- 광고: 없음, 인앱 결제: 없음

### 3.3 스토어 등록 정보 초안
- 앱 이름: Artium — 그림 공부와 드로잉
- 짧은 설명(80자 이내): 기초부터 캐릭터까지 단계별로 배우고, 오프라인 드로잉 스튜디오에서 바로 그려요.
- 자세한 설명:
  - 300개 단원의 단계별 커리큘럼: 선·도형·원근·명암부터 인체·얼굴·캐릭터까지
  - S펜 필압·기울기를 쓰는 드로잉 스튜디오: 레이어, 연필·잉크·마커 브러시, 손떨림 보정, 대칭·자·원근 가이드
  - 그리는 과정을 타임랩스 영상으로 저장
  - 3D 마네킹 자세 참고, 종이 스케치 사진 비교
  - 광고·회원가입 없이 인터넷 연결 없이도 동작, 그림은 기기 밖으로 나가지 않음
- 카테고리: 교육(또는 예술 및 디자인)
- 스크린샷: 태블릿 가로·휴대폰 세로 각 4장 이상 — 실기기에서 소유자가 촬영

## 4. 배포 절차 (2가 끝난 뒤)
1. `main`에 병합 → `release.yml` 통과 확인(서명된 APK·AAB, 무작위 조작 검사).
2. 산출물 `artium-release-<번호>`에서 `app-release.aab`를 내려받아 Play Console의 비공개 테스트 트랙에 올린다. `mapping.txt`도 함께 올리면 충돌 위치가 읽힌다.
3. 테스트 기간이 끝나고 실기기 확인을 통과하면 프로덕션으로 승격.
