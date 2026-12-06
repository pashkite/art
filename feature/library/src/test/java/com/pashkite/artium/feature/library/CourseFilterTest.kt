package com.pashkite.artium.feature.library

import com.google.common.truth.Truth.assertThat
import com.pashkite.artium.core.content.CourseLink
import org.junit.Test

class CourseFilterTest {
    private fun c(id: String, tracks: List<String>, price: String, title: String = id, site: String = "site") = CourseLink(
        id = id, title = title, url = "https://example.org/$id", kind = "글", site = site, language = "한국어",
        price = price, login = "아니오", trackIds = tracks, summaryKo = "", checkedDate = "2026-12-06", checkMethod = "HTTP GET",
    )

    private val all = listOf(
        c("a", listOf("A01", "H03"), "무료", title = "눈 그리기"),
        c("b", listOf("A02"), "유료", site = "Coloso"),
        c("d", listOf("H03"), "미확인"),
    )

    @Test
    fun filtersByTrackPriceAndText() {
        assertThat(filterCourses(all, null, false, "").map { it.id }).containsExactly("a", "b", "d")
        assertThat(filterCourses(all, "H03", false, "").map { it.id }).containsExactly("a", "d")
        assertThat(filterCourses(all, "H03", true, "").map { it.id }).containsExactly("a")
        assertThat(filterCourses(all, null, false, "coloso").map { it.id }).containsExactly("b")
        assertThat(filterCourses(all, null, false, " 눈 ").map { it.id }).containsExactly("a")
    }
}
