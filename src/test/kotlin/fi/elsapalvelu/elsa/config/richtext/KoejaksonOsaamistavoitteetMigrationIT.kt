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
class KoejaksonOsaamistavoitteetMigrationIT {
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
        schema = "trial_goals_${UUID.randomUUID().toString().replace("-", "")}"
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE koejakson_aloituskeskustelu (id bigint PRIMARY KEY, koejakson_osaamistavoitteet text)")
        jdbc.execute("CREATE TABLE koejakson_aloituskeskustelu_audit (id bigint PRIMARY KEY, koejakson_osaamistavoitteet text)")
    }

    @Test
    fun `changeset runs once and preserves literal text line breaks and empty values`() {
        val original = "\r\nA  & B < 100 > 2  \r  indent\n"
        val whitespace = " \t\r\n\u00a0\u202f"
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        insert(5, "A\u00a0B\u202fC")
        jdbc.update("INSERT INTO koejakson_aloituskeskustelu_audit VALUES (?, ?)", 1, original)

        migrate()
        migrate()

        assertThat(koejaksonOsaamistavoitteet(1)).isEqualTo(
            "<p>&nbsp;<br />A&nbsp; &amp; B &lt; 100 &gt; 2&nbsp;&nbsp;<br />&nbsp;&nbsp;indent<br />&nbsp;</p>"
        )
        assertThat(koejaksonOsaamistavoitteet(2)).isNull()
        assertThat(koejaksonOsaamistavoitteet(3)).isEmpty()
        assertThat(koejaksonOsaamistavoitteet(4)).isEqualTo(whitespace)
        assertThat(koejaksonOsaamistavoitteet(5)).isEqualTo("<p>A\u00a0B\u202fC</p>")
        assertThat(jdbc.queryForObject("SELECT koejakson_osaamistavoitteet FROM koejakson_aloituskeskustelu_audit", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261213165000")
    }

    @Test
    fun `reviewed tabs retain indents blank lines and list separators`() {
        val spacedDate = listOf("Title", "", "", "", "Date||||||1.1.2020")
        val fixtures = mapOf(
            90L to tabbedLines("Trailing |", "|", "|Indented"),
            277L to tabbedLines("1.1|Decimal heading"),
            1599L to tabbedLines("a.|Letter", "iii.|Roman numeral"),
            3175L to tabbedLines(".•|Bullet"),
            3686L to tabbedLines(spacedDate + List(45) { "Line" } + "Text|\u202f ")
        )

        migrateReviewedFixtures(fixtures)

        assertThat(koejaksonOsaamistavoitteet(90)).isEqualTo("<p>Trailing&nbsp;<br /><br />&nbsp;&nbsp;&nbsp;&nbsp;Indented</p>")
        assertThat(koejaksonOsaamistavoitteet(277)).isEqualTo("<p>1.1 Decimal heading</p>")
        assertThat(koejaksonOsaamistavoitteet(1599)).isEqualTo("<p>a. Letter<br />iii. Roman numeral</p>")
        assertThat(koejaksonOsaamistavoitteet(3175)).isEqualTo("<p>.• Bullet</p>")
        assertThat(koejaksonOsaamistavoitteet(3686)).contains("Date" + "&nbsp;".repeat(23) + " 1.1.2020").endsWith("Text\u202f&nbsp;</p>")
    }

    @Test
    fun `reviewed tables retain two columns and lines spanning both columns`() {
        val lines = listOf("Period||Location", "A|B & C", "Note spanning both columns", "D|E", "", "End")
        val secondRecord = MutableList(58) { "Line ${it + 1}" }
        listOf(21, 39, 53).forEach { secondRecord[it - 1] = "Period|Location" }
        migrateReviewedFixtures(mapOf(
            1295L to tabbedLines(lines),
            1840L to tabbedLines(secondRecord)
        ))

        val table = "<table><tbody><tr><td>Period</td><td>Location</td></tr>" +
            "<tr><td>A</td><td>B &amp; C</td></tr>" +
            """<tr><td colspan="2">Note spanning both columns</td></tr>""" +
            "<tr><td>D</td><td>E</td></tr></tbody></table>"
        assertThat(koejaksonOsaamistavoitteet(1295)).isEqualTo(table + "<p>&nbsp;<br />End</p>")
        assertThat(RichTextHtmlSanitizer.sanitize(koejaksonOsaamistavoitteet(1295))).contains(table)
        val multiTable = requireNotNull(koejaksonOsaamistavoitteet(1840))
        assertThat(Regex("<table>").findAll(multiTable).count()).isEqualTo(3)
        assertThat(Regex("<tr>").findAll(multiTable).count()).isEqualTo(29)
        assertThat(multiTable).contains("<p>Line 35", """<td colspan="2">Line 58</td>""")
    }

    @Test
    fun `reviewed unicode markers and the control character become visible text`() {
        migrateReviewedFixtures(mapOf(
            252L to tabbedLines("Title", "\uf0a7|Bullet"),
            747L to tabbedLines("\uf0a7|Bullet"),
            3080L to tabbedLines("\uf06e|Square", "\uf0e8|Arrow"),
            3634L to tabbedLines("TT\u0002perehdytys", "A\u00a0B\u202fC")
        ))

        assertThat(koejaksonOsaamistavoitteet(252)).isEqualTo("<p>Title<br />◦ Bullet</p>")
        assertThat(koejaksonOsaamistavoitteet(747)).isEqualTo("<p>◦ Bullet</p>")
        assertThat(koejaksonOsaamistavoitteet(3080)).isEqualTo("<p>▪ Square<br />→ Arrow</p>")
        assertThat(HtmlUtils.htmlUnescape(RichTextHtmlSanitizer.sanitize(koejaksonOsaamistavoitteet(3634)).orEmpty()))
            .isEqualTo("<p>TT-perehdytys<br />A\u00a0B\u202fC</p>")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val fixtures = mapOf(
            1L to "Ready\ntext",
            2L to "<p>Existing HTML</p>",
            90L to "Changed\t",
            1295L to "Changed\tcolumn",
            3634L to "Changed TT\u0002perehdytys"
        )
        fixtures.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(
            mapOf(
                "fallback:review_markup" to 1,
                "fallback:review_tabs" to 2,
                "fallback:review_unicode" to 1
            )
        )
        assertThat(koejaksonOsaamistavoitteet(1)).isEqualTo(fixtures.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        fixtures.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(koejaksonOsaamistavoitteet(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(fixtures)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@KoejaksonOsaamistavoitteetMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261213165000_migrate_koejakson_aloituskeskustelu_osaamistavoitteet_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO koejakson_aloituskeskustelu VALUES (?, ?)", id, text)
    }

    private fun koejaksonOsaamistavoitteet(id: Long): String? =
        jdbc.queryForObject("SELECT koejakson_osaamistavoitteet FROM koejakson_aloituskeskustelu WHERE id = ?", String::class.java, id)

    private fun tabbedLines(vararg lines: String) = tabbedLines(lines.asList())

    private fun tabbedLines(lines: List<String>) = lines.joinToString("\n").replace('|', '\t')

    private fun migrateReviewedFixtures(fixtures: Map<Long, String>) {
        val sql = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_koejakson_aloituskeskustelu_osaamistavoitteet_to_html.sql")
        // Use the fixture fingerprints while retaining the exact production conversion rules.
        val withFixtureFingerprints = fixtures.entries.fold(sql) { source, (id, normalized) ->
            insert(id, normalized.replace("\n", "\r\n"))
            val fingerprint = Regex("""\($id, '([a-f0-9]{32})'""").findAll(source).single().groups[1]
                ?: error("No fingerprint for record $id")
            val digest = requireNotNull(jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized))
            source.replaceRange(fingerprint.range, digest)
        }
        jdbc.execute(withFixtureFingerprints)
    }
}
