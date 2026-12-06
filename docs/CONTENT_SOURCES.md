# Artium 콘텐츠 출처 및 라이선스 기록 (`CONTENT_SOURCES.md`)

Artium은 저작권과 출처 투명성을 최우선으로 합니다. 모든 번들 학습 자료와 외부 큐레이션 링크의 출처 및 라이선스를 아래와 같이 기록합니다.

## 1. 번들 오프라인 커리큘럼 및 시각 자산 (100% 자체 제작)
- **대상**: 20트랙 × 15단원 = 300개 정규 한국어 단원 (`F01-01`..`A05-15`), 600개 실습 과제 (`-G`/`-I`), 300개 벡터 획 시연(`demos.json`), 1,200개 단계·오답 도해(`diagrams.json`), 108종 오프라인 크로키 포즈 구성
- **저작자**: Artium Project (Original)
- **출처**: `https://github.com/pashkite/art`
- **라이선스**: MIT / Artium Original
- **무결성 검증**: `core/content/src/main/assets/curriculum/assets_manifest.json`에 전 1,500개 시각 자산의 SHA-256 해시 기록 및 `tools/content_validator/validate_curriculum.py`로 CI 자동 검증

## 2. 단원 참고 자료와 외부 자료실 (검증된 개별 작품, `LINK_ONLY`)
- **수집 방법**: `tools/content_validator/fetch_references.py`가 공식 공개 API에서만 단원별 작품을 찾습니다.
  - The Metropolitan Museum of Art Collection API(v1.1 검색 + 작품 기록): `isPublicDomain = true`(Met Open Access, CC0 1.0)인 작품만.
  - Wikimedia Commons MediaWiki Action API: 파일 메타데이터의 라이선스가 퍼블릭 도메인·CC0·CC BY·CC BY-SA인 파일만, 저작자와 라이선스 링크 기록.
- **확인**: 이미지 주소가 HTTP 200으로 열리는지, Commons 파일 문서가 HTTP 200인지, Met 작품은 공식 작품 API가 기록을 돌려주는지 확인합니다(Met 웹페이지는 자동 요청을 제한해 API 기록의 주소를 씀). 확인일을 레코드마다 남깁니다.
- **제외**: 태그·분류·제목에 누드 관련 단어가 있는 작품은 제외합니다(명세 §65, 기본은 착의 자료).
- **결과**: `core/content/src/main/assets/curriculum/references.json`(단원 화면의 "참고 자료")과 자료실 큐레이션 목록(`VerifiedReferenceData.kt`, 같은 데이터에서 생성).
- **앱 사용 방식(2026-12-02 변경)**: 확인된 작품 이미지를 앱에 넣는다(`tools/content_validator/bundle_images.py`). 긴 변 960px 이하 JPEG(품질 78)로 줄이고, 이미지마다 작가·제공처·원본 주소·라이선스·라이선스 주소·출처 표기 문구·수정 내역·SHA-256을 `core/content/src/main/assets/references/images.json`에 기록한다. 검증기가 모든 파일의 SHA-256을 다시 계산한다. 단원 카드·크로키·모작·자료실·레퍼런스 보드에서 오프라인으로 보이고, 원본 열기만 인터넷이 필요하다.
- **정정 기록(2026-12-02)**: 이전 버전은 7개 사이트의 검색·분류 주소에 키워드를 붙인 105개 링크를 "검증된 큐레이션 105종, 100% 출처·라이선스 명시"로 표기했으나, 개별 작품이 아니고 링크 확인 기록도 없었습니다. 이 목록을 제거하고 위 방식의 개별 작품으로 교체했습니다.

## 3. 아직 채우지 못한 외부 자료 요구사항
- 확인일·무료/유료·로그인 여부가 붙은 외부 강좌 링크 100개 이상(명세 §87): 미착수.
- 개별 재사용 허가를 확인한 옷 입은 인물 실사 사진 30장 이상(명세 §65): 미착수.
- 재작성하지 않은 12개 트랙(H02~A05)의 단원 참고 자료: 미착수.

## 4. 강좌 카탈로그 후보: 서브컬쳐(애니풍) 그림 유튜브 채널 (사용자 추천, 2026-12-02)
사용자가 실제로 보던 채널이다. 유튜브는 원본 링크만 허용(영상·자막 다운로드 금지, PRODUCT_SPEC 외부 자료 표). 이 작업 환경은 youtube.com에 접속할 수 없어 아래 주소는 웹 검색으로 찾았고, 2026-12-02에 사용자가 각 링크를 직접 열어 맞는 채널임을 확인했다. 카탈로그에 넣을 때 확인일로 이 날짜를 쓴다.

| 채널 | 후보 주소 | 근거 | 상태 |
|---|---|---|---|
| 샬이 Shal.E | https://www.youtube.com/channel/UCj1WyLpmoOg5jLIpy84Hh3Q (@shal.e8033) | 검색 결과의 채널 페이지, 집계 사이트(tubemon) 채널 ID 일치. 포토샵 일러스트 채색 과정 | 사용자가 링크 직접 확인(2026-12-02) |
| 유콘 UKON | https://www.youtube.com/@ukon60 , https://linktr.ee/ukon60 , X https://x.com/ukon60 (치지직 방송은 "유콘" 검색) | 나무위키 '유콘(인터넷 방송인)'. X 프로필 "유콘💟버튜버/일러스트", "치지직에서 방송중" | 사용자가 링크 직접 확인(2026-12-02) |
| mikeymegamega | https://www.youtube.com/@mikeymegamega | 검색 결과의 채널 페이지. 애니 캐릭터 그리기 튜토리얼 | 사용자가 링크 직접 확인(2026-12-02) |
| 뉴이 | (없음) | 사용자가 채널 정지를 확인함 | 제외(링크 없음) |

관련 트랙: A01 일본풍 캐릭터 일러스트, A02 웹툰과 만화, H03 얼굴.

### 4-1. 추가 후보 (Claude가 웹 검색으로 찾음, 2026-12-02, 사용자 확인 전)
| 채널/자료 | 주소 | 근거 | 언어·조건 | 상태 |
|---|---|---|---|---|
| Art ClasShoo 클라슈(인슈) | https://www.youtube.com/@classhoo | 검색 결과의 채널 페이지. 게임 원화·캐릭터 일러스트 과정, 그림 고민 상담. 운영자 X @shaonav | 한국어, 무료(유료 강의 안내 포함) | 사용자 확인 필요 |
| Mark Crilley | https://www.youtube.com/@markcrilley | 검색 결과 채널 페이지와 위키백과. 만화·애니풍부터 사실화까지 그리기 강좌 | 영어, 무료 | 사용자 확인 필요 |
| Sophie-chan | https://www.youtube.com/channel/UCPI7Rm8rgXmZnYw12R2SkVw | 검색 결과 채널 페이지, 출판사 작가 소개. 만화 그리기 튜토리얼 | 영어, 무료 | 사용자 확인 필요 |
| 네오아카데미 (NEO ACADEMY) | https://www.youtube.com/channel/UCjb-oBKXwCu9pmObxwKe__Q (@neoaca 추정) | 사용자가 알던 아카데미로 확인(2026-12-02). 캐릭터 일러스트 학원 채널, 주간 라이브 강의. 집계 사이트(PLAYBOARD, Socialerus) 채널 ID 일치. 유료 강의: 패스트캠퍼스 협업 https://fastcampus.co.kr/category_neo | 한국어, 유튜브 무료 / 강의 유료 | 채널 주소 접속 확인 필요 |
| CLIP STUDIO TIPS "간단한 애니메이션풍 채색"(Nicca) | https://www.clipstudio.net/drawing/archives/163414 | 공식 강좌 사이트(명세가 허용한 CLIP STUDIO TIPS). 셀 채색 | 한국어, 무료 | 접속 확인 필요 |

제외: ArtSenpai(채널 설명이 스페인어이고 그림 강좌 외 내용 비중이 커 우선순위 낮음), 유료 클래스 예고 영상(강좌 본편이 아님).

## 5. 외부 후보 검증: 그록봇 수집 목록 (2026-12-02)
사용자가 그록봇에게 모으게 한 후보 96개(구글 드라이브 CSV 2개)를 원본에서 다시 확인했다. 결과: `tools/content_validator/external_candidates_grok_20261202.json`.
- **확인 방법**: The Met·Cleveland Museum of Art·Wellcome Collection은 각 기관 공식 API의 라이선스 필드, Wikimedia Commons는 파일 메타데이터(LicenseShortName), YouTube는 oEmbed(영상 존재·제목·채널), 그 밖의 강좌 페이지는 HTTP 200과 페이지 제목.
- **결과**: 92개 확인, 4개 제외·보류(YouTube 2개 삭제·비공개로 oEmbed 404, Commons 2개는 요청 제한으로 미확인 → 재시도).
- **이미지 39개**: Met CC0 9, Cleveland CC0 7, Wellcome PDM 8 + CC BY 9, Commons PD/CC0 3 + CC BY-SA 7(그중 일부는 요청 제한으로 미리보기 미확인). 확인된 이미지를 모두 눈으로 검토: 해부 도해, 성인 누드 습작, 손·옷 주름·표정 습작, 제스처 드로잉. 미성년자·성적 목적 자료 없음. 성인 누드 12개는 `adultNudity`로 표시.
- **CC BY / CC BY-SA**: 앱에서 보여 줄 때 작가·원본 링크·라이선스·수정 내역(크기 줄임)을 항상 함께 표시한다. BY-SA 자료를 줄인 이미지도 같은 라이선스로 표시한다.
- **링크 전용**: 강좌 페이지(CLIP STUDIO TIPS 26, YouTube 19, 기타 4)는 내용을 앱에 넣지 않고 원본 링크와 확인일만 강좌 카탈로그에 넣는다.

## 6. 앱에 넣은 이미지 현황 (2026-12-02)
- 157장(약 14MB): 단원 참고 자료 124, 그 밖의 인체 자료 33(Met·Cleveland CC0, Wellcome PDM·CC BY, Commons PD·CC0·CC BY-SA). 용도: 단원 124, 크로키 33, 모작·자료실 157. 성인 누드 19(설정으로 숨김 가능).
- 제외: 글자만 있는 해부서 도판 2장(EXT-025, EXT-026, 눈으로 확인 후). 
- 미완료: Commons 요청 제한으로 아직 받지 못한 5장(REF-F06-02-1, EXT-035~038) → `python3 -I tools/content_validator/bundle_images.py`를 다시 실행하면 빠진 것만 받는다.
- 크로키 사이트(Line of Action, Quickposes, Pose Library)의 사진은 넣지 않는다(사진 권리, 링크 전용).

## 7. 외부 후보 검증: 닷츠 수집 목록 (2026-12-06)
소유자가 닷츠(자료 조사 에이전트)에게 모으게 한 후보 670개(구글 드라이브 CSV 2개: 강좌 링크 424, 이미지 246)를 원본에서 다시 확인했다. 결과와 항목별 제외 이유: `tools/content_validator/external_candidates_dots_20261206.json` (변환: `import_dots_20261206.py`).
- **확인 방법**
  - 강좌: 페이지를 직접 열어 HTTP 200과 페이지 제목 확인. YouTube는 oEmbed로 영상 존재·제목·채널 확인.
  - 제목만으로 구분되지 않는 에듀코카·EBSi 32개: 본문에 강좌 이름이 있는지 추가 확인.
  - 이미지: 라이선스는 CSV를 믿지 않고 각 기관에서 다시 읽음.
    - 공식 API: Wikimedia Commons(50개씩 묶어 조회), The Met, Wellcome Collection, Cleveland Museum of Art.
    - 페이지 표기: OpenGameArt(License 칸), DVIDS·USGS·FWS(미국 연방정부 저작물 Public Domain).
- **결과: 강좌 398/424 채택**
  - 제외 26개: Proko 13(HTTP 405), John Muir Laws 13(HTTP 202). 두 곳 모두 자동 요청을 막아 원본 확인이 안 됨. 자동 차단 우회는 하지 않음.
- **결과: 이미지 233/246 채택**
  - 제외 13개: 미국 국립미술관(NGA) 정물화(HTTP 403, 라이선스를 원본에서 확인 못 함).
  - 채택분은 닷츠가 적은 라이선스와 모두 일치: CC BY-SA 4.0 73, Met CC0 48, CC0 39, 미국 연방정부 PD 33, PDM 19, CC BY-SA 3.0 9, CC BY 4.0 7, CC BY 3.0 4, CC BY 2.5 1.
- **앱 반영**
  - 강좌는 링크만 `core/content/src/main/assets/courses/courses.json`에 넣는다(자료실 "외부 강좌" 탭). 확인일·확인 방법·무료/유료·로그인 여부를 함께 넣는다. 강좌 본문·영상은 넣지 않는다.
  - 이미지는 `bundle_images.py`로 긴 변 960px JPEG로 줄여 `DOT-###`로 넣는다. 작가·원본·라이선스·수정 내역을 함께 기록한다.
  - 단원 하나가 아니라 과정(`trackIds`) 단위로 연결한다. 용도: 크로키·모작·자료실.
- **눈으로 검토(2026-12-06)**: 받은 229장을 모아 보기 화면으로 모두 확인했다. 미성년자 사진, 성적인 자료, 누드는 없었다.
  - 18장 제외: 경기장·거리 원경처럼 사람이 너무 작은 사진 14장, 너무 작은 스프라이트 띠 4장.
  - 5장은 인물이 작아 크로키에서만 뺐다.
  - 최종 213장(크로키 85장)이다. 위키미디어 요청 제한(HTTP 429)으로 2장(DOT-011, DOT-014)은 아직 못 받았다. `bundle_images.py`를 다시 실행하면 빠진 것만 받는다.
- **사람 사진**: Commons 일부는 "personality rights" 경고가 붙은 실존 인물 사진(운동선수 등)이다. 저작권 라이선스와 별개로 초상권이 있으므로 그림 연습 참고로만 쓰고, 상업 이용이나 인물을 알아볼 수 있는 재배포는 하지 않는다.
