# Artium 콘텐츠 출처 및 라이선스 기록 (`CONTENT_SOURCES.md`)

Artium은 저작권과 출처 투명성을 최우선으로 합니다. 모든 번들 학습 자료와 외부 큐레이션 링크의 출처 및 라이선스를 아래와 같이 기록합니다.

## 1. 번들 오프라인 커리큘럼 및 시각 자산 (100% 자체 제작)
- **대상**: 20트랙 × 15단원 = 300개 정규 한국어 단원 (`F01-01`..`A05-15`), 600개 실습 과제 (`-G`/`-I`), 300개 벡터 획 시연(`demos.json`), 1,200개 단계·오답 도해(`diagrams.json`), 108종 오프라인 크로키 포즈 구성
- **저작자**: Artium Project (Original)
- **출처**: `https://github.com/pashkite/art`
- **라이선스**: MIT / Artium Original
- **무결성 검증**: `core/content/src/main/assets/curriculum/assets_manifest.json`에 전 1,500개 시각 자산의 SHA-256 해시 기록 및 `tools/content_validator/validate_curriculum.py`로 CI 자동 검증

## 2. 외부 자료실 큐레이션 링크 (105종 · `LINK_ONLY`)
모든 외부 참고 자료는 무단 재배포 없이 공식 원문 링크(`AcquisitionMode.LINK`, `RightsStatus.LINK_ONLY`) 또는 공식 API(`Wikimedia Commons imageinfo`)만 사용합니다.

| 제공처 | 링크 수 | 라이선스 정책 |
|---|---:|---|
| Wikimedia Commons | 15 | Public Domain / CC0 / CC BY / CC BY-SA |
| The Met Open Access | 15 | CC0 1.0 Public Domain |
| Smithsonian Open Access | 15 | CC0 1.0 Public Domain |
| Line of Action | 15 | Link Only (원본 사이트 이용약관 준수, 착의 필터 기본 권장) |
| Quickposes | 15 | Link Only (원본 사이트 이용약관 준수) |
| Sketchfab CC | 15 | CC0 / CC BY (Link Only) |
| Pexels / Unsplash Curated | 15 | Pexels License (Link Only) |
| **합계** | **105** | **100% 출처·라이선스 명시, 무단 크롤링 없음** |
