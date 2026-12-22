package com.pashkite.artium.feature.studio

import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.model.ProjectType
import org.junit.Test

class CanvasSizeValidatorTest {

    @Test
    fun everyPresetIsValid_andIdsAreUnique() {
        CanvasSizePresets.ALL.forEach { p ->
            assertThat(CanvasSizeValidator.validate(p.widthPx, p.heightPx)).isInstanceOf(CanvasSizeValidator.Result.Valid::class.java)
        }
        assertThat(CanvasSizePresets.ALL.map { it.id }.toSet()).hasSize(CanvasSizePresets.ALL.size)
        assertThat(CanvasSizePresets.ALL.single { it.id == "webtoon_strip" }.type).isEqualTo(ProjectType.WEBTOON)
    }

    @Test
    fun customSize_acceptsTypedNumbers_andReportsLayerMemory() {
        val r = CanvasSizeValidator.validate(" 1500 ", "900")
        assertThat(r).isInstanceOf(CanvasSizeValidator.Result.Valid::class.java)
        r as CanvasSizeValidator.Result.Valid
        assertThat(r.widthPx).isEqualTo(1500)
        assertThat(r.heightPx).isEqualTo(900)
        assertThat(r.layerMemoryMb).isEqualTo(6) // 1500*900*4 B = 5.15 MB, rounded up
        assertThat(r.warningKo).isNull()
    }

    @Test
    fun largeButAllowedSize_carriesHonestWarning() {
        val r = CanvasSizeValidator.validate(4096, 4096) as CanvasSizeValidator.Result.Valid
        assertThat(r.layerMemoryMb).isEqualTo(64)
        assertThat(r.warningKo).contains("검증 전")
    }

    @Test
    fun rejectsNonNumbers_tooSmall_tooLargeSide_andTooManyPixels() {
        assertThat(CanvasSizeValidator.validate("", "100")).isInstanceOf(CanvasSizeValidator.Result.Invalid::class.java)
        assertThat(CanvasSizeValidator.validate("abc", "100")).isInstanceOf(CanvasSizeValidator.Result.Invalid::class.java)
        assertThat(CanvasSizeValidator.validate(63, 1000)).isInstanceOf(CanvasSizeValidator.Result.Invalid::class.java)
        assertThat(CanvasSizeValidator.validate(8193, 100)).isInstanceOf(CanvasSizeValidator.Result.Invalid::class.java)
        // 8192 x 4096 has legal sides but exceeds the total pixel budget.
        val tooMany = CanvasSizeValidator.validate(8192, 4096)
        assertThat(tooMany).isInstanceOf(CanvasSizeValidator.Result.Invalid::class.java)
        assertThat((tooMany as CanvasSizeValidator.Result.Invalid).reasonKo).contains("픽셀")
        // A long strip within budget is fine (e.g. a tall webtoon page).
        assertThat(CanvasSizeValidator.validate(1000, 8000)).isInstanceOf(CanvasSizeValidator.Result.Valid::class.java)
    }

    @Test
    fun experimentalRasterSizesRemainUnavailableInNewCanvasDialog() {
        for (size in listOf("8192", "16384", "40000")) {
            assertThat(CanvasSizeValidator.validate(size, size))
                .isInstanceOf(CanvasSizeValidator.Result.Invalid::class.java)
        }
    }
}
