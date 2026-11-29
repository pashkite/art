package com.pashkite.artium.feature.library

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LibrarySecurityTest {

    @Test
    fun curatedCatalog_hasAtLeast100VerifiedLinkOnlyEntries() {
        val all = CuratedReferenceCatalog.ALL_CURATED_ASSETS
        assertThat(all.size).isAtLeast(100)
        assertThat(all.all { it.canonicalUrl?.startsWith("https://") == true }).isTrue()
        assertThat(all.all { it.licenseName.isNotBlank() && !it.author.isNullOrBlank() }).isTrue()
    }

    @Test
    fun urlSecurityValidator_blocksSsrfPrivateIpsAndUnsafeSchemes() {
        assertThat(UrlSecurityValidator.validateExternalUrl("https://commons.wikimedia.org/wiki/Main_Page").isSuccess).isTrue()
        assertThat(UrlSecurityValidator.validateExternalUrl("http://commons.wikimedia.org/wiki/Main_Page").isFailure).isTrue()
        assertThat(UrlSecurityValidator.validateExternalUrl("javascript:alert(1)").isFailure).isTrue()
        assertThat(UrlSecurityValidator.validateExternalUrl("file:///etc/passwd").isFailure).isTrue()
        assertThat(UrlSecurityValidator.validateExternalUrl("https://127.0.0.1/admin").isFailure).isTrue()
        assertThat(UrlSecurityValidator.validateExternalUrl("https://169.254.169.254/latest/meta-data").isFailure).isTrue()
        assertThat(UrlSecurityValidator.validateExternalUrl("https://192.168.1.1/").isFailure).isTrue()
        assertThat(UrlSecurityValidator.validateExternalUrl("https://10.0.0.5/").isFailure).isTrue()
        assertThat(UrlSecurityValidator.validateExternalUrl("https://localhost:8080/").isFailure).isTrue()

        assertThat(UrlSecurityValidator.isAllowedMimeType("image/png")).isTrue()
        assertThat(UrlSecurityValidator.isAllowedMimeType("text/html")).isFalse()
        assertThat(UrlSecurityValidator.isWithinSizeLimit(10_000_000L)).isTrue()
        assertThat(UrlSecurityValidator.isWithinSizeLimit(30_000_000L)).isFalse()
        assertThat(UrlSecurityValidator.isReusableLicense("CC BY-SA 4.0")).isTrue()
        assertThat(UrlSecurityValidator.isReusableLicense("All Rights Reserved")).isFalse()
    }
}
