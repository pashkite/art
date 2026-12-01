package com.pashkite.artium.feature.studio

import com.pashkite.artium.core.model.ProjectType

/** A ready-made canvas size offered when creating a new artwork. */
data class CanvasSizePreset(
    val id: String,
    val labelKo: String,
    val widthPx: Int,
    val heightPx: Int,
    val type: ProjectType = ProjectType.FREE_DRAWING,
)

object CanvasSizePresets {
    val ALL: List<CanvasSizePreset> = listOf(
        CanvasSizePreset("square_1080", "정방형 SNS", 1080, 1080),
        CanvasSizePreset("portrait_1080x1350", "세로 SNS (4:5)", 1080, 1350),
        CanvasSizePreset("landscape_fhd", "가로 FHD (16:9)", 1920, 1080),
        CanvasSizePreset("portrait_fhd", "세로 FHD (9:16)", 1080, 1920),
        CanvasSizePreset("illust_2k", "일러스트 2K", 2048, 2048),
        CanvasSizePreset("a4_150dpi", "A4 세로 (150dpi)", 1240, 1754),
        CanvasSizePreset("webtoon_strip", "웹툰 세로컷", 800, 6400, ProjectType.WEBTOON),
    )

    val DEFAULT: CanvasSizePreset = ALL.first()
}

/**
 * Validates a custom canvas size typed by the user.
 *
 * Limits: each side [MIN_SIDE_PX]..[MAX_SIDE_PX], and at most [MAX_PIXELS] in total, because
 * every layer is a full ARGB_8888 bitmap (4 bytes per pixel) and undo keeps layer snapshots.
 * Sizes above [LARGE_PIXELS] are allowed but flagged: large-canvas memory/heat on real devices
 * is still unverified (docs/KNOWN_ISSUES.md §2).
 */
object CanvasSizeValidator {
    const val MIN_SIDE_PX = 64
    const val MAX_SIDE_PX = 8192
    const val MAX_PIXELS = 4096 * 4096
    const val LARGE_PIXELS = 2048 * 2048

    sealed interface Result {
        data class Valid(val widthPx: Int, val heightPx: Int, val layerMemoryMb: Int, val warningKo: String?) : Result
        data class Invalid(val reasonKo: String) : Result
    }

    fun validate(widthText: String, heightText: String): Result {
        val w = widthText.trim().toIntOrNull()
        val h = heightText.trim().toIntOrNull()
        if (w == null || h == null) return Result.Invalid("가로·세로를 숫자(px)로 입력하세요.")
        return validate(w, h)
    }

    fun validate(widthPx: Int, heightPx: Int): Result {
        if (widthPx < MIN_SIDE_PX || heightPx < MIN_SIDE_PX) {
            return Result.Invalid("가로·세로는 각각 ${MIN_SIDE_PX}px 이상이어야 합니다.")
        }
        if (widthPx > MAX_SIDE_PX || heightPx > MAX_SIDE_PX) {
            return Result.Invalid("가로·세로는 각각 ${MAX_SIDE_PX}px 이하여야 합니다.")
        }
        val pixels = widthPx.toLong() * heightPx.toLong()
        if (pixels > MAX_PIXELS) {
            return Result.Invalid("전체 픽셀 수가 너무 큽니다(최대 4096×4096 = 약 1,678만 px). 한 변을 줄여 주세요.")
        }
        val layerMb = ((pixels * 4L + 1_048_575L) / 1_048_576L).toInt()
        val warning = if (pixels > LARGE_PIXELS) {
            "대용량 캔버스입니다. 레이어 1개당 약 ${layerMb}MB를 사용하며, 실기기 메모리·발열 검증 전입니다."
        } else {
            null
        }
        return Result.Valid(widthPx, heightPx, layerMb, warning)
    }
}
