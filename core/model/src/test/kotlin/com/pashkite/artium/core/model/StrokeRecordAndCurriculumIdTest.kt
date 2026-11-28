package com.pashkite.artium.core.model

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.encodeToString
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class StrokeRecordAndCurriculumIdTest {

    @Test
    fun dualStrokeRecord_preservesRawStylusTelemetryIndependentlyOfAutoCorrectedRenderedPoints() {
        val raw = listOf(
            RawStylusPoint(0f, 0f, 100L, 0.4f, 0.2f, 0.5f, StylusToolType.STYLUS),
            RawStylusPoint(51f, 4f, 116L, 0.65f, 0.25f, 0.52f, StylusToolType.STYLUS),
            RawStylusPoint(100f, -2f, 132L, 0.55f, 0.22f, 0.51f, StylusToolType.STYLUS),
        )
        val autoCorrectedLine = listOf(Vec2(0f, 0f), Vec2(100f, 0f))

        val record = StrokeRecord(
            strokeId = ArtiumId.newUuid(),
            layerId = "layer-1",
            rawPoints = raw,
            renderedPoints = autoCorrectedLine,
            style = StrokeStyle(
                brushId = "ink-gpen",
                brushType = BrushType.INK_PEN,
                colorArgb = 0xFF000000,
                sizePx = 4f,
                stabilization = 70,
            ),
            isAutoCorrected = true,
            createdAtMs = 1_700_000_000_000L,
        )

        val json = ArtiumJson.encodeToString(record)
        val decoded = ArtiumJson.decodeFromString<StrokeRecord>(json)

        assertThat(decoded.isAutoCorrected).isTrue()
        assertThat(decoded.renderedPoints).hasSize(2)
        assertThat(decoded.rawPoints).isEqualTo(raw)
        assertThat(decoded.rawPoints[1].y).isEqualTo(4f)
        assertThat(decoded.rawPoints[1].pressure).isEqualTo(0.65f)
        assertThat(decoded.rawPoints[1].toolType).isEqualTo(StylusToolType.STYLUS)
    }

    @Test
    fun curriculumIdValidators_acceptAll300LessonsAnd600Exercises_andRejectInvalidIds() {
        assertThat(ArtiumId.TRACK_IDS).hasSize(20)

        var validLessons = 0
        var validExercises = 0
        for (track in ArtiumId.TRACK_IDS) {
            for (n in 1..15) {
                val lessonId = "%s-%02d".format(track, n)
                assertThat(ArtiumId.isValidLessonId(lessonId)).isTrue()
                assertThat(ArtiumId.trackIdFromLessonId(lessonId)).isEqualTo(track)
                assertThat(ArtiumId.orderIndexFromLessonId(lessonId)).isEqualTo(n)

                val expectedDifficulty = when (n) {
                    in 1..5 -> LessonDifficulty.BEGINNER
                    in 6..10 -> LessonDifficulty.PRACTICE
                    else -> LessonDifficulty.APPLIED
                }
                assertThat(ArtiumId.difficultyForLessonId(lessonId)).isEqualTo(expectedDifficulty)

                val guided = ArtiumId.guidedExerciseId(lessonId)
                val independent = ArtiumId.independentExerciseId(lessonId)
                assertThat(ArtiumId.isValidExerciseId(guided)).isTrue()
                assertThat(ArtiumId.isValidExerciseId(independent)).isTrue()
                validLessons++
                validExercises += 2
            }
        }
        assertThat(validLessons).isEqualTo(300)
        assertThat(validExercises).isEqualTo(600)

        // Invalid cases
        assertThat(ArtiumId.isValidLessonId("X01-01")).isFalse()
        assertThat(ArtiumId.isValidLessonId("F08-01")).isFalse()
        assertThat(ArtiumId.isValidLessonId("H06-01")).isFalse()
        assertThat(ArtiumId.isValidLessonId("S04-01")).isFalse()
        assertThat(ArtiumId.isValidLessonId("A06-01")).isFalse()
        assertThat(ArtiumId.isValidLessonId("F01-00")).isFalse()
        assertThat(ArtiumId.isValidLessonId("F01-16")).isFalse()
        assertThat(ArtiumId.isValidExerciseId("F01-01-X")).isFalse()
        assertThat(ArtiumId.isValidExerciseId("F01-01")).isFalse()

        // UUID helper
        val uuid = ArtiumId.newUuid()
        assertThat(ArtiumId.isValidUuid(uuid)).isTrue()
        assertThat(ArtiumId.isValidUuid("not-a-uuid")).isFalse()
    }

    @Test
    fun exerciseSessionContract_roundTripsCleanly() {
        val contract = ExerciseSessionContract(
            lessonId = "F01-01",
            exerciseId = "F01-01-G",
            kind = ExerciseKind.GUIDED,
            guideLevel = GuideLevel.FULL,
            guideSpecJson = """{"type":"straight_line","start":[100,100],"end":[500,100]}""",
            referenceAssetIds = listOf("asset-1"),
            demoStrokeAssetId = "demo-F01-01",
            evaluationPolicy = EvaluationPolicy.OBJECTIVE,
        )

        val encoded = ArtiumJson.encodeToString(contract)
        val decoded = ArtiumJson.decodeFromString<ExerciseSessionContract>(encoded)
        assertThat(decoded).isEqualTo(contract)
    }

    @Test
    fun timeUtils_groupsLocalDateAcrossTimezoneBoundaries() {
        // 2026-11-28T16:30:00Z is 2026-11-28 in UTC, but 2026-11-29 01:30 in Asia/Seoul (UTC+9).
        val epochMillis = Instant.parse("2026-11-28T16:30:00Z").toEpochMilli()

        assertThat(TimeUtils.toLocalDateKey(epochMillis, ZoneId.of("UTC"))).isEqualTo("2026-11-28")
        assertThat(TimeUtils.toLocalDateKey(epochMillis, ZoneId.of("Asia/Seoul"))).isEqualTo("2026-11-29")

        val seoulBounds = TimeUtils.localDayBoundsUtcMillis(
            localDate = LocalDate.of(2026, 11, 29),
            zoneId = ZoneId.of("Asia/Seoul"),
        )
        assertThat(epochMillis in seoulBounds).isTrue()
        assertThat(seoulBounds.last - seoulBounds.first + 1L).isEqualTo(TimeUtils.MILLIS_PER_DAY)
    }
}
