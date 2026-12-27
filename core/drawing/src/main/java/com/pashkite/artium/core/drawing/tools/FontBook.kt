package com.pashkite.artium.core.drawing.tools

import android.content.Context
import android.graphics.Typeface
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * The fonts texts can use, by id (ADR-0037): the device's, those that come with the app, and files the user
 * brought. A file's id is made from its bytes, so an artwork finds its font again on another device.
 */
object FontBook {
    data class Font(val id: String, val name: String, val own: Boolean = false)

    val BUILT_IN = listOf(
        Font("", "기본"), Font("sans-serif-black", "기본 굵게"), Font("serif", "기본 명조"),
        Font("app:Jua_400Regular", "주아"), Font("app:DoHyeon_400Regular", "도현"), Font("app:BlackHanSans_400Regular", "검은고딕"),
        Font("app:NanumMyeongjo_400Regular", "나눔명조"), Font("app:NanumPenScript_400Regular", "나눔손글씨 펜"),
    )

    private val faces = ConcurrentHashMap<String, Typeface>()
    @Volatile private var assets: android.content.res.AssetManager? = null
    @Volatile private var revision = 0

    /** Changes when a font becomes available, so that texts drawn without it are drawn again. */
    val version: Int get() = revision

    fun open(context: Context) { if (assets == null) { assets = context.applicationContext.assets; revision++ } }

    fun has(id: String): Boolean = face(id) != null

    fun faceOrDefault(id: String): Typeface = face(id) ?: Typeface.DEFAULT

    private fun face(id: String): Typeface? = when {
        id.isEmpty() -> Typeface.DEFAULT
        faces.containsKey(id) -> faces[id]
        id.startsWith("app:") -> assets?.let { a -> runCatching { Typeface.createFromAsset(a, "fonts/${id.removePrefix("app:")}.ttf") }.getOrNull()?.also { faces[id] = it } }
        id.startsWith("file:") -> null
        else -> Typeface.create(id, Typeface.NORMAL)
    }

    private val fileIdPattern = Regex("file:[0-9a-f]{24}")

    /** Only ids created from font bytes may address files in the app-owned fonts directory. */
    fun isFileId(id: String): Boolean = fileIdPattern.matches(id)

    fun idOf(bytes: ByteArray): String = "file:" + MessageDigest.getInstance("SHA-256").digest(bytes).take(12).joinToString("") { "%02x".format(it) }

    /** TrueType, OpenType, or a collection of them. */
    fun looksLikeFont(b: ByteArray): Boolean = b.size > 1000 && String(b, 0, 4, Charsets.ISO_8859_1).let { it == "OTTO" || it == "true" || it == "ttcf" || it == "\u0000\u0001\u0000\u0000" }

    /** Makes a font file usable; false if it is none. */
    fun add(id: String, file: File): Boolean {
        if (!isFileId(id)) return false
        val face = runCatching { Typeface.Builder(file).build() }.getOrNull() ?: return false
        faces[id] = face
        revision++
        return true
    }
}
