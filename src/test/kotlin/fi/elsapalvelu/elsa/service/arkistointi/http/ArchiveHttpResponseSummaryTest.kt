package fi.elsapalvelu.elsa.service.arkistointi.http

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullAndEmptySource
import org.junit.jupiter.params.provider.ValueSource

class ArchiveHttpResponseSummaryTest {
    @Test
    fun `plain text response is kept on one line`() {
        assertThat(ArchiveHttpResponseSummary.summarize("The page was not displayed\r\n because the request entity is too large."))
            .isEqualTo("The page was not displayed because the request entity is too large.")
    }

    @Test
    fun `HTML markup, scripts and styles are removed`() {
        val html = "<html><head><style>body { color: red }</style><script>alert(1)</script></head>" +
            "<body><h1>413</h1><p>Request&nbsp;too large</p></body></html>"
        assertThat(ArchiveHttpResponseSummary.summarize(html)).isEqualTo("413 Request&nbsp;too large")
    }

    @Test
    fun `JSON response is kept and personal identity codes are masked`() {
        assertThat(ArchiveHttpResponseSummary.summarize("""{"errors":{"hetu":["131052-308T invalid"]}}"""))
            .isEqualTo("""{"errors":{"hetu":["[hetu] invalid"]}}""")
    }

    @Test
    fun `long response is truncated`() {
        val summary = ArchiveHttpResponseSummary.summarize("x".repeat(1000))
        assertThat(summary).hasSize(ArchiveHttpResponseSummary.MAX_LENGTH).endsWith("…")
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = ["  \n ", "<html><body></body></html>"])
    fun `response without text has no summary`(raw: String?) {
        assertThat(ArchiveHttpResponseSummary.summarize(raw)).isNull()
    }
}
