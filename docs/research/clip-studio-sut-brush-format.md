# CLIP STUDIO 브러시(.sut) 파일 구조 조사 (2026-12-02)

사용자가 제공한 브러시 1개(`SAH_BrushSmear.sut`, 1.4MB)를 읽기 전용으로 열어 확인한 내용. 파일 자체는 저장소에 넣지 않는다(사용자 소유·배포 조건 미확인).
공식 문서가 없는 형식이므로 아래는 **이 파일 1개에서 관찰한 사실**이며, 다른 버전·브러시로 추가 확인이 필요하다.

## 1. 컨테이너
- 파일 전체가 **SQLite 3 데이터베이스**다. 테이블: `Manager`, `Node`, `Variant`, `MaterialFile`, `sqlite_sequence`.
- `Node`: 보조 도구 1개. `NodeName`(브러시 이름), `NodeVariantID`(현재 설정), `NodeInitVariantID`(초기 설정).
- `Variant`: 브러시 설정 한 벌이 한 행. 열 이름이 설정 이름이다(아래 2절).
- `MaterialFile.FileData`: 브러시가 쓰는 이미지 소재. 내용은 **tar 묶음**이며 안에 다음이 들어 있다.
  - `catalog.zip`, `info.zip`(메타데이터), `icedata/layerData.xml`(소재 정보: `BrushPattern` = 브러시 끝 모양, `PaperTexture` = 종이 질감, 타일링 여부 등)
  - `thumbnail/thumbnail.png`(미리보기, 일반 PNG)
  - `data/*.layer`: 실제 픽셀. `\x89C2F` 서명으로 시작하는 청크 형식(HEAD/DATA). 안에 PNG 조각이 있으나 단독으로 디코딩되지 않아, 원본 해상도 픽셀은 청크 해석이 더 필요하다.

## 2. 확인한 설정 열과 Artium 브러시 대응 (예시 값)
| .sut 열 | 값 | Artium 대응 |
|---|---|---|
| BrushSize / BrushSizeUnit | 400.0 / 0 | 크기(px) |
| Opacity | 77 | 불투명도 |
| BrushFlow | 46 | 농도(흐름) |
| BrushHardness | 100 | 경도 |
| BrushInterval | 0.1 | 간격 |
| BrushThickness / BrushRotation | 48 / 180° | 끝 모양 두께·회전 |
| BrushRotationEffector, BrushRotationRandomScale | 131 / 2 | 회전 무작위(효과기 해석 필요) |
| BrushUsePatternImage, BrushPatternImageArray | 1 / (288B) | 끝 모양 이미지(MaterialFile 참조) |
| TextureImage, TextureDensity, TextureScale2, TextureCompositeMode | (264B) / 97 / 15.0 / 4 | 종이 질감 |
| BrushMixColor, BrushMixAlpha, BrushMixColorExtension | 100 / 100 / 53 | 색 섞기(문지르기) |
| BrushBlur | 5.0 | 흐림 |
| BrushUseIn / BrushUseOut, In/OutLength | 0 / 0, 20 | 입·출 가늘게 |
| BrushUseSpray, BrushSprayDensity | 0, 8 | 흩뿌리기 |
| BrushUseWaterEdge | 0 | 수채 경계 |
| `*Effector` (BLOB) | 44~164B | 필압·기울기·속도 곡선. 형식 미해석 |

## 3. 가져오기 구현 판단
- 가능: 이름, 크기, 불투명도, 농도, 경도, 간격, 회전, 질감 배율·농도, 입출, 흩뿌리기 켜짐 여부, 미리보기 이미지.
- 추가 해석 필요: `*Effector` BLOB(필압 곡선), `.layer` C2F 청크의 원본 해상도 픽셀(현재는 300px 미리보기만 확실).
- 같은 동작 보장 불가: 색 섞기·수채 경계 같은 CLIP STUDIO 엔진 고유 효과. 가져오기 화면에 "다르게 동작할 수 있음"으로 표시한다(STUDIO_SPEC: 타 앱 브러시 완전 호환 주장 금지).
- 필요한 것: 서로 다른 종류의 .sut 샘플(펜, 연필, 수채, 에어브러시) 몇 개로 효과기와 C2F 청크 형식 교차 확인.

## 4. 추가 샘플 10개 비교 (2026-12-02, 사용자 제공 구글 드라이브 폴더)
모두 같은 구조(SQLite, `Node`/`Variant`/`MaterialFile`, 소재는 tar 묶음)로 열렸다. 기능별로 다른 열이 쓰인다.

| 브러시 | 핵심 설정 | 소재 |
|---|---|---|
| Kirakira, Spatter_Spray, Petals | `BrushUseSpray=1`(흩뿌리기), 밀도 1~5 | 끝 모양 1개 |
| Hand-Lace | `BrushRibbon=1`(끝 모양을 획 방향으로 이어 붙이는 리본), 회전 90° | 끝 모양 1개 |
| Drip, Rain-1, Petals | `BrushUseIn/Out=1`(입·출 가늘게) | Drip은 소재 4개(여러 모양 번갈아 찍기) |
| Doily-1, Outline_Sakura, Climbing_Ivy, Cloud-1 | 간격 67~150(스탬프형), 크기 100~982 | 일부 소재는 `layerData.xml`에 BrushPattern 태그가 없는 예전 형식 |
| SAH_BrushSmear | 색 섞기 100, 종이 질감, 합성 모드 2 | 끝 모양 + 종이 질감 |

구현 우선순위: 스탬프형(끝 이미지 + 간격 + 크기 + 회전) → 흩뿌리기 → 입·출 → 여러 모양 번갈아 찍기 → 리본 → 색 섞기(근사). 끝 이미지는 우선 `thumbnail.png`로 동작 확인 후 C2F 원본 픽셀 해석을 진행한다.

## 5. 샘플 브러시 라이선스와 사용 범위
| 파일 | 출처 | 조건(제공 문서 기준) | 앱에서의 사용 |
|---|---|---|---|
| SAH_BrushSmear.sut | github.com/MCMaricopaAZ/Brushes | CC0 1.0 | 앱 기본 브러시로 넣을 수 있음. 넣기 전에 저장소의 LICENSE 파일을 직접 확인(이 세션은 해당 GitHub 저장소 접근 권한이 없어 미확인) |
| Shooting Stars 10종 (Spatter_Spray, Drip, Hand-Lace, Doily-1, Kirakira, Cloud-1, Rain-1, Petals, Outline_Sakura, Climbing_Ivy) | shooting-stars.org (Samantha Newell) | 작품 제작에 사용 가능(상업 포함). 브러시 파일 재배포는 무료·원형 그대로·제작자 표기만 허용, **다른 브러시 모음에 포함 금지** | 앱에 넣지 않음. 가져오기 기능의 **로컬 시험용**으로만 사용하고 저장소에도 커밋하지 않음. 사용자가 직접 가져오는 것은 허용 |
