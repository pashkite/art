package com.pashkite.artium.core.content

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReferenceImageLibraryTest {
    @Test
    fun indexedIdsAndSafetyFiltersPreserveManifestOrder() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val library = ReferenceImageLibrary(context)
        val all = library.all()
        assertThat(all).isNotEmpty()
        all.forEach { image ->
            assertThat(library.byId(image.id)).isSameInstanceAs(all.first { it.id == image.id })
        }
        assertThat(library.byId("not-a-bundled-reference")).isNull()
        assertThat(library.all()).isSameInstanceAs(all)
        assertThat(library.forUse("library", false))
            .containsExactlyElementsIn(all.filter { "library" in it.uses && !it.adultNudity }).inOrder()
    }

    @Test
    fun backgroundDecodePreservesPixelsAndDeduplicatesConcurrentRequests() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val original = ReferenceImageLibrary(context)
        val background = ReferenceImageLibrary(context)
        val samples = original.all().filterNot { it.adultNudity }.distinctBy { it.id }.take(6)
        assertThat(samples).hasSize(6)
        for (image in samples) {
            for (size in listOf(320, 960)) {
                assertThat(background.cachedBitmap(image, size)).isNull()
                val decoded = (1..8).map { async { background.bitmapInBackground(image, size) } }.awaitAll()
                val expected = checkNotNull(original.bitmap(image, size))
                val actual = checkNotNull(decoded.first())
                assertThat(actual.width).isEqualTo(expected.width)
                assertThat(actual.height).isEqualTo(expected.height)
                assertThat(actual.sameAs(expected)).isTrue()
                decoded.forEach { assertThat(it).isSameInstanceAs(actual) }
                assertThat(background.cachedBitmap(image, size)).isSameInstanceAs(actual)
            }
        }
        val missing = samples.first().copy(id = "missing-test-reference", file = "references/missing-test-reference.jpg")
        assertThat(background.bitmapInBackground(missing, 320)).isNull()
        assertThat(background.cachedBitmap(missing, 320)).isNull()
    }
}
