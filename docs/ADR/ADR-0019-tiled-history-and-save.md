# ADR-0019 제품 실행 취소와 파일 교체, 내부 희소 체크포인트

ADR-0018의 현재 코드 감사는 main 237f4ee 시점이다. 아래 두 경로만 제품에 적용한다. 크기 검증과 파일 읽기 형식은 유지한다.

## 제품 코드

- DrawingEngineController.execute → DocumentCommandApplier → LayerUndoHistory.record. 같은 크기의 변경 레이어를 256² 이하 조각 단위로 비교하고 타일마다 바뀐 픽셀을 감싸는 최소 사각형의 전후 Bitmap만 저장한다. 크기가 다른 경우와 레이어 삭제는 기존 기록 방식을 유지한다. undo와 redo는 현재 레이어를 한 번 복사하고 각 패치를 기존 SRC 방식으로 붙인다. 복원 성공 후에만 기록을 반대 스택으로 옮긴다. 새 기록 생성이 끝나면 redo를 비운다.
- 브러시 경계만으로 변경 범위를 추정하면 대칭·필터·채우기 등에서 누락 위험이 있다. 모든 픽셀을 검사하므로 시간 복잡도는 여전히 면적에 비례한다. 밀집 변경에는 조각 수만큼 객체와 Canvas 호출이 늘 수 있다. 최근 한 단계의 예산 초과 허용, 전체 레이어 복사, 기존 합성·벡터 캐시 비용은 남는다.
- StudioViewModel.saveCurrentProject 및 saveBeforeExit → saveNow (saveMutex) → persistCurrentLocked → DrawingEngineController.saveAtomic → ArtiumDocumentCodec.saveAtomic. 다른 이름 저장, 이름 변경, 복제, 생성 및 컨트롤러 체크포인트도 코덱을 쓴다. PNG 인코딩의 false, ZIP 종료, flush, fd.sync 및 이동 실패를 전파한다. 같은 디렉터리에 고유 임시 파일을 만들고 닫은 뒤 Files.move(ATOMIC_MOVE, REPLACE_EXISTING)로 게시한다. 원본 선삭제·덮어쓰기 복사 대체 경로를 제거했다. 원자 교체가 불가능한 파일 시스템에서는 저장 실패를 보고한다.
- 컨트롤러는 코덱 성공 후에만 저장 리비전을 반영한다. 이후 썸네일·영상 구간 로그·DB 변경까지 하나의 트랜잭션으로 묶지는 않는다. 부모 디렉터리 동기화, 전원 손실, 저장 전의 미기록 획, 3.5초 디바운스, 강제 종료 시 남는 임시 파일 회수는 미해결이다.

## 격리된 실험

SparseRaster.readRegion은 보이는 직사각형과 겹치는 타일만 조회해 호출자 배열에 복사한다. 빈 곳은 0으로 지운다. 화면 확대축소와 레이어 합성은 여전히 기존 경로다. checkpoint와 reopen은 독립 .atr1 파일에 버전 표식, 크기, 개수, 좌표, 고정 크기 ARGB 배열, CRC32를 순차 입출력한다. 누락·중복·범위·길이·예산·체크섬 오류에서 새 객체를 반환하지 않는다. CRC는 우발적 손상 검사용이다. 내부 단일 레이어 스냅샷이며 기록과 메타데이터는 포함하지 않는다. .artium 자동 저장이나 사용자 가져오기와 연결하지 않는다. 다시 열 때 모든 유효 타일이 예산 안에 들어야 한다. 작업본과 복구본은 별도 예산을 소비한다.

## 검증 결과

Linux OpenJDK 21, Kotlin 2.1.21, JVM target 17. SDK 부재로 Android Gradle 빌드는 불가했다. 별도 JVM에서 core/model과 core/drawing 실제 소스, 직렬화 플러그인, CanvasSizePresets와 테스트를 직접 컴파일했다. JUnit 4.13.2, Robolectric 4.14.1, API 35 android-all 15-robolectric-12650502를 오프라인으로 사용했다. 앱 매니페스트 없이 OS 리소스와 로컬 DejaVu Sans를 사용했다. 기본 그래픽 모드에서 복원 픽셀이 0으로 나온 테스트는 프로젝트의 기존 픽셀 테스트와 동일하게 NATIVE로 실행했다. 초기 네이티브 폰트 설정 오류도 해결했다. 드로잉 테스트 25개 클래스와 CanvasSizeValidatorTest 합계 109개 통과. 기기 테스트와 APK 빌드는 미실행이다.

- TiledHistoryTest는 1031×519의 모서리와 네 타일 접점에서 ClearLayer, undo, 저장, 재열기와 redo를 검사한다. UndoHistoryAndTimelapseTest는 실제 반투명 브러시와 지우개가 접점을 지나는 경우 전체 픽셀을 비교한다.
- 별도 Robolectric NATIVE 비교에서 같은 컨트롤러에 4096² 한 레이어를 주고 양 끝점 (0,0), (4095,4095)만 불투명하게 채운 뒤 ClearLayer를 실행했다. main의 LayerUndoHistory와 변경판 각각에서 undo/redo 픽셀을 확인했다. scratchA/B의 길이 합 × 4는 134,217,728 → 524,288 B, undoHistoryRetainedBytes()는 134,217,728 → 16 B였다. 두 점에 유리한 사례다. 객체 오버헤드, 레이어·렌더러 및 앱 메모리를 포함하지 않는다.
- AtomicDocumentFileTest와 CodecTimelapseAndMediaTest에서 쓰기·교체 예외 주입, 잘못된 추가 항목, 이전 바이트 보존과 재저장을 확인했다. 별도 자식 JVM에서 같은 파일 헬퍼로 테스트 문자열을 저장한 뒤 두 번째 동기화 후 이동 직전에 Runtime.halt(77)로 종료했다. 기존 바이트가 그대로였고 임시 파일 1개가 남았다. Android 프로세스 복구 검증은 별도다.
- SparseCheckpointTest는 세 크기에서 편집·지우기·undo/redo·부분 읽기·저장·재열기, 손상·누락·중복·메모리 예산 부족 후 기존 상태 보존을 검증한다.

### 희소 실험 측정 재현

각 크기별로 한 JVM에서 단일 레이어에 좌상단·우하단 반경 2와 (512,512) 반경 6의 원형 자국을 찍었다. 32² 영역 읽기, 중앙 지우기, undo, 저장, 별도 레이어로 재열기, 원본 redo를 수행했다. 각 1회 측정이다.

| 변 | 편집 레이어 최대 동시 배열 수 | JVM 사용 힙 표본 최댓값 B | 프로세스 최대 RSS KiB |
|---:|---:|---:|---:|
|8192|10|6,695,552|49,232|
|16384|10|6,695,312|48,988|
|40000|10|6,696,104|48,812|

원본 10장(2.5 MiB)은 지우기 중 준비 버전 포함 수치다. 재열기 시 원본 6장과 사본 6장이 함께 유지된다(3 MiB). 파일은 1,572,932 B다. JVM 힙은 MemoryMXBean의 여섯 시점 표본이며 순간 최고치와 다를 수 있다. RSS는 Linux 자식 프로세스 ru_maxrss다. 실제 기기의 메모리나 처리 속도와 구분한다.

```bash
D=core/drawing/src/main/java/com/pashkite/artium/core/drawing
kotlinc "$D/layer/SparseRaster.kt" "$D/codec/AtomicDocumentFile.kt" tools/raster/SparseProbe.kt -jvm-target 17 -include-runtime -d probe.jar
for side in 8192 16384 40000; do
  /usr/bin/time -v java -Xms8m -Xmx32m -XX:+UseSerialGC -jar probe.jar "$side"
done
```

이번 환경에서는 kotlinc 대신 같은 버전의 K2JVMCompiler와 별도 stdlib 클래스패스를 사용했고 RSS는 Python resource.getrusage로 읽었다. 정식 CI와 다음 단계 조건은 docs/NEXT_TASK.md 및 ADR-0018에 따른다.
