package com.pashkite.artium.core.drawing

import com.pashkite.artium.core.drawing.codec.ArtiumDocumentCodec
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Admission tests intentionally use no Android graphics API: the unsafe file must be rejected first. */
class ArchiveAdmissionTest {
    @get:Rule val temp = TemporaryFolder()
    private fun manifest(id: String = "valid", width: Int = 64, count: Int = 0) = """{"projectId":"$id","name":"Test","widthPx":$width,"heightPx":64,"createdAtMs":1,"updatedAtMs":1,"layerCount":$count,"commandCount":0}"""
    private fun zip(vararg items: Pair<String, ByteArray>): java.io.File {
        val f = temp.newFile()
        val data = linkedMapOf(*items)
        val hashes = data.map { (name, bytes) -> "\"$name\":\"${MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }}\"" }
        data["checksums.json"] = ("{\"sha256ByEntry\":{" + hashes.joinToString(",") + "}}").toByteArray()
        ZipOutputStream(f.outputStream()).use { z -> data.forEach { (name, bytes) -> z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() } }
        return f
    }
    @Test fun deniesHugeDimensionsAndTraversalIdsBeforeAllocatingPixels() {
        for (m in listOf(manifest(width = 40000), manifest(id = "../other"))) {
            assertThrows(IllegalArgumentException::class.java) { ArtiumDocumentCodec.load(zip("manifest.json" to m.toByteArray(), "layers.json" to "[]".toByteArray())) }
        }
    }
    @Test fun deniesMetadataAboveInjectedBudget() {
        val f = zip("manifest.json" to manifest().toByteArray(), "layers.json" to "[]".toByteArray(), "extras/test" to ByteArray(4096))
        assertThrows(IllegalArgumentException::class.java) { ArtiumDocumentCodec.load(f, ArtiumDocumentCodec.ReadBudget(metadataBytes = 1024, bitmapBytes = 1024 * 1024)) }
    }
    @Test fun deniesCyclicGroupMetadataWithValidChecksums() {
        val layers = """[{"id":"a","type":"GROUP","props":{"name":"a","parentGroupId":"b"}},{"id":"b","type":"GROUP","props":{"name":"b","parentGroupId":"a"}}]"""
        val f = zip("manifest.json" to manifest(count = 2).toByteArray(), "layers.json" to layers.toByteArray())
        val e = assertThrows(IllegalArgumentException::class.java) { ArtiumDocumentCodec.load(f) }
        assertTrue(e.message!!.contains("순환"))
    }
    @Test fun rejectsMissingAnimationPictureAndUnreadableWebtoonBeforeAndroidDecode() {
        val meta = """{"widthPx":64,"heightPx":64,"fps":12,"onionSkin":true,"frames":[{"id":"f1","label":"first"}]}"""
        val missing = zip("manifest.json" to manifest().toByteArray(), "layers.json" to "[]".toByteArray(),
            "extras/animation.json" to meta.toByteArray())
        val e = assertThrows(IllegalStateException::class.java) { ArtiumDocumentCodec.load(missing) }
        assertTrue(e.message!!.contains("프레임 누락"))
        val corrupt = zip("manifest.json" to manifest().toByteArray(), "layers.json" to "[]".toByteArray(),
            "extras/webtoon.json" to "not json".toByteArray())
        assertTrue(assertThrows(IllegalArgumentException::class.java) { ArtiumDocumentCodec.load(corrupt) }.message!!.contains("웹툰"))
    }
}
