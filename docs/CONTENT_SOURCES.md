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
- **앱 사용 방식**: 작품 이미지를 앱에 넣지 않습니다. 제목·작가·연도·제공처·라이선스·확인일을 보여 주고 원본 페이지를 엽니다(인터넷 필요). 단원 학습 자체는 오프라인으로 완결됩니다.
- **정정 기록(2026-12-02)**: 이전 버전은 7개 사이트의 검색·분류 주소에 키워드를 붙인 105개 링크를 "검증된 큐레이션 105종, 100% 출처·라이선스 명시"로 표기했으나, 개별 작품이 아니고 링크 확인 기록도 없었습니다. 이 목록을 제거하고 위 방식의 개별 작품으로 교체했습니다.

## 3. 아직 채우지 못한 외부 자료 요구사항
- 확인일·무료/유료·로그인 여부가 붙은 외부 강좌 링크 100개 이상(명세 §87): 미착수.
- 개별 재사용 허가를 확인한 옷 입은 인물 실사 사진 30장 이상(명세 §65): 미착수.
- 재작성하지 않은 12개 트랙(H02~A05)의 단원 참고 자료: 미착수.
