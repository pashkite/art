package com.pashkite.artium.core.content

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.EvaluationPolicy
import com.pashkite.artium.core.model.MasteryLevel
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
class CurriculumAndEvaluatorTest {

    @Test
    fun curriculumLoader_loadsAll300Lessons600ExercisesAndAssets() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bundle = CurriculumLoader(ctx).load()

        assertThat(bundle.lessons).hasSize(300)
        assertThat(bundle.exercises).hasSize(600)
        assertThat(bundle.demosByAssetId).hasSize(300)
        assertThat(bundle.diagramsByAssetId).hasSize(1200)
        assertThat(bundle.manifestEntries).hasSize(1500)

        val f0101 = bundle.lessons.first { it.id == "F01-01" }
        assertThat(f0101.title).isEqualTo("두 점 연결")
        assertThat(f0101.stepDiagramAssetIds).hasSize(3)
        assertThat(f0101.mistakeDiagramAssetIds).hasSize(1)
        assertThat(bundle.demosByAssetId[f0101.demoStrokeAssetId]).isNotNull()
    }

    @Test
    fun objectiveEvaluator_scoresAccurateGeometryHigh_andReturnsNullForRubricOnly() {
        val style = StrokeStyle("b1", BrushType.PENCIL, 1, 0xFF000000, 6f)

        // RUBRIC_ONLY must strictly return null score (no fake art score)
        val rubricRes = ObjectiveEvaluator.evaluate(
            policy = EvaluationPolicy.RUBRIC_ONLY,
            guideSpecJson = """{"targetType":"RUBRIC_COMPOSITION"}""",
            strokes = emptyList(),
        )
        assertThat(rubricRes.score).isNull()

        // Accurate line segment evaluation
        val lineSpec = """{"targetType":"LINE_SEGMENTS","segments":[{"x1":100,"y1":200,"x2":500,"y2":200}],"tolerancePx":25.0}"""
        val goodLine = StrokeRecord(
            strokeId = "l1",
            layerId = "layer1",
            rawPoints = (0..20).map { i ->
                RawStylusPoint(100f + i * 20f, 200f, i * 10L, 0.8f, 0f, 0f, StylusToolType.STYLUS)
            },
            renderedPoints = listOf(Vec2(100f, 200f), Vec2(500f, 200f)),
            style = style,
            createdAtMs = 1L,
        )
        val lineRes = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, lineSpec, listOf(goodLine))
        assertThat(lineRes.score).isAtLeast(90)

        // Accurate circle evaluation
        val circleSpec = """{"targetType":"CIRCLE","cx":500,"cy":500,"rx":200,"ry":200,"tolerancePx":30.0}"""
        val goodCircle = goodLine.copy(
            strokeId = "c1",
            rawPoints = (0..48).map { i ->
                val a = (i / 48.0) * 2.0 * PI
                RawStylusPoint(500f + (cos(a) * 200.0).toFloat(), 500f + (sin(a) * 200.0).toFloat(), i * 10L, 0.7f, 0f, 0f, StylusToolType.STYLUS)
            },
        )
        val circleRes = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, circleSpec, listOf(goodCircle))
        assertThat(circleRes.score).isAtLeast(90)
    }

    @Test
    fun masteryScheduler_advances1_3_7_14_withNoStreakPenalty() {
        val t0 = 1_000_000L
        val viewed = MasteryScheduler.onLessonViewed(null, "SKILL-F01-01", t0)
        assertThat(viewed.level).isEqualTo(MasteryLevel.EXPOSED)

        val p1 = MasteryScheduler.onExerciseCompleted(viewed, "SKILL-F01-01", objectiveScore = 85, nowMs = t0 + 1000)
        assertThat(p1.level).isEqualTo(MasteryLevel.PRACTICING)
        assertThat(p1.intervalDays).isEqualTo(3)

        val p2 = MasteryScheduler.onExerciseCompleted(p1, "SKILL-F01-01", objectiveScore = 90, nowMs = t0 + 2000)
        assertThat(p2.level).isEqualTo(MasteryLevel.PROFICIENT)
        assertThat(p2.intervalDays).isEqualTo(7)

        // After due date passes, becomes REVIEW_DUE without resetting attemptCount
        val later = MasteryScheduler.resolveEffectiveLevel(p2, nowMs = p2.reviewDueAtMs!! + 1000L)
        assertThat(later).isEqualTo(MasteryLevel.REVIEW_DUE)
        assertThat(p2.attemptCount).isEqualTo(2)
    }
}
