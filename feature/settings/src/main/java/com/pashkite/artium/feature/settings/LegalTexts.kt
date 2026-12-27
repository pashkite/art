package com.pashkite.artium.feature.settings

/**
 * Texts shown under 설정 → 앱 정보. The privacy policy is kept in step with docs/PRIVACY_POLICY.md and
 * the licences with THIRD_PARTY_NOTICES.md (docs/RELEASE.md).
 */
object LegalTexts {
    const val PRIVACY_POLICY_KO = """시행일: 2026년 12월 16일

Artium(이하 '앱')은 사용자의 개인정보를 수집하지 않습니다.

1. 수집하는 정보
- 앱은 회원가입이 없고, 이름·이메일·전화번호·위치·연락처·광고 식별자를 수집하지 않습니다.
- 앱에는 인터넷 권한이 없어, 그림·학습 기록·설정을 개발자나 다른 서버로 보내지 않습니다.
- 광고, 분석 도구, 외부 오류 보고 서비스를 쓰지 않습니다.

2. 기기 안에 저장되는 정보
- 작품(그림, 레이어, 그리는 과정 기록), 학습 진도와 자가 점검 기록, 앱 설정, 사용자가 가져온 참고 그림, 종이 스케치 사진, 사용자 글꼴과 3D 모델.
- 이 정보는 사용자의 기기 안 앱 전용 공간에만 저장되며, 앱을 삭제하거나 '앱 데이터 삭제'를 하면 함께 지워집니다.
- 앱이 갑자기 종료되면 오류 기록(앱 버전, 안드로이드 버전, 기기 모델, 오류 위치)이 기기 안에만 남습니다. 그림이나 개인 정보는 들어 있지 않으며, 다음 실행 때 안내 후 지울 수 있습니다.

3. 사용자가 직접 내보내는 경우
- 갤러리 저장(PNG·영상), 공유, 백업 파일 내보내기, 구글 드라이브 백업은 사용자가 직접 고른 곳으로만 저장됩니다.
- 구글 드라이브 백업은 사용자가 고른 드라이브 파일에 기기의 구글 드라이브 앱이 올립니다. 앱이 구글 계정 정보에 접근하지 않습니다.
- 오류 기록 보내기는 사용자가 누를 때만 공유 창이 열리며, 보낼 곳은 사용자가 고릅니다.
- 외부 강좌·자료 링크를 누르면 기기의 브라우저로 그 사이트가 열립니다. 그 사이트의 개인정보 처리는 해당 사이트의 방침을 따릅니다.

4. 권한
- 앱은 별도의 위험 권한(카메라, 저장공간, 위치 등)을 요청하지 않습니다.
- 사진·파일은 안드로이드의 사진 선택기와 파일 선택 창으로 사용자가 고른 항목만 엽니다. 종이 스케치 촬영은 기기의 카메라 앱이 찍어 앱에 넘겨줍니다.

5. 아동
- 앱은 아동의 정보를 따로 수집하지 않습니다(어떤 정보도 수집하지 않습니다).

6. 변경
- 이 방침이 바뀌면 앱 업데이트와 함께 이 화면에 알립니다.

7. 문의
- 앱을 내려받은 스토어의 개발자 연락처로 문의해 주세요."""

    const val OPEN_SOURCE_KO = """Artium은 아래 오픈소스 라이브러리를 사용합니다. 이 라이브러리들은 Apache License 2.0을 따릅니다.

- Kotlin 표준 라이브러리, kotlinx.coroutines, kotlinx.serialization — JetBrains
- AndroidX Core, Activity, Lifecycle, Navigation, Room, DataStore, Hilt Navigation — Google / Android Open Source Project
- Jetpack Compose (UI, Material 3, Material Icons) — Google / Android Open Source Project
- AndroidX Ink, Input Motion Prediction — Google / Android Open Source Project
- Dagger / Hilt — Google
- OkHttp, Okio — Square, Inc.

Apache License 2.0
Licensed under the Apache License, Version 2.0 (the "License"); you may not use these files except in compliance with the License. You may obtain a copy of the License at

https://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software distributed under the License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the License for the specific language governing permissions and limitations under the License.

앱에 포함된 글꼴 5종(주아, 도현, 검은고딕, 나눔명조, 나눔손글씨 펜)은 SIL Open Font License 1.1을 따릅니다. 글꼴 원본과 라이선스 전문은 앱에 함께 들어 있습니다. https://openfontlicense.org

커리큘럼 글, 도해, 붓질 시연, 크로키 자세 구성은 Artium 프로젝트가 직접 만든 것입니다."""

    const val IMAGE_CREDITS_KO = """앱에 들어 있는 참고 그림은 모두 공개 라이선스(CC0, 퍼블릭 도메인, CC BY, CC BY-SA) 자료입니다.

- 각 그림의 작가, 제공처, 원본 주소, 라이선스, 수정 내용은 자료실과 단원 화면의 그림 아래에 표시됩니다.
- CC BY / CC BY-SA 그림은 라이선스 조건에 따라 작가와 라이선스를 함께 표시합니다. 크기 조정·잘라내기 등 수정한 내용이 있으면 그림 아래 '수정'에 적었습니다.
- 주요 제공처: 메트로폴리탄 미술관(Open Access), 위키미디어 공용, OpenGameArt.org, 웰컴 컬렉션, 미국 국방영상정보서비스(DVIDS)·지질조사국(USGS) 등 미국 정부 저작물, 클리블랜드 미술관(Open Access).
- 외부 강좌·자료는 링크만 제공하며, 그 내용의 저작권은 각 제공자에게 있습니다."""
}
