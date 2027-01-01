package com.pashkite.artium.core.content

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.pashkite.artium.core.model.BrushType
import com.pashkite.artium.core.model.EvaluationPolicy
import com.pashkite.artium.core.model.MasteryLevel
import com.pashkite.artium.core.model.RawStylusPoint
import com.pashkite.artium.core.model.StrokeRecord
import com.pashkite.artium.core.model.StrokeStyle
import com.pashkite.artium.core.model.StylusToolType
import com.pashkite.artium.core.model.Vec2
import com.pashkite.artium.core.model.ArtiumJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
    fun streamedCurriculumEqualsOriginalStringDecodeAndCachesBackgroundResult() = kotlinx.coroutines.runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val loader = CurriculumLoader(ctx)
        val bundle = loader.loadInBackground()
        fun text(name: String) = ctx.assets.open("curriculum/$name.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
        assertThat(bundle.lessons).isEqualTo(ArtiumJson.decodeFromString<List<com.pashkite.artium.core.model.Lesson>>(text("lessons")))
        assertThat(bundle.exercises).isEqualTo(ArtiumJson.decodeFromString<List<com.pashkite.artium.core.model.Exercise>>(text("exercises")))
        assertThat(bundle.skills).isEqualTo(ArtiumJson.decodeFromString<List<com.pashkite.artium.core.model.Skill>>(text("skills")))
        assertThat(bundle.demosByAssetId).isEqualTo(ArtiumJson.decodeFromString<List<DemoStrokeSequence>>(text("demos")).associateBy { it.assetId })
        assertThat(bundle.diagramsByAssetId).isEqualTo(ArtiumJson.decodeFromString<List<DiagramSpec>>(text("diagrams")).associateBy { it.assetId })
        assertThat(bundle.manifestEntries).isEqualTo(ArtiumJson.decodeFromString<List<ContentAssetManifestEntry>>(text("assets_manifest")))
        assertThat(bundle.referencesByLessonId).isEqualTo(ArtiumJson.decodeFromString<List<LessonReference>>(text("references"))
            .filter { it.sourceUrl.startsWith("https://") }
            .flatMap { ref -> ref.lessonIds.map { it to ref } }
            .groupBy({ it.first }, { it.second }))
        assertThat(loader.load()).isSameInstanceAs(bundle)
        assertThat(loader.loadInBackground()).isSameInstanceAs(bundle)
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

    // ---------------- F01 authored content + evaluator extensions ----------------

    private val testStyle = StrokeStyle("b1", BrushType.PENCIL, 1, 0xFF000000, 6f)

    private fun strokeOf(id: String, pts: List<Vec2>, pressure: (Int, Int) -> Float = { _, _ -> 0.7f }) = StrokeRecord(
        strokeId = id,
        layerId = "layer1",
        rawPoints = pts.mapIndexed { i, p -> RawStylusPoint(p.x, p.y, i * 8L, pressure(i, pts.size), 0f, 0f, StylusToolType.STYLUS) },
        renderedPoints = pts,
        style = testStyle,
        createdAtMs = 1L,
    )

    private fun lerp(a: Vec2, b: Vec2, n: Int) = (0..n).map { i -> Vec2(a.x + (b.x - a.x) * i / n, a.y + (b.y - a.y) * i / n) }

    private fun num(o: JsonObject, k: String) = o[k]!!.jsonPrimitive.double.toFloat()

    /** Builds a "perfect learner" trace for a guide spec: exactly the target geometry. */
    private fun traceSpec(spec: JsonObject): List<StrokeRecord> = when (spec["targetType"]!!.jsonPrimitive.content) {
        "LINE_SEGMENTS" -> spec["segments"]!!.jsonArray.mapIndexed { i, el ->
            val o = el.jsonObject
            strokeOf("s$i", lerp(Vec2(num(o, "x1"), num(o, "y1")), Vec2(num(o, "x2"), num(o, "y2")), 24))
        }
        "CURVE_PATH" -> spec["curves"]!!.jsonArray.mapIndexed { i, c ->
            val cps = c.jsonArray.map { p -> Vec2(num(p.jsonObject, "x"), num(p.jsonObject, "y")) }
            strokeOf("c$i", ObjectiveEvaluator.sampleBezier(cps, 60))
        }
        "CIRCLE", "ELLIPSE" -> {
            val cx = num(spec, "cx"); val cy = num(spec, "cy"); val rx = num(spec, "rx"); val ry = num(spec, "ry")
            val rot = Math.toRadians((spec["rotationDeg"]?.jsonPrimitive?.double ?: 0.0))
            listOf(
                strokeOf("e", (0..72).map { i ->
                    val a = i / 72.0 * 2 * PI
                    val x = rx * cos(a); val y = ry * sin(a)
                    Vec2((cx + x * cos(rot) - y * sin(rot)).toFloat(), (cy + x * sin(rot) + y * cos(rot)).toFloat())
                }),
            )
        }
        "PRESSURE_RAMP" -> {
            val st = spec["start"]!!.jsonObject; val en = spec["end"]!!.jsonObject
            val profile = spec["expectedProfile"]!!.jsonPrimitive.content
            listOf(
                strokeOf("p", lerp(Vec2(num(st, "x"), num(st, "y")), Vec2(num(en, "x"), num(en, "y")), 30)) { i, n ->
                    val t = i / (n - 1f)
                    when (profile) {
                        "LIGHT_TO_HEAVY_TO_LIGHT" -> 0.1f + 0.85f * (1f - kotlin.math.abs(t - 0.5f) * 2f)
                        "HEAVY_TO_LIGHT" -> 0.95f - 0.85f * t
                        else -> 0.1f + 0.85f * t
                    }
                },
            )
        }
        else -> error("unexpected target type in F01: $spec")
    }

    @Test
    fun f01AuthoredExercises_perfectTraceScoresHigh_andEveryTargetIsObjective() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bundle = CurriculumLoader(ctx).load()
        val f01 = bundle.exercises.filter { it.lessonId.startsWith("F01-") }
        assertThat(f01).hasSize(30)
        for (ex in f01) {
            assertThat(ex.evaluationPolicy).isEqualTo(EvaluationPolicy.OBJECTIVE)
            val spec = ArtiumJson.parseToJsonElement(ex.guideSpecJson).jsonObject
            val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, ex.guideSpecJson, traceSpec(spec))
            assertWithMessage("${ex.id}: ${res.rubricSummaryKo}").that(res.score).isAtLeast(85)
        }
        // G and I targets differ for every lesson (new conditions, not a repeat).
        f01.groupBy { it.lessonId }.values.forEach { pair ->
            assertThat(pair.map { it.guideSpecJson }.toSet()).hasSize(2)
        }
        // Authored diagrams use the extended primitive set and render-ready fields.
        val f01Diagrams = bundle.diagramsByAssetId.values.filter { it.lessonId.startsWith("F01-") }
        assertThat(f01Diagrams).hasSize(60)
        assertThat(f01Diagrams.flatMap { it.primitives }.map { it.shape }.toSet())
            .containsAtLeast("LINE", "ARROW", "DOT", "POLYLINE", "RECT", "OVAL")
        f01Diagrams.flatMap { it.primitives }.filter { it.shape == "POLYLINE" }.forEach {
            assertThat(it.points.size).isAtLeast(4)
            assertThat(it.points.size % 2).isEqualTo(0)
        }
    }

    @Test
    fun f02AuthoredExercises_objectiveTargetsScoreHigh_rubricOnesCarryOwnChecklist() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bundle = CurriculumLoader(ctx).load()
        val f02 = bundle.exercises.filter { it.lessonId.startsWith("F02-") }
        assertThat(f02).hasSize(30)
        val objective = f02.filter { it.evaluationPolicy == EvaluationPolicy.OBJECTIVE }
        val rubric = f02.filter { it.evaluationPolicy == EvaluationPolicy.RUBRIC_ONLY }
        assertThat(objective.size).isAtLeast(24)
        for (ex in objective) {
            val spec = ArtiumJson.parseToJsonElement(ex.guideSpecJson).jsonObject
            // Observation exercises must show something to observe.
            assertWithMessage("${ex.id} has no reference model").that(spec["reference"]?.jsonArray?.size ?: 0).isAtLeast(1)
            val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, ex.guideSpecJson, traceSpec(spec))
            assertWithMessage("${ex.id}: ${res.rubricSummaryKo}").that(res.score).isAtLeast(85)
        }
        for (ex in rubric) {
            val spec = ArtiumJson.parseToJsonElement(ex.guideSpecJson).jsonObject
            val checklist = spec["checklistKo"]!!.jsonArray.map { it.jsonPrimitive.content }
            assertThat(checklist.size).isAtLeast(3)
            val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.RUBRIC_ONLY, ex.guideSpecJson, emptyList())
            assertThat(res.score).isNull()
            assertThat(res.detailsKo).isEqualTo(checklist)
        }
        f02.groupBy { it.lessonId }.values.forEach { pair -> assertThat(pair.map { it.guideSpecJson }.toSet()).hasSize(2) }
    }

    @Test
    fun f03AuthoredExercises_3dTargetsScoreHighWhenTraced_rubricOneCarriesChecklist() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bundle = CurriculumLoader(ctx).load()
        val f03 = bundle.exercises.filter { it.lessonId.startsWith("F03-") }
        assertThat(f03).hasSize(30)
        val objective = f03.filter { it.evaluationPolicy == EvaluationPolicy.OBJECTIVE }
        assertThat(objective.size).isAtLeast(29)
        for (ex in objective) {
            val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, ex.guideSpecJson, traceSpec(ArtiumJson.parseToJsonElement(ex.guideSpecJson).jsonObject))
            assertWithMessage("${ex.id}: ${res.rubricSummaryKo}").that(res.score).isAtLeast(85)
        }
        f03.filter { it.evaluationPolicy == EvaluationPolicy.RUBRIC_ONLY }.forEach { ex ->
            val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.RUBRIC_ONLY, ex.guideSpecJson, emptyList())
            assertThat(res.score).isNull()
            assertThat(res.detailsKo.size).isAtLeast(4)
        }
        f03.groupBy { it.lessonId }.values.forEach { pair -> assertThat(pair.map { it.guideSpecJson }.toSet()).hasSize(2) }
    }

    @Test
    fun f04AuthoredExercises_perspectiveTargetsScoreHighWhenTraced_andStayOnCanvas() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bundle = CurriculumLoader(ctx).load()
        val f04 = bundle.exercises.filter { it.lessonId.startsWith("F04-") }
        assertThat(f04).hasSize(30)
        val objective = f04.filter { it.evaluationPolicy == EvaluationPolicy.OBJECTIVE }
        assertThat(objective.size).isAtLeast(29)
        for (ex in objective) {
            val spec = ArtiumJson.parseToJsonElement(ex.guideSpecJson).jsonObject
            // Every target must be drawable on the 1080 x 1080 practice canvas.
            spec["segments"]!!.jsonArray.forEach { seg ->
                val o = seg.jsonObject
                for (k in listOf("x1", "y1", "x2", "y2")) {
                    assertWithMessage("${ex.id} $k").that(num(o, k)).isIn(com.google.common.collect.Range.closed(-5f, 1085f))
                }
            }
            val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, ex.guideSpecJson, traceSpec(spec))
            assertWithMessage("${ex.id}: ${res.rubricSummaryKo}").that(res.score).isAtLeast(85)
        }
        f04.filter { it.evaluationPolicy == EvaluationPolicy.RUBRIC_ONLY }.forEach { ex ->
            val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.RUBRIC_ONLY, ex.guideSpecJson, emptyList())
            assertThat(res.score).isNull()
            assertThat(res.detailsKo.size).isAtLeast(4)
        }
    }

    @Test
    fun f05AuthoredExercises_lightBoundariesScoreHighWhenTraced_andWrongLightScoresLower() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bundle = CurriculumLoader(ctx).load()
        val f05 = bundle.exercises.filter { it.lessonId.startsWith("F05-") }
        assertThat(f05).hasSize(30)
        val objective = f05.filter { it.evaluationPolicy == EvaluationPolicy.OBJECTIVE }
        assertThat(objective.size).isAtLeast(28)
        for (ex in objective) {
            val spec = ArtiumJson.parseToJsonElement(ex.guideSpecJson).jsonObject
            spec["segments"]!!.jsonArray.forEach { seg ->
                val o = seg.jsonObject
                for (k in listOf("x1", "y1", "x2", "y2")) {
                    assertWithMessage("${ex.id} $k").that(num(o, k)).isIn(com.google.common.collect.Range.closed(-5f, 1085f))
                }
            }
            val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, ex.guideSpecJson, traceSpec(spec))
            assertWithMessage("${ex.id}: ${res.rubricSummaryKo}").that(res.score).isAtLeast(85)
        }
        // Same sphere, different light: the guided terminator/shadow traced against the other light's target must lose.
        val g03 = f05.single { it.id == "F05-03-G" }
        val i03 = f05.single { it.id == "F05-03-I" }
        val wrongLight = traceSpec(ArtiumJson.parseToJsonElement(i03.guideSpecJson).jsonObject)
        val right = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, g03.guideSpecJson,
            traceSpec(ArtiumJson.parseToJsonElement(g03.guideSpecJson).jsonObject)).score!!
        val wrong = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, g03.guideSpecJson, wrongLight).score!!
        assertThat(wrong).isLessThan(right)
        f05.filter { it.evaluationPolicy == EvaluationPolicy.RUBRIC_ONLY }.forEach { ex ->
            val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.RUBRIC_ONLY, ex.guideSpecJson, emptyList())
            assertThat(res.score).isNull()
            assertThat(res.detailsKo.size).isAtLeast(4)
        }
    }

    /** Paints every colour region with [colorOf] using clipped horizontal marker passes, like a learner. */
    private fun paintRegions(spec: JsonObject, colorOf: (JsonObject) -> Long): List<StrokeRecord> {
        val brush = spec["brushPx"]?.jsonPrimitive?.double?.toFloat() ?: 40f
        val out = mutableListOf<StrokeRecord>()
        spec["regions"]!!.jsonArray.forEachIndexed { ri, el ->
            val r = el.jsonObject
            val poly = r["polygon"]!!.jsonArray.map { it.jsonPrimitive.double.toFloat() }.chunked(2).map { it[0] to it[1] }
            // A learner paints around a region's holes (e.g. the snow around the crow), as the generator's fills do.
            val holes = r["holes"]?.jsonArray?.map { h -> h.jsonArray.map { it.jsonPrimitive.double.toFloat() }.chunked(2).map { it[0] to it[1] } }.orEmpty()
            fun paintable(x: Float, y: Float) = ColorRegionEvaluator.inside(poly, x, y) && holes.none { ColorRegionEvaluator.inside(it, x, y) }
            val argb = colorOf(r)
            var y = poly.minOf { it.second } + brush / 2
            while (y <= poly.maxOf { it.second } - brush / 2 + 1) {
                var x = poly.minOf { it.first }
                var runStart: Float? = null
                while (x <= poly.maxOf { it.first } + 4f) {
                    val inside = paintable(x, y)
                    if (inside && runStart == null) runStart = x
                    if (!inside && runStart != null) {
                        val pts = lerp(Vec2(runStart, y), Vec2(x - 4f, y), 8)
                        out += strokeOf("r$ri-${out.size}", pts).let { s ->
                            s.copy(style = s.style.copy(brushType = BrushType.MARKER, colorArgb = argb, sizePx = brush))
                        }
                        runStart = null
                    }
                    x += 4f
                }
                y += brush * 0.8f
            }
        }
        return out
    }

    @Test
    fun f06AuthoredColorExercises_exampleAnswersScoreHigh_andOneColorForAllScoresLow() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bundle = CurriculumLoader(ctx).load()
        val f06 = bundle.exercises.filter { it.lessonId.startsWith("F06-") }
        assertThat(f06).hasSize(30)
        val color = f06.filter { ArtiumJson.parseToJsonElement(it.guideSpecJson).jsonObject["targetType"]!!.jsonPrimitive.content == "COLOR_REGIONS" }
        assertThat(color.size).isAtLeast(29)
        for (ex in color) {
            assertThat(ex.evaluationPolicy).isEqualTo(EvaluationPolicy.OBJECTIVE)
            val spec = ArtiumJson.parseToJsonElement(ex.guideSpecJson).jsonObject
            val regions = spec["regions"]!!.jsonArray.map { it.jsonObject }
            // Every region and its example answer stay on the 1080 canvas.
            regions.flatMap { r -> r["polygon"]!!.jsonArray.map { it.jsonPrimitive.double } }.forEach {
                assertWithMessage(ex.id).that(it).isIn(com.google.common.collect.Range.closed(0.0, 1080.0))
            }
            val good = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, ex.guideSpecJson,
                paintRegions(spec) { ColorScience.parseHex(it["example"]!!.jsonPrimitive.content) })
            assertWithMessage("${ex.id}: ${good.detailsKo}").that(good.score).isAtLeast(90)
            // Painting the whole picture with a single colour ignores every colour relation taught.
            val first = ColorScience.parseHex(regions.first()["example"]!!.jsonPrimitive.content)
            val flat = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, ex.guideSpecJson, paintRegions(spec) { first })
            assertWithMessage("${ex.id} one colour: ${flat.detailsKo}").that(flat.score!!).isLessThan(good.score!! - 15)
            // A grey picture names no hue: every exercise asks for colour, so it must not pass.
            val grey = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, ex.guideSpecJson, paintRegions(spec) { 0xFF808080 })
            assertWithMessage("${ex.id} all grey: ${grey.detailsKo}").that(grey.score!!).isAtMost(60)
            // With free colour off, the example answers are pickable from the palette.
            if (spec["freeColor"]?.jsonPrimitive?.content == "false") {
                val palette = spec["palette"]!!.jsonArray.map { it.jsonPrimitive.content.uppercase() }
                regions.forEach { r -> assertThat(palette).contains(r["example"]!!.jsonPrimitive.content.uppercase()) }
            }
        }
        f06.filter { it.evaluationPolicy == EvaluationPolicy.RUBRIC_ONLY }.forEach { ex ->
            assertThat(ObjectiveEvaluator.evaluate(EvaluationPolicy.RUBRIC_ONLY, ex.guideSpecJson, emptyList()).detailsKo.size).isAtLeast(4)
        }
    }

    @Test
    fun f07AuthoredCompositionExercises_placementsAndValuePlansScoreHigh_andOneColorScoresLow() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bundle = CurriculumLoader(ctx).load()
        val f07 = bundle.exercises.filter { it.lessonId.startsWith("F07-") }
        assertThat(f07).hasSize(30)
        assertThat(f07.count { it.evaluationPolicy == EvaluationPolicy.OBJECTIVE }).isAtLeast(29)
        for (ex in f07.filter { it.evaluationPolicy == EvaluationPolicy.OBJECTIVE }) {
            val spec = ArtiumJson.parseToJsonElement(ex.guideSpecJson).jsonObject
            when (spec["targetType"]!!.jsonPrimitive.content) {
                "LINE_SEGMENTS" -> {
                    spec["segments"]!!.jsonArray.forEach { seg ->
                        val o = seg.jsonObject
                        for (k in listOf("x1", "y1", "x2", "y2")) {
                            assertWithMessage("${ex.id} $k").that(num(o, k)).isIn(com.google.common.collect.Range.closed(-5f, 1085f))
                        }
                    }
                    val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, ex.guideSpecJson, traceSpec(spec))
                    assertWithMessage("${ex.id}: ${res.rubricSummaryKo}").that(res.score).isAtLeast(85)
                }
                "COLOR_REGIONS" -> {
                    val good = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, ex.guideSpecJson,
                        paintRegions(spec) { ColorScience.parseHex(it["example"]!!.jsonPrimitive.content) })
                    assertWithMessage("${ex.id}: ${good.detailsKo}").that(good.score).isAtLeast(90)
                    val first = ColorScience.parseHex(spec["regions"]!!.jsonArray.first().jsonObject["example"]!!.jsonPrimitive.content)
                    val flat = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, ex.guideSpecJson, paintRegions(spec) { first })
                    assertWithMessage("${ex.id} one colour: ${flat.detailsKo}").that(flat.score!!).isLessThan(good.score!! - 15)
                }
                else -> error("${ex.id}: unexpected target ${spec["targetType"]}")
            }
        }
        f07.filter { it.evaluationPolicy == EvaluationPolicy.RUBRIC_ONLY }.forEach { ex ->
            assertThat(ObjectiveEvaluator.evaluate(EvaluationPolicy.RUBRIC_ONLY, ex.guideSpecJson, emptyList()).detailsKo.size).isAtLeast(4)
        }
    }

    @Test
    fun h01AuthoredFigureExercises_constructionLinesScoreHighWhenTraced_andStayOnCanvas() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bundle = CurriculumLoader(ctx).load()
        val h01 = bundle.exercises.filter { it.lessonId.startsWith("H01-") }
        assertThat(h01).hasSize(30)
        val objective = h01.filter { it.evaluationPolicy == EvaluationPolicy.OBJECTIVE }
        assertThat(objective.size).isAtLeast(29)
        for (ex in objective) {
            val spec = ArtiumJson.parseToJsonElement(ex.guideSpecJson).jsonObject
            val coords = when (spec["targetType"]!!.jsonPrimitive.content) {
                "LINE_SEGMENTS" -> spec["segments"]!!.jsonArray.flatMap { s -> listOf("x1", "y1", "x2", "y2").map { num(s.jsonObject, it) } }
                "CURVE_PATH" -> spec["curves"]!!.jsonArray.flatMap { c -> c.jsonArray.flatMap { p -> listOf(num(p.jsonObject, "x"), num(p.jsonObject, "y")) } }
                else -> error("${ex.id}: unexpected target ${spec["targetType"]}")
            }
            coords.forEach { assertWithMessage(ex.id).that(it).isIn(com.google.common.collect.Range.closed(-5f, 1085f)) }
            val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, ex.guideSpecJson, traceSpec(spec))
            assertWithMessage("${ex.id}: ${res.rubricSummaryKo}").that(res.score).isAtLeast(85)
        }
        // The live-model croquis is self-checked against the figure checklist (PRODUCT_SPEC §91).
        h01.filter { it.evaluationPolicy == EvaluationPolicy.RUBRIC_ONLY }.forEach { ex ->
            val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.RUBRIC_ONLY, ex.guideSpecJson, emptyList())
            assertThat(res.score).isNull()
            assertThat(res.detailsKo.size).isAtLeast(4)
        }
    }

    /** Every objective exercise of an authored LINE_SEGMENTS track scores >= 85 when traced and stays on the canvas. */
    private fun assertLineTrackTracesScoreHigh(trackId: String, minObjective: Int = 29) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val bundle = CurriculumLoader(ctx).load()
        val track = bundle.exercises.filter { it.lessonId.startsWith("$trackId-") }
        assertThat(track).hasSize(30)
        val objective = track.filter { it.evaluationPolicy == EvaluationPolicy.OBJECTIVE }
        assertThat(objective.size).isAtLeast(minObjective)
        for (ex in objective) {
            val spec = ArtiumJson.parseToJsonElement(ex.guideSpecJson).jsonObject
            // Colour exercises are checked by the generator (the example answer must score >= 95).
            if (spec["targetType"]!!.jsonPrimitive.content == "COLOR_REGIONS") continue
            assertWithMessage(ex.id).that(spec["targetType"]!!.jsonPrimitive.content).isEqualTo("LINE_SEGMENTS")
            spec["segments"]!!.jsonArray.flatMap { s -> listOf("x1", "y1", "x2", "y2").map { num(s.jsonObject, it) } }
                .forEach { assertWithMessage(ex.id).that(it).isIn(com.google.common.collect.Range.closed(-5f, 1085f)) }
            val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, ex.guideSpecJson, traceSpec(spec))
            assertWithMessage("${ex.id}: ${res.rubricSummaryKo}").that(res.score).isAtLeast(85)
        }
        // Free creation (own character, own costume design) is self-checked (PRODUCT_SPEC §91).
        track.filter { it.evaluationPolicy == EvaluationPolicy.RUBRIC_ONLY }.forEach { ex ->
            val res = ObjectiveEvaluator.evaluate(EvaluationPolicy.RUBRIC_ONLY, ex.guideSpecJson, emptyList())
            assertThat(res.score).isNull()
            assertThat(res.detailsKo.size).isAtLeast(4)
        }
    }

    @Test
    fun h03AuthoredFaceExercises_constructionLinesScoreHighWhenTraced_andStayOnCanvas() = assertLineTrackTracesScoreHigh("H03")

    @Test
    fun h05AuthoredHairAndClothExercises_constructionLinesScoreHighWhenTraced_andStayOnCanvas() = assertLineTrackTracesScoreHigh("H05")

    // A02: the story, open skyline design, single-scene and full-episode lessons are self-checked in their independent exercise.
    @Test
    fun a02AuthoredWebtoonExercises_layoutLinesScoreHighWhenTraced_andStayOnCanvas() = assertLineTrackTracesScoreHigh("A02", minObjective = 26)

    @Test
    fun a03AuthoredPortraitExercises_shadingAndMeasuringLinesScoreHighWhenTraced_andStayOnCanvas() = assertLineTrackTracesScoreHigh("A03")

    // A04: the design brief and the final concept sheet are self-checked in their independent exercise.
    @Test
    fun a04AuthoredConceptArtExercises_constructionLinesScoreHighWhenTraced_andStayOnCanvas() = assertLineTrackTracesScoreHigh("A04", minObjective = 28)

    // A05: the animation plan (11-I) and the portfolio piece (15-I) are self-checked; 14 is a colour exercise.
    @Test
    fun a05AuthoredAnimationExercises_motionLinesScoreHighWhenTraced_andStayOnCanvas() = assertLineTrackTracesScoreHigh("A05", minObjective = 28)

    // H02: only the full-figure anatomy study from life (15-I) is self-checked.
    @Test
    fun h02AuthoredAnatomyExercises_landmarkAndMuscleLinesScoreHighWhenTraced_andStayOnCanvas() = assertLineTrackTracesScoreHigh("H02")

    // H04: only the hand and foot master copy from life (15-I) is self-checked.
    @Test
    fun h04AuthoredHandAndFootExercises_jointLinesScoreHighWhenTraced_andStayOnCanvas() = assertLineTrackTracesScoreHigh("H04")

    @Test
    fun s03GuidedLinesScoreHighAndFreeStudiesUseRubrics() = assertLineTrackTracesScoreHigh("S03", minObjective = 15)

    @Test
    fun s02GuidedLinesScoreHighAndFreeStudiesUseRubrics() = assertLineTrackTracesScoreHigh("S02", minObjective = 15)

    @Test
    fun s01GuidedLinesScoreHighAndFreeStudiesUseRubrics() = assertLineTrackTracesScoreHigh("S01", minObjective = 15)

    @Test
    fun curvePath_cubicAndMultiCurve_offPathAndPartialTracesScoreLower() {
        val spec = """{"targetType":"CURVE_PATH","curves":[
            [{"x":140,"y":620},{"x":420,"y":60},{"x":660,"y":1020},{"x":940,"y":460}],
            [{"x":200,"y":900},{"x":540,"y":700},{"x":880,"y":900}]],"tolerancePx":34.0}"""
        val c1 = ObjectiveEvaluator.sampleBezier(listOf(Vec2(140f, 620f), Vec2(420f, 60f), Vec2(660f, 1020f), Vec2(940f, 460f)), 60)
        val c2 = ObjectiveEvaluator.sampleBezier(listOf(Vec2(200f, 900f), Vec2(540f, 700f), Vec2(880f, 900f)), 60)
        val perfect = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, spec, listOf(strokeOf("a", c1), strokeOf("b", c2)))
        assertThat(perfect.score).isAtLeast(95)

        // Only the first curve drawn: coverage drops.
        val partial = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, spec, listOf(strokeOf("a", c1)))
        assertThat(partial.score).isLessThan(perfect.score!!)

        // A straight line instead of the S curve: large deviation.
        val wrong = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, spec, listOf(strokeOf("w", lerp(Vec2(140f, 620f), Vec2(940f, 460f), 40))))
        assertThat(wrong.score).isLessThan(60)
    }

    @Test
    fun ellipse_rotationIsRespected() {
        val spec = """{"targetType":"ELLIPSE","cx":560,"cy":520,"rx":300,"ry":170,"rotationDeg":-30,"tolerancePx":32.0}"""
        fun ellipse(rotDeg: Double) = strokeOf("e", (0..72).map { i ->
            val a = i / 72.0 * 2 * PI
            val r = Math.toRadians(rotDeg)
            val x = 300 * cos(a); val y = 170 * sin(a)
            Vec2((560 + x * cos(r) - y * sin(r)).toFloat(), (520 + x * sin(r) + y * cos(r)).toFloat())
        })
        val tilted = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, spec, listOf(ellipse(-30.0)))
        val unrotated = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, spec, listOf(ellipse(0.0)))
        assertThat(tilted.score).isAtLeast(90)
        assertThat(unrotated.score).isLessThan(tilted.score!! - 15)
    }

    @Test
    fun pressureRamp_checksOrderNotJustRange() {
        val spec = """{"targetType":"PRESSURE_RAMP","start":{"x":160,"y":460},"end":{"x":920,"y":460},"expectedProfile":"LIGHT_TO_HEAVY_TO_LIGHT"}"""
        val path = lerp(Vec2(160f, 460f), Vec2(920f, 460f), 30)
        val right = ObjectiveEvaluator.evaluate(
            EvaluationPolicy.OBJECTIVE, spec,
            listOf(strokeOf("r", path) { i, n -> 0.1f + 0.85f * (1f - kotlin.math.abs(i / (n - 1f) - 0.5f) * 2f) }),
        )
        // Same pressure range but heavy -> light: wrong order for this exercise.
        val reversed = ObjectiveEvaluator.evaluate(
            EvaluationPolicy.OBJECTIVE, spec,
            listOf(strokeOf("w", path) { i, n -> 0.95f - 0.85f * i / (n - 1f) }),
        )
        assertThat(right.score).isAtLeast(85)
        assertThat(reversed.score).isLessThan(60)
        assertThat(right.rubricSummaryKo).contains("일치")
        assertThat(reversed.rubricSummaryKo).contains("불일치")

        // No pressure hardware: no fake score.
        val flat = ObjectiveEvaluator.evaluate(EvaluationPolicy.OBJECTIVE, spec, listOf(strokeOf("f", path) { _, _ -> 1f }))
        assertThat(flat.score).isNull()
    }
}
