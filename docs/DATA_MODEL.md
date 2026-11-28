# Artium 데이터 모델 및 저장소 명세 (`DATA_MODEL.md`)

## 1. 식별자 및 시간 규약 (`:core:model`)
- **사용자 엔티티 ID**: UUID v4 문자열 (`ArtiumId.newUuid()`).
- **고정 커리큘럼 ID**:
  - 트랙 20종: `F01`–`F07`, `H01`–`H05`, `S01`–`S03`, `A01`–`A05`
  - 단원 300종: `<TrackId>-01` ~ `<TrackId>-15` (`01..05` 초급, `06..10` 연습, `11..15` 응용)
  - 실습 600종: `<LessonId>-G` (가이드), `<LessonId>-I` (독립)
- **타임스탬프**: 모든 저장 시각은 UTC `epochMillis: Long`이며, 일간 집계는 `TimeUtils.toLocalDateKey(epochMillis, zoneId)` (`YYYY-MM-DD`) 및 `localDayBoundsUtcMillis`를 사용합니다.

## 2. 이중 스트로크 모델 및 통합 명령 저널
- **`StrokeRecord`**: 보정·도형 자동 교정·벡터 편집 시에도 원시 필압/기울기/방위각 텔레메트리(`rawPoints: List<RawStylusPoint>`)를 렌더링 좌표(`renderedPoints: List<Vec2>`)와 분리하여 영구 보존합니다.
- **`DocumentCommand` (16종 봉인 계층)**: `AddStroke`, `EraseStroke`, `EditVectorControlPoint`, `FloodFill`, `AddLayer`, `DeleteLayer`, `ReorderLayer`, `UpdateLayerProps`, `MergeLayers`, `TransformSelection`, `LiquifyPush`, `MeshWarp`, `ColorAdjust`, `CheckpointMarker`, `UndoMarker`, `RedoMarker`.
  - 공통 메타데이터: `sequenceId`, `timestampMs`, `brushVersion`, `prngSeed`, `layerId`, `isPrivateOrReference`.
  - Undo/Redo, 자동 저장, 크래시 복구, 편집 로그 타임랩스(T02)가 단일 저널 형식을 공유합니다.

## 3. Room 데이터베이스 (`ArtiumDatabase`, Schema v1, `exportSchema = true`)
총 14개 테이블로 구성되며, 파괴적 마이그레이션(`fallbackToDestructiveMigration`)을 금지합니다. 번들 커리큘럼 갱신은 SQLite `INSERT ... ON CONFLICT DO UPDATE`(`@Upsert`)만 사용하여 사용자의 `attempts`와 `skill_progress`가 절대 삭제되지 않도록 보장합니다.

| # | 엔티티 | 테이블명 | 기본키 | 외래키 및 삭제 정책 | 주요 인덱스 |
|---|---|---|---|---|---|
| 1 | `LessonEntity` | `lessons` | `id` | — | `trackId`, `(trackId, orderIndex)`, `searchText` |
| 2 | `SkillEntity` | `skills` | `id` | — | `category` |
| 3 | `ExerciseEntity` | `exercises` | `id` | `lessonId -> lessons(id)` (`CASCADE`) | `lessonId`, `kind` |
| 4 | `AttemptEntity` | `attempts` | `id` | `exerciseId -> exercises(id)` (`RESTRICT`), `projectId -> projects(id)` (`SET_NULL`) | `exerciseId`, `projectId`, `createdAtMs` |
| 5 | `SkillProgressEntity` | `skill_progress` | `skillId` | `skillId -> skills(id)` (`RESTRICT`) | `reviewDueAtMs`, `level` |
| 6 | `ProjectEntity` | `projects` | `id` | — | `deletedAtMs`, `updatedAtMs`, `tagsText`, `name` |
| 7 | `AssetEntity` | `assets` | `id` | — | `tagsText`, `searchText`, `canonicalUrl`, `sha256`, `provider`, `category`, `rightsStatus` |
| 8 | `CollectionEntity` | `collections` | `id` | — | `name` |
| 9 | `CollectionAssetCrossRef` | `collection_assets` | `(collectionId, assetId)` | `collectionId` (`CASCADE`), `assetId` (`CASCADE`) | `collectionId`, `assetId` |
| 10 | `SessionEntity` | `sessions` | `id` | — | `status`, `startedAtMs` |
| 11 | `SessionItemEntity` | `session_items` | `id` | `sessionId` (`CASCADE`), `assetId` (`SET_NULL`), `projectId` (`SET_NULL`) | `sessionId`, `assetId`, `projectId` |
| 12 | `FeedbackEntity` | `feedbacks` | `id` | `attemptId -> attempts(id)` (`SET_NULL`) | `attemptId`, `provider`, `createdAtMs` |
| 13 | `StudyEventEntity` | `study_events` | `id` | — | `timestampMs`, `localDateKey`, `type` |
| 14 | `ReferenceBoardEntity` | `reference_boards` | `id` | `linkedProjectId -> projects(id)` (`SET_NULL`) | `linkedProjectId`, `updatedAtMs` |

## 4. 파일 격리, 30일 휴지통, 보안 및 SAF 백업
- **디렉터리 격리 (`ArtiumStoragePaths`)**: `files/artworks`, `files/trash`, `files/assets`, `files/timelapse`, `files/backup_staging`, `cache/artium_cache`, `noBackupFilesDir/artium_secrets.bin`.
- **휴지통 및 캐시**: `softDelete`는 `deletedAtMs`만 기록하며 30일 경과 항목만 `purgeExpiredTrash`로 영구 삭제합니다. `clearCache()`는 `cache/artium_cache`만 비우며 작품·휴지통·DB를 절대 건드리지 않습니다.
- **보안 (`SecretStoreImpl`)**: Android Keystore AES-256-GCM으로 사용자 선택형 API 키를 암호화하여 `noBackupFilesDir`에 저장하며, 로그 출력 및 SAF 백업에서 완전히 제외합니다.
- **SAF ZIP 백업/복원 (`BackupRepositoryImpl`)**: `manifest.json`(SHA-256 체크섬, `schemaVersion`, `excludesSecrets=true`)과 14테이블 스냅샷·허용 파일을 압축합니다. 복원 시 스테이징 추출, Anti-Zip-Slip 경로 검증, 미래 스키마 거부, 체크섬·디스크 여유 공간 검증, 충돌 미리보기(`KEEP_BOTH`/`MERGE_BY_ID`/`REPLACE`), 실패 시 DB·파일 동시 원자적 롤백을 수행합니다.
