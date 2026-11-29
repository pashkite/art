# Artium 개발 진행 현황 (`PROGRESS.md`)

- **최종 갱신**: 2026-11-29 (`1.0.0-rc2` 실기기 피드백 기반 결함 수정 및 안정화 완료)
- **현재 버전**: `1.0.0-rc2` (`versionCode = 2`)
- **작업 브랜치**: `fix/1.0.0-rc2-device-validation`
- **정식 출시 준비 상태**: RC2 코드 수정·자동화 테스트·APK 빌드 완료, **갤럭시 탭 + S펜 실기기 재검증 대기** (`v1.0.0` 태그 미생성)

## 1.0.0-rc 실기기 테스트 결과 및 RC2 수정 내역
- **정상 확인(보호 대상)**: 펜을 뗄 때 선 끝점 입력(`ACTION_UP`) 정상, 팜 리젝션 정상 → 기존 로직 변경 없이 회귀 테스트 확보.
- **[문제 1 해결] 작품 저장·불러오기·자동 저장·PNG 내보내기·SAF 연동**:
  - `DrawingEngineController`에 `loadDocument()`, `resetNewDocument()`, `renameProject()`, `exportThumbnail()`, 투명 배경 지원 `renderComposite()`, 스냅샷 기반 스레드 안전 `saveAtomic()` 구현.
  - `StudioViewModel`에 앱 전용 `filesDir/artworks/<id>.artium`(SAF ZIP 백업과 100% 호환) 저장·불러오기·다른 이름으로 저장·이름 변경·삭제 확인·썸네일 생성·3.5초 디바운스 Mutex 자동 저장·`ON_STOP` 백그라운드 플러시·재실행 시 최근 작품 자동 복원 구현.
  - `GalleryMediaStoreExporter` 구현: Android 10+ `MediaStore.Images`(`Pictures/Artium`, `IS_PENDING`, 실패 시 삭제, `content://` 공유/보기) PNG 내보내기.
  - `StudioScreen` 상단 툴바에 **저장/내보내기 패널** 및 작품함 탭(썸네일·수정 시간·열기·이름변경·삭제 확인) 전면 연결.
- **[문제 2 해결] S펜 기울기 및 방향 브러시 표현**:
  - `StylusMotionExtractor`에 `InputDevice.getMotionRange()` 축 지원 판별, `AXIS_TILT`/`AXIS_ORIENTATION` 히스토리컬+현재 포인트 추출, `NaN`/무한대 방어, 캔버스 회전 보정 추가.
  - `BrushTiltDynamics` 및 `StrokeRasterizer` 확장: 기울기 지원 브러시(연필·목탄·마커·붓·수채·유화)에서 기울기에 따른 타원형 측면 자국 확대·방향 회전·농도/질감 변화 구현(G펜/에어브러시/지우개는 기존 동작 유지).
  - `BuildConfig.DEBUG` 전용 S펜 기울기/방향/필압/히스토리 실시간 진단 HUD 추가.
- **[문제 3 해결] 타임랩스 녹화 및 H.264 MP4 갤러리 저장**:
  - `Mp4VideoEncoder`를 기기 호환성이 높은 `COLOR_FormatSurface` + `createInputSurface()` + 16px 정렬 + `BUFFER_FLAG_CODEC_CONFIG` 필터링 + EOS 드레인 방식으로 전면 안정화.
  - `Mp4VideoValidator`(`MediaExtractor` + `MediaMetadataRetriever`)로 비디오 트랙·샘플·재생시간·해상도 검증 후에만 성공 처리.
  - `StudioScreen` 타임랩스 패널에 녹화 시작/일시정지/취소/종료 및 MP4 생성 진행률·`MediaStore.Video`(`Movies/Artium`) 갤러리 저장·재생·공유 버튼 연결.
