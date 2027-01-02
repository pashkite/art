# ADR-0123: 홈 레퍼런스 초기 로딩을 UI 스레드에서 분리

## 배경
ADR-0122 이후에도 release tablet 별도 실행에서 cold TotalTime 6054ms가 관측되었다. 원래 tablet Monkey 12K 추가 성공(ANR 이후 108K 성공)은 재현되지 않았다는 뜻이며 해결 증거는 아니다. 홈 화면은 curriculum IO 분리 후에도 첫 composition에서 405,687-byte reference manifest를 readText/parse하고 croquis cover를 bitmap decode했다. 추천 레슨의 cover/thumbnail도 동일한 동기 API를 사용한다.

## 결정
기존 catalog의 first-match 순서/identity/empty fallback을 유지하며 manifest를 stream parse한다. cachedAll은 메모리 조회만 하고, allInBackground는 per-library coroutine Mutex로 cold 요청을 합쳐 IO worker에서 읽는다. 기존 동기 API와 bitmap cache/동시 decode 상한은 유지한다. 홈의 warmup은 catalog 도착 시 한 번만 안전 필터 후 선택하며 추천 레슨의 변경에 의해 다시 선택하지 않는다. 키가 바뀌면 기존 Compose state/효과도 바뀐다. HomeImageCard는 기존 170dp gradient/brush fallback과 버튼/레이아웃을 유지하고, 실제 bitmap이 도착하면 기존 이미지/설명으로 바뀐다. LessonThumbnail의 diagram 우선 및 240px fallback 유지. 다른 동기 reference 화면/시간제 croquis의 timer 동작은 본 후보에서 바꾸지 않는다.

## 검증
- JDK21/Kotlin2.1.21 실제 ReferenceImageLibrary 소스 + host asset/BitmapFactory stubs(ImageIO JPEG): manifest 384개 전체 객체 순서·값 동일. 8회 cold × 24 동시 요청, 매번 manifest open 1회/호출자 thread open 0회/동일 list instance. 기존 빈 파일 fallback 동일. 12개 실제 JPEG × 240/720px = 24쌍 픽셀 동등, 각각 4동시 요청에서 decode 1회, 호출자 IO 0회. Host sync parse caller allocation ~4.215MB; async 첫 호출 1.165MB, 이후 18.7–21KB(작업자 allocation 포함하지 않음); sync 7.45–31.81ms, async 6.61–67.31ms(24 coroutine 총 대기, 단순 속도 향상 주장 아님). Android native 동등성 및 Compose는 CI 대기.
- 실제 asset native regression에 full legacy parse parity 및 24 concurrent identity, safety filter 추가. 기존 background bitmap parity tests 유지.
- 별도 targeted reference UI 테스트에 tablet warmup 실제 non-nude croquis 이미지 accessibility title+author, visible bounds/안내 라벨 확인 추가. 최초 화면 도착 후 이미지 준비까지 대기 시간을 기록한다. 원래 24 scroll/12 detail 및 release Monkey 검사 유지. 이 추가 대기 때문에 이전 grid/전체 startup frame 수치와 직접 비교할 수 없다. Python selector 5개 host checks 성공(placeholder/잘못된 bounds 거부). 실제 Android 검증 대기.
- main은 #110, #111 이후 ANR hold 유지. 물리 S Pen latency 아님.
