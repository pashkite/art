package com.pashkite.artium.core.content

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CourseCatalogTest {
    private val courses = CourseCatalog(ApplicationProvider.getApplicationContext<Context>()).all()

    @Test
    fun catalog_hasAtLeast100CheckedLinks_spec87() {
        assertThat(courses.size).isAtLeast(100)
        assertThat(courses.map { it.id }.toSet()).hasSize(courses.size)
        assertThat(courses.map { it.url }.toSet()).hasSize(courses.size)
    }

    @Test
    fun everyLink_isHttpsWithDateMethodAndKnownTracks() {
        val date = Regex("""\d{4}-\d{2}-\d{2}""")
        for (c in courses) {
            assertWithMessage(c.id).that(c.url).startsWith("https://")
            assertWithMessage(c.id).that(date.matches(c.checkedDate)).isTrue()
            assertWithMessage(c.id).that(c.checkMethod).isNotEmpty()
            assertWithMessage(c.id).that(c.price).isIn(listOf("무료", "유료", "미확인"))
            assertWithMessage(c.id).that(c.login).isIn(listOf("예", "아니오", "미확인"))
            assertWithMessage(c.id).that(c.trackIds).isNotEmpty()
            assertWithMessage(c.id).that(CourseCatalog.TRACK_NAMES.keys).containsAtLeastElementsIn(c.trackIds)
        }
    }

    @Test
    fun subcultureTracks_haveCourses() {
        // The owner's goal (anime-style character illustration): A01 and its prerequisites must be covered.
        for (t in listOf("A01", "A02", "H03", "H05")) {
            assertWithMessage(t).that(courses.count { t in it.trackIds }).isAtLeast(5)
        }
    }
}
