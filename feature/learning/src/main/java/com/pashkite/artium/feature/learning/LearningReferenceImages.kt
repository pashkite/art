package com.pashkite.artium.feature.learning

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pashkite.artium.core.content.ReferenceImage
import com.pashkite.artium.core.content.ReferenceImageLibrary

/** Draw the existing text/fallback cover immediately on a cold process. */
@Composable
internal fun rememberLearningReferenceCatalog(library: ReferenceImageLibrary): List<ReferenceImage>? {
    var catalog by remember(library) { mutableStateOf(library.cachedAll()) }
    LaunchedEffect(library) {
        if (catalog == null) catalog = library.allInBackground()
    }
    return catalog
}

/** No asset decoding in composition; a changed key cannot display another lesson's bitmap. */
@Composable
internal fun rememberLearningReferenceBitmap(
    library: ReferenceImageLibrary,
    image: ReferenceImage?,
    maxSide: Int,
): Bitmap? {
    var bitmap by remember(library, image, maxSide) {
        mutableStateOf(image?.let { library.cachedBitmap(it, maxSide) })
    }
    LaunchedEffect(library, image, maxSide) {
        if (image != null && bitmap == null) bitmap = library.bitmapInBackground(image, maxSide)
    }
    return bitmap
}
