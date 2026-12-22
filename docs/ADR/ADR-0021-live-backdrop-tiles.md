# ADR-0021 펜 입력 중 하위 합성 타일

기준은 PR #29 병합본 516359a이다. 기존 8K~40K 실험과 구분하여 Studio의 실시간 입력 경로에 적용한다. 새 파일 형식이나 편집 가능 크기를 추가하지 않는다.

## 적용 경계

StudioCanvasView의 펜 입력 → DrawingEngineController.beginLiveStroke → LiveStrokeComposite.begin → LiveStrokePreview.add/finish → showPreviewChanges → LiveStrokeComposite.update 순서다. 첫 화면은 기존 합성본으로 시작한다. 펜이 바꾼 문서 좌표 사각형에 필요한 하위 합성만 LiveBackdropTiles에 저장한다. 화면 이동과 회전·미러링은 기존처럼 완성된 미리보기에 적용한다. 화면 밖 대칭 자국도 갱신해 이동 시 누락을 피한다. 화면 전체를 뷰포트 크기로 대체하거나 원본 레이어를 희소화한 단계는 아니다.

- 활성 레이어 아래 표시되는 레이어가 모두 문서 크기 래스터 또는 참조이며 마스크·클리핑이 없을 때 적용한다. 그룹 표시·투명도·블렌드는 기존 LayerCompositor 규칙을 이용한다. 하위 소스가 없으면 배경색만 복구한다. 벡터·텍스트·클리핑·마스크·규격 외 하위 소스는 기존 전체 합성을 유지한다.
- 문서 격자 256×256, 최대 16개(ARGB 픽셀 4 MiB)로 시작한다. 마지막 사용 순서로 가장 오래된 슬롯을 덮어쓴다. 모서리 타일은 유효 영역만 복사한다. 타일은 소프트웨어 Canvas 내부에서만 동기적으로 읽고 획 종료 시 해제한다. 원본을 쓰지 않는 파생 캐시이므로 디스크 쓰기나 복구가 필요 없다. 화면과 다른 스레드에 이 버퍼를 직접 노출해서는 안 된다.
- LiveStrokePreview는 별도 오버레이를 처음 쓸 때 생성한다. 외부 작업 레이어에 직접 그리는 동안에는 만들지 않는다. 한 번 생성한 오버레이는 기존처럼 비워서 재사용한다. 첫 번째 합성 대상이 클리핑 레이어가 아니면 쓰이지 않는 하위 기준 레이어 복사도 생략한다.
- 활성·상위 레이어를 중간 이미지 없이 직접 그리는 대안은 WysiwygStrokeTest의 지우개 비교에서 최대 채널 차이 1이 발견돼 제외했다. 기존 자국, 선택·대칭·필압·기울기, SRC 복사와 마스크 계산을 유지한다. 비교 기준은 채널 차이 0이다.

## 남은 전체 캔버스 의존성

ADR-0018~0020의 경로를 다시 확인했다. 이번 변경은 아래의 파일·명령 계약에 관여하지 않는다.

| 영역 | 남은 비용과 다음 조건 |
|---|---|
| 화면·도구 | StudioCanvasView의 revision별 renderComposite, 스포이드, LiveStrokeComposite.bitmap과 작업 레이어, 선택 변형 미리보기, 필요시 별도 오버레이는 전체 이미지다. 넓은 dirty rect의 활성·상위 임시 이미지도 크다. 축소 mip, 회전·미러·화면 이동과 화면 밖 대칭 자국 검증이 필요하다. |
| 명령·기록 | DrawingEngineController는 레이어 생성·획·채우기·복제·병합·크기 변경에서 전체 할당 또는 복사를 수행한다. LayerUndoHistory는 타일 비교이지만 전체 스캔과 복원 복사를 한다. 벡터 원본 목록은 공유해도 VectorLayerCache는 레이어별 전체 이미지를 만든다. |
| 필터와 합성 | SmartFillEngine, LayerFilters, SelectionAndDeformEngine, 마스크·클리핑·텍스트, 웹툰·애니메이션은 전체 픽셀이나 프레임을 사용한다. 이웃 타일과 변환 역매핑, 혼합 브러시 샘플이 검증되기 전에는 원본을 교체하지 않는다. |
| 보존·출력 | .artium 미리보기·레이어 PNG 복원, 썸네일·자동 저장·체크포인트, 백업 2 GiB 한도, PNG 등 이미지 합성, PSD 평면, 타임랩스 문서 해상도 재생은 그대로다. 기존 원자 교체 및 실패 시 이전 파일 보존을 유지한다. 실험용 .atr1은 연결하지 않는다. |

## 재현

- 정식 환경에서 `./gradlew :core:drawing:testDebugUnitTest --tests '*LiveBackdropTest' --tests '*WysiwygStrokeTest'` 후 전체 회귀 검사와 기기 검사를 실행한다. LiveBackdropTest는 Studio가 호출하는 컨트롤러·미리보기 순서로 4타일 접점에서 확정·undo·redo를 비교한다. 별도 1031×1033 사례에서 25타일을 순회한 뒤 첫 타일을 다시 요청하고 다섯 블렌드와 그룹 투명도, 문서 외부 잘림, 부분 타일, 별도 사례의 마스크·클리핑 전환과 오버레이 재사용을 검사한다.
- 로컬은 ADR-0019의 별도 JVM 환경이다. Linux OpenJDK 21, Kotlin 2.1.21 JVM 17, JUnit 4.13.2, Robolectric 4.14.1 API 35 NATIVE, OS 리소스와 대체 글꼴을 썼다. tools/raster/LiveBackdropProbe.kt를 드로잉 테스트 클래스패스에서 컴파일한 후 동일한 probe를 두 엔진에 대해 교대로 별도 JVM에서 실행한다. `java -Xmx512m -cp "$CP" org.junit.runner.JUnitCore com.pashkite.artium.core.drawing.LiveBackdropProbe`를 사용한다. 로컬은 android-all 15-robolectric-12650502를 지정해 오프라인으로 실행했다. 최대 RSS는 자식 JVM의 Linux wait4로 기록한다.

## 결과

수정 후 드로잉 테스트 27개 클래스와 CanvasSizeValidatorTest를 합쳐 116개 통과했다. Android SDK와 adb가 없어 정식 Gradle 빌드, Compose 터치·펜·스크린샷, 기기 검사는 실행하지 못했다. PR #29의 검사 결과는 이번 변경의 검증에 포함하지 않는다.

4096² 래스터 4층 중 아래 3층을 반투명 색으로 채우고 위에 65점짜리 G펜 한 획을 (2016,2016)에서 (2080,2080)까지 그렸다. 각 점마다 dirty rect를 합성했다. 기준과 변경판 각 3회 모두 확정 후 전체 합성본과 미리보기 픽셀이 일치했다. 열별 중앙값이며 시작 준비 시간은 live·preview 생성과 begin까지, 이동 시간은 점 65개 처리와 finish까지다. 원본 생성과 첫 전체 합성은 두 시간에서 제외했다.

| 항목 | main 516359a | 변경판 9d19485 |
|---|---:|---:|
| 하위 합성 Bitmap 픽셀 | 64 MiB | 1 MiB (4타일) |
| 별도 오버레이 픽셀 | 64 MiB | 0 |
| 획 준비 ms | 592.3 | 318.0 |
| 이동·종료 ms | 69.7 | 83.7 |
| 이동 직후 JVM 사용 힙 MiB | 104.4 | 91.1 |
| 프로세스 최대 RSS MiB | 967.1 | 867.9 |

픽셀 수치는 두 종류의 보유 Bitmap allocationByteCount 합산 대상이며 앱 전체 할당량이 아니다. 힙은 MemoryMXBean의 단일 표본이고 RSS에는 VM과 네이티브 그래픽, 확정 후 비교도 포함된다. 준비 시간은 530~728 ms와 136~334 ms로 편차가 컸다. 이동 구간은 기존 67~80 ms, 변경 74~88 ms로 중앙값이 늘었다. 첫 타일 생성은 begin에서 이동 시점으로 옮겨진다. 이 결과로 입력 지연 개선을 보장하지 않는다. 다음 검증은 실기기 장시간 획의 첫 점과 연속 점 지연을 구분한다.
