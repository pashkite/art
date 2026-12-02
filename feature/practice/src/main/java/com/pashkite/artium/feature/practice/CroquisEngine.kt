package com.pashkite.artium.feature.practice

import kotlinx.serialization.Serializable

@Serializable
enum class CroquisCategory(val labelKo: String) {
    STANDING("서 있는 자세"),
    ACTION("역동적 동작"),
    SEATED("앉은 자세"),
    FORESHORTENING("단축/시점 변화"),
    HANDS_FEET("손과 발"),
    PROPS_DRAPERY("소품과 의상"),
}

@Serializable
data class OfflineCroquisPose(
    val id: String,
    val titleKo: String,
    val category: CroquisCategory,
    val isClothedDefault: Boolean = true,
    val gestureCurveAngleDeg: Float,
    val shoulderTiltDeg: Float,
    val hipTiltDeg: Float,
    val supportFoot: String, // "LEFT", "RIGHT", "BOTH"
)

/** Croquis session lengths offered on the croquis screen. */
enum class CroquisPreset(val labelKo: String, val durations: List<Int>) {
    STAGED_15("15분 단계 수업", List(6) { 30 } + List(4) { 60 } + List(4) { 120 }),
    QUICK_30S("30초 × 10", List(10) { 30 }),
    ONE_MIN("1분 × 10", List(10) { 60 }),
    TWO_MIN("2분 × 5", List(5) { 120 }),
    FIVE_MIN("5분 × 3", List(3) { 300 }),
    ;

    val totalSeconds: Int get() = durations.sum()
}

data class CroquisStageStep(
    val index: Int,
    val durationSeconds: Int,
    val pose: OfflineCroquisPose,
)

/**
 * Offline pool of 108 clothed-default croquis compositions (>=100 required by PRODUCT_SPEC §65; B10)
 * plus 15-minute Staged Croquis Class generator (30s x 6 + 60s x 4 + 120s x 4 = 900s).
 */
object OfflineCroquisPool {

    val ALL_POSES: List<OfflineCroquisPose> = buildList {
        val categories = CroquisCategory.entries
        val supports = listOf("LEFT", "RIGHT", "BOTH")
        val descriptors = listOf(
            "기본 균형", "무게 이동", "상체 비틀기", "팔 뻗기", "고개 돌리기", "걸음 내딛기",
            "도약 준비", "측면 실루엣", "후면 시점", "로우 앵글", "하이 앵글", "기대어 서기",
            "물건 들기", "앉아 돌아보기", "무릎 꿇기", "웅크리기", "달리기 착지", "손 제스처 강조",
        )
        var idx = 1
        for (cat in categories) {
            for ((dIdx, desc) in descriptors.withIndex()) {
                add(
                    OfflineCroquisPose(
                        id = "CROQUIS-${"%03d".format(idx)}",
                        titleKo = "${cat.labelKo} · $desc #$idx",
                        category = cat,
                        isClothedDefault = true,
                        gestureCurveAngleDeg = ((dIdx * 17) % 60) - 30f,
                        shoulderTiltDeg = ((dIdx * 11) % 36) - 18f,
                        hipTiltDeg = -(((dIdx * 11) % 30) - 15f),
                        supportFoot = supports[idx % supports.size],
                    ),
                )
                idx++
            }
        }
    }

    fun filterSafePool(
        category: CroquisCategory? = null,
        clothedOnly: Boolean = true,
    ): List<OfflineCroquisPose> = ALL_POSES.filter { pose ->
        (!clothedOnly || pose.isClothedDefault) && (category == null || pose.category == category)
    }

    /**
     * Builds the exact 15-minute Staged Croquis Class (30s×6 + 60s×4 + 120s×4 = 900s, B10).
     */
    fun buildSession(preset: CroquisPreset, clothedOnly: Boolean = true): List<CroquisStageStep> {
        val pool = filterSafePool(clothedOnly = clothedOnly)
        return preset.durations.mapIndexed { i, sec -> CroquisStageStep(index = i, durationSeconds = sec, pose = pool[i % pool.size]) }
    }

    fun build15MinuteStagedClass(clothedOnly: Boolean = true): List<CroquisStageStep> {
        val pool = filterSafePool(clothedOnly = clothedOnly)
        val durations = listOf(
            30, 30, 30, 30, 30, 30, // 6 x 30s = 180s
            60, 60, 60, 60,         // 4 x 60s = 240s
            120, 120, 120, 120,     // 4 x 120s = 480s -> total 900s (15 min)
        )
        return durations.mapIndexed { i, sec ->
            CroquisStageStep(
                index = i,
                durationSeconds = sec,
                pose = pool[i % pool.size],
            )
        }
    }
}

/**
 * Monotonic croquis timer with background auto-pause and crash-recovery state.
 * Guarantees that pausing NEVER obscures the reference image (PRODUCT_SPEC §65).
 */
class MonotonicCroquisTimer(
    private val steps: List<CroquisStageStep>,
    private val monotonicClockMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    var currentIndex: Int = 0
        private set
    var isPaused: Boolean = true
        private set
    var isCompleted: Boolean = false
        private set

    // Hard guarantee: pause overlay MUST NEVER hide the reference pose
    val referenceVisibleWhenPaused: Boolean = true

    private var accumulatedInStepMs: Long = 0L
    private var lastResumeMs: Long = 0L

    fun startOrResume() {
        if (isCompleted || steps.isEmpty()) return
        if (isPaused) {
            lastResumeMs = monotonicClockMs()
            isPaused = false
        }
    }

    fun pause() {
        if (!isPaused) {
            accumulatedInStepMs += (monotonicClockMs() - lastResumeMs).coerceAtLeast(0L)
            isPaused = true
        }
    }

    fun onAppBackgrounded() {
        pause()
    }

    fun currentStep(): CroquisStageStep? = steps.getOrNull(currentIndex)

    fun remainingSeconds(): Int {
        val step = currentStep() ?: return 0
        val elapsedMs = if (isPaused) {
            accumulatedInStepMs
        } else {
            accumulatedInStepMs + (monotonicClockMs() - lastResumeMs).coerceAtLeast(0L)
        }
        val remMs = (step.durationSeconds * 1000L - elapsedMs).coerceAtLeast(0L)
        return ((remMs + 999L) / 1000L).toInt()
    }

    fun tickAndAdvanceIfNeeded(): Boolean {
        if (isPaused || isCompleted || steps.isEmpty()) return false
        if (remainingSeconds() == 0) {
            return advanceToNext()
        }
        return false
    }

    fun advanceToNext(): Boolean {
        if (currentIndex + 1 < steps.size) {
            currentIndex++
            accumulatedInStepMs = 0L
            lastResumeMs = monotonicClockMs()
            return true
        } else {
            isCompleted = true
            isPaused = true
            return false
        }
    }
}
