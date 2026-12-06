package com.pashkite.artium.core.drawing.codec

import android.graphics.Bitmap
import android.graphics.Color
import com.pashkite.artium.core.drawing.layer.DrawingLayer
import com.pashkite.artium.core.drawing.layer.LayerCompositor
import com.pashkite.artium.core.model.ArtiumId
import com.pashkite.artium.core.model.BlendModeType
import com.pashkite.artium.core.model.LayerProps
import com.pashkite.artium.core.model.LayerType

/** What a PSD export will change, listed to the user before saving (STUDIO_SPEC: warn, never claim full compatibility). */
data class PsdExportPlan(val layerCount: Int, val notesKo: List<String>)

/**
 * Converts Artium layers to and from [LayeredPsdCodec] data.
 *
 * Export keeps each drawable layer as its own PSD layer with name, order, opacity, visibility,
 * blend mode and clipping. Vector and text layers become pixels, layer masks are applied into the
 * pixels, group folders are removed (their visibility and opacity are multiplied into the children),
 * and reference/private layers are left out like in PNG export.
 */
object PsdLayerBridge {

    fun plan(layers: List<DrawingLayer>): PsdExportPlan {
        val notes = mutableListOf<String>()
        val kept = exportable(layers)
        if (kept.any { it.type == LayerType.VECTOR }) notes += "벡터 선화 레이어는 픽셀 레이어로 바뀝니다(선 편집 정보는 .artium에만 남음)."
        if (kept.any { it.type == LayerType.TEXT }) notes += "글자 레이어는 픽셀 레이어로 바뀝니다."
        if (kept.any { it.props.hasLayerMask && it.maskBitmap != null }) notes += "레이어 마스크는 레이어 픽셀에 합쳐집니다."
        if (layers.any { it.type == LayerType.GROUP }) notes += "그룹(폴더)은 풀리고, 그룹의 표시 여부와 불투명도는 안의 레이어에 곱해집니다."
        if (kept.any { it.props.alphaLock }) notes += "투명 픽셀 잠금 설정은 저장되지 않습니다."
        if (layers.any { it.type != LayerType.GROUP && it.isExcludedFromTimelapse() }) notes += "참고 레이어와 비공개 레이어는 PNG 내보내기처럼 빠집니다."
        return PsdExportPlan(kept.size, notes)
    }

    private fun exportable(layers: List<DrawingLayer>) =
        layers.filter { it.type != LayerType.GROUP && !it.isExcludedFromTimelapse() }

    fun toPsd(widthPx: Int, heightPx: Int, layers: List<DrawingLayer>, composite: Bitmap): PsdDocument {
        val groups = layers.filter { it.type == LayerType.GROUP }.associateBy { it.id }
        fun chain(layer: DrawingLayer): Sequence<DrawingLayer> =
            generateSequence(layer.props.parentGroupId?.let { groups[it] }) { g -> g.props.parentGroupId?.let { groups[it] } }

        val out = exportable(layers).map { layer ->
            val raw = LayerCompositor.renderLayerToBitmap(widthPx, heightPx, layer)
                ?: Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
            val bmp = if (layer.props.hasLayerMask && layer.maskBitmap != null) LayerCompositor.applyMask(raw, layer.maskBitmap) else raw
            val argb = IntArray(widthPx * heightPx)
            bmp.getPixels(argb, 0, widthPx, 0, 0, widthPx, heightPx) // non-premultiplied ARGB
            val parents = chain(layer).toList()
            val opacity = parents.fold(layer.props.opacity) { o, g -> o * g.props.opacity }
            PsdLayer(
                name = layer.props.name.ifBlank { "레이어" },
                argb = argb,
                opacity = (opacity.coerceIn(0f, 1f) * 255f + 0.5f).toInt(),
                visible = layer.props.visible && parents.all { it.props.visible },
                blend = when (layer.props.blendMode) {
                    BlendModeType.NORMAL -> PsdBlend.NORMAL
                    BlendModeType.MULTIPLY -> PsdBlend.MULTIPLY
                    BlendModeType.SCREEN -> PsdBlend.SCREEN
                    BlendModeType.OVERLAY -> PsdBlend.OVERLAY
                    BlendModeType.ADD -> PsdBlend.ADD
                },
                clipping = layer.props.clippingMask,
            )
        }
        val flat = IntArray(widthPx * heightPx)
        composite.getPixels(flat, 0, widthPx, 0, 0, widthPx, heightPx)
        for (i in flat.indices) flat[i] = flattenOnWhite(flat[i])
        return PsdDocument(widthPx, heightPx, out, flat)
    }

    private fun flattenOnWhite(c: Int): Int {
        val a = Color.alpha(c)
        if (a == 255) return c
        fun ch(v: Int) = (v * a + 255 * (255 - a) + 127) / 255
        return Color.argb(255, ch(Color.red(c)), ch(Color.green(c)), ch(Color.blue(c)))
    }

    /** Builds an Artium document from a read PSD (raster layers, bottom to top). */
    fun toDocument(psd: PsdDocument, projectName: String, nowMs: Long): ArtiumDocumentData {
        val layers = psd.layers.ifEmpty {
            listOf(PsdLayer("배경", psd.composite)) // flat PSD: use the merged image
        }.map { l ->
            val bmp = Bitmap.createBitmap(psd.widthPx, psd.heightPx, Bitmap.Config.ARGB_8888)
            bmp.setPixels(l.argb, 0, psd.widthPx, 0, 0, psd.widthPx, psd.heightPx)
            DrawingLayer(
                id = ArtiumId.newUuid(),
                type = LayerType.RASTER,
                props = LayerProps(
                    name = l.name.ifBlank { "레이어" },
                    visible = l.visible,
                    opacity = (l.opacity / 255f).coerceIn(0f, 1f),
                    blendMode = when (l.blend) {
                        PsdBlend.NORMAL -> BlendModeType.NORMAL
                        PsdBlend.MULTIPLY -> BlendModeType.MULTIPLY
                        PsdBlend.SCREEN -> BlendModeType.SCREEN
                        PsdBlend.OVERLAY -> BlendModeType.OVERLAY
                        PsdBlend.ADD -> BlendModeType.ADD
                    },
                    clippingMask = l.clipping,
                ),
                rasterBitmap = bmp,
            )
        }
        val manifest = ArtiumArchiveManifest(
            projectId = ArtiumId.newUuid(),
            name = projectName,
            widthPx = psd.widthPx,
            heightPx = psd.heightPx,
            createdAtMs = nowMs,
            updatedAtMs = nowMs,
            layerCount = layers.size,
            commandCount = 0,
        )
        return ArtiumDocumentData(manifest = manifest, layers = layers, commands = emptyList())
    }
}
