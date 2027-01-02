# ADR-0120: 자료실 썸네일 및 상세의 cold decode를 화면 스레드 밖으로 이동

## 배경
ADR-0118 고정 release 태블릿 검사가 3회 cold process, 신규 그림 24회 스크롤, 상세 12회 열기/닫기 성공했다. 각 cycle 70개 실제 그림이 표시됐고 app frame p95 300/250/200ms, 시작 am start -W TotalTime 3671/2112/2377ms. 에뮬레이터 GPU/시스템 지연도 존재하므로 물리 S Pen 성능 또는 기존 ANR 원인으로 해석하지 않는다. LibraryScreen의 grid와 detail은 Composition remember 안에서 직접 BitmapFactory decodeStream을 호출했다. 또한 전체 목록 filter가 매 asset마다 선형 byId 검색을 한다.

## 결정
원본 manifest, 순서, 안전 필터, 이미지 decode sampleSize와 48MiB LRU 유지. 불변 catalog와 first-match id index를 함께 게시. cold decode는 suspend IO로 보내고 프로세스 전체 background decode 최대 2개, 인스턴스별 고정 16개 stripe Mutex와 cache 재확인으로 중복 요청 감소. 기존 동기 API는 다른 화면과의 호환성 유지(그 경로의 병렬 decode는 해당 2개 제한 대상 아님). Grid와 detail의 상태 및 LaunchedEffect는 library/image/size로 동일 키를 사용하고 새 키에서 초기화; 취소된 효과에 이전 이미지 게시하지 않는다. 실제 이미지가 있으면 기존 contentDescription과 crop/fit 유지, 로딩 중엔 기존과 같은 grid bounds/텍스트 표시. 링크-only 및 decode 실패 fallback 유지. 레퍼런스 보드/다른 화면의 eager 구성 및 동기 decode는 별도.

## 검증
JDK21/Kotlin2.1.21 실제 old/new library, 384개 JPG 및 manifest. Android Context/AssetManager/LruCache/BitmapFactory만 파일 기반 host 대체(ImageIO 실제 JPEG subsampling); 동일 70개 320px decode 전후 픽셀 동일, 30개 동시 동일 key 요청 1회 actual file open, background 최대 2개, caller asset open 70→0, null fallback 및 cache identity. 실제 384 ids + missing ×3000 조회 4회: old 818–903ms, index 17.6–32.0ms. 70 image batch 2261→1190ms, caller 누적 alloc383,091,904→950,200B(전체 메모리 아님, worker 비용 존재). Android 픽셀/Compose/캐시 성능 확정 아님. 별도 Robolectric native graphics 테스트로 이미지 6개×2 크기 sync/async sameAs, 8개 중복 요청/cache identity 및 전체 manifest id/filter 검증 추가. 동일 release scenario 및 Android CI 대기. 기존 ANR 병합 hold 유지.
