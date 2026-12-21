package fi.elsapalvelu.elsa.config.richtext

import fi.elsapalvelu.elsa.service.RichTextHtmlSanitizer
import java.util.Properties
import java.util.UUID
import liquibase.integration.spring.SpringLiquibase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.springframework.web.util.HtmlUtils
import org.testcontainers.postgresql.PostgreSQLContainer

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class KoulutussuunnitelmaMotivaatiokirjeMigrationIT {
    private val database = PostgreSQLContainer("postgres:16.9")
    private lateinit var schema: String
    private lateinit var dataSource: DriverManagerDataSource
    private lateinit var jdbc: JdbcTemplate

    @BeforeAll
    fun startDatabase() = database.start()

    @AfterAll
    fun stopDatabase() = database.stop()

    @BeforeEach
    fun createSchema() {
        schema = "motivation_${UUID.randomUUID().toString().replace("-", "")}"
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE koulutussuunnitelma (id bigint PRIMARY KEY, motivaatiokirje text, motivaatiokirje_asiakirja_id bigint)")
        jdbc.execute("CREATE TABLE koulutussuunnitelma_audit (id bigint PRIMARY KEY, motivaatiokirje text)")
    }

    @Test
    fun `changeset runs once and preserves literal symbols line breaks blanks and attachments`() {
        val original = "\r\nA  & B < 100 > 2  \r  indent\n"
        val whitespace = " \t\r\n\u00a0\u202f"
        insert(1, original, 71)
        insert(2, null, 72)
        insert(3, "")
        insert(4, whitespace)
        jdbc.update("INSERT INTO koulutussuunnitelma_audit VALUES (?, ?)", 1, original)

        migrate()
        migrate()

        assertThat(motivaatiokirje(1)).isEqualTo(
            "<p>&nbsp;<br />A&nbsp; &amp; B &lt; 100 &gt; 2&nbsp;&nbsp;<br />&nbsp;&nbsp;indent<br />&nbsp;</p>"
        )
        assertThat(motivaatiokirje(2)).isNull()
        assertThat(motivaatiokirje(3)).isEmpty()
        assertThat(motivaatiokirje(4)).isEqualTo(whitespace)
        assertThat(jdbc.queryForList(
            "SELECT motivaatiokirje_asiakirja_id FROM koulutussuunnitelma WHERE id IN (1, 2) ORDER BY id", Long::class.java
        )).containsExactly(71L, 72L)
        assertThat(jdbc.queryForObject("SELECT motivaatiokirje FROM koulutussuunnitelma_audit WHERE id = 1", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261213110000")
    }

    @Test
    fun `reviewed records 185 and 6260 keep their layout after trailing tabs are removed`() {
        val headerLines = listOf("Name", "Date")
        val bodyLines = listOf("Heading", "", "Intro", "Body", "", "Closing", "Signature")
        val tabbedHeader = headerLines.map { "\t".repeat(10) + it }
        val first = (tabbedHeader + ("Heading " + "\t".repeat(5)) + bodyLines.drop(1)).joinToString("\n")
        val paragraphs = List(21) { "Paragraph ${it + 1}" }
        val second = (paragraphs + "Closing\t" + "Signature").joinToString("\n")
        insert(185, first.replace("\n", "\r\n"))
        insert(6260, second.replace("\n", "\r\n"))

        // Use the fixture fingerprints in the production SQL so this test contains no replica text.
        val sql = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_koulutussuunnitelma_motivaatiokirje_to_html.sql")
        jdbc.execute(withFixtureFingerprint(withFixtureFingerprint(sql, 185, first), 6260, second))

        val expectedHeader = headerLines.map { "&nbsp;".repeat(40) + it }
        val expectedBody = listOf("Heading&nbsp;") + bodyLines.drop(1)
        assertThat(motivaatiokirje(185)).isEqualTo((expectedHeader + expectedBody).joinToString("<br />", "<p>", "</p>"))
        assertThat(motivaatiokirje(6260)).isEqualTo((paragraphs + "Closing" + "Signature").joinToString("<br />", "<p>", "</p>"))
    }

    @Test
    fun `records 9503 and 2651 retain their nonbreaking spaces and line breaks through sanitization`() {
        val nbspLines = listOf("One\u00a0and\u00a0two", "", "Three\u00a0and\u00a0four", "Five\u00a0and\u00a0six")
        val narrowNbspLines = List(24) { "Line ${it + 1}\u202fterm" } + ("Items" + "\u202funit".repeat(9))
        val fixtures = mapOf(9503L to nbspLines, 2651L to narrowNbspLines)
        fixtures.forEach { (id, lines) -> insert(id, lines.joinToString("\r\n")) }

        migrate()

        fixtures.forEach { (id, lines) ->
            val expected = lines.joinToString("<br />", "<p>", "</p>")
            val html = motivaatiokirje(id)
            assertThat(html).isEqualTo(expected)
            assertThat(HtmlUtils.htmlUnescape(RichTextHtmlSanitizer.sanitize(html).orEmpty())).isEqualTo(expected)
        }
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val rows = mapOf(
            1L to "Ready\ntext",
            2L to "<p>Existing HTML</p>",
            3L to "One\u2028Two",
            185L to listOf("Name", "Date", "Changed\t", "Body").joinToString("\n"),
            6260L to (List(21) { "Line" } + "Changed\t" + "Body").joinToString("\n")
        )
        rows.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(
            mapOf(
                "fallback:review_markup" to 1,
                "fallback:review_unicode" to 1,
                "fallback:review_tabs" to 2
            )
        )
        assertThat(motivaatiokirje(1)).isEqualTo(rows.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        rows.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(motivaatiokirje(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(rows)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@KoulutussuunnitelmaMotivaatiokirjeMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261213110000_migrate_koulutussuunnitelma_motivaatiokirje_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?, attachmentId: Long? = null) {
        jdbc.update("INSERT INTO koulutussuunnitelma VALUES (?, ?, ?)", id, text, attachmentId)
    }

    private fun motivaatiokirje(id: Long): String? =
        jdbc.queryForObject("SELECT motivaatiokirje FROM koulutussuunnitelma WHERE id = ?", String::class.java, id)

    private fun withFixtureFingerprint(sql: String, id: Long, normalized: String): String {
        val fingerprint = Regex("""\($id, '([a-f0-9]{32})'""").findAll(sql).single().groups[1]
            ?: error("No fingerprint for record $id")
        val digest = requireNotNull(jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized))
        return sql.replaceRange(fingerprint.range, digest)
    }
}
