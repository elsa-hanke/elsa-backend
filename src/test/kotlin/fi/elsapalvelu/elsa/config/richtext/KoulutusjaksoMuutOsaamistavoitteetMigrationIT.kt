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
import org.testcontainers.postgresql.PostgreSQLContainer

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class KoulutusjaksoMuutOsaamistavoitteetMigrationIT {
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
        schema = "goals_${UUID.randomUUID().toString().replace("-", "")}"
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE koulutusjakso (id bigint PRIMARY KEY, muut_osaamistavoitteet text)")
        jdbc.execute("CREATE TABLE koulutusjakso_aud (id bigint PRIMARY KEY, muut_osaamistavoitteet text)")
    }

    @Test
    fun `changeset converts legacy goals once and preserves blank and audit values`() {
        val original = "\r\nA  & B < 100 > 2  \r  indent\n"
        val whitespace = " \t\r\n\u00a0\u202f"
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        insert(5, "a<b &amp;")
        val tavoitelista = listOf("1.)|First", "  o|Second", "", "|Last| ").joinToString("\n").replace('|', '\t')
        insert(6, tavoitelista)
        insert(7, listOf("\uF0A7\tBullet", "\uF0B7 Bullet").joinToString("\n"))
        insert(8, "A\u00a0B\u202fC")
        jdbc.update("INSERT INTO koulutusjakso_aud VALUES (?, ?)", 1, original)

        migrate()
        migrate()

        assertThat(muutOsaamistavoitteet(1)).isEqualTo(
            "<p>&nbsp;<br />A&nbsp; &amp; B &lt; 100 &gt; 2&nbsp;&nbsp;<br />&nbsp;&nbsp;indent<br />&nbsp;</p>"
        )
        assertThat(muutOsaamistavoitteet(2)).isNull()
        assertThat(muutOsaamistavoitteet(3)).isEmpty()
        assertThat(muutOsaamistavoitteet(4)).isEqualTo(whitespace)
        assertThat(muutOsaamistavoitteet(5)).isEqualTo("<p>a&lt;b &amp;amp;</p>")
        assertThat(muutOsaamistavoitteet(6)).isEqualTo("<p>1.) First<br />&nbsp;&nbsp;o Second<br /><br />&nbsp;&nbsp;&nbsp;&nbsp;Last</p>")
        assertThat(muutOsaamistavoitteet(7)).isEqualTo("<p>◦ Bullet<br />• Bullet</p>")
        assertThat(muutOsaamistavoitteet(8)).isEqualTo("<p>A\u00a0B\u202fC</p>")
        assertThat(jdbc.queryForObject("SELECT muut_osaamistavoitteet FROM koulutusjakso_aud WHERE id = 1", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261212163000")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val rows = mapOf(
            1L to "Ready\ntext",
            2L to "<p>Existing HTML</p>",
            3L to "Unknown\u2028separator",
            180L to "Changed\tcolumn\tcontent",
            8480L to "\uF06F Changed record"
        )
        rows.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(
            mapOf(
                "fallback:review_markup" to 1,
                "fallback:review_unicode" to 2,
                "fallback:review_tabs" to 1
            )
        )
        assertThat(muutOsaamistavoitteet(1)).isEqualTo(rows.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        rows.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(muutOsaamistavoitteet(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(rows)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    @Test
    fun `reviewed layout preserves the columns and continuation row through sanitization`() {
        val table = listOf(
            "A", "", "B", "C", "D", "",
            "Label| Head A|Head B", "Key|A & B||C",
            "Key|More|Values", "Key|Continuation < here", "Key|Final|Values",
            "", "Tail"
        ).joinToString("\n").replace('|', '\t')
        insert(8758, table)

        jdbc.execute(withFixtureFingerprint(migrationSql(), 8758, table))

        val html = muutOsaamistavoitteet(8758)
        assertThat(html).isEqualTo(
            "<p>A<br /><br />B<br />C<br />D<br />&nbsp;</p><table><tbody>" +
                "<tr><td>Label</td><td>Head A</td><td>Head B</td></tr>" +
                "<tr><td>Key</td><td>A &amp; B</td><td>C</td></tr>" +
                "<tr><td>Key</td><td>More</td><td>Values</td></tr>" +
                """<tr><td>Key</td><td colspan="2">Continuation &lt; here</td></tr>""" +
                "<tr><td>Key</td><td>Final</td><td>Values</td></tr></tbody></table><p>&nbsp;<br />Tail</p>"
        )
        assertThat(RichTextHtmlSanitizer.sanitize(html)).contains(
            "<td>A &amp; B</td><td>C</td>", """<td colspan="2">Continuation &lt; here</td>"""
        )
    }

    @Test
    fun `reviewed fingerprints allow the specific arrow and square glyph repairs`() {
        val arrow = "Before \uF0E0 after"
        val square = "\uF06F First\r\n  \uF06F Second"
        insert(6641, arrow)
        insert(8480, square)

        val sql = withFixtureFingerprint(withFixtureFingerprint(migrationSql(), 6641, arrow), 8480, square)
        jdbc.execute(sql)

        assertThat(muutOsaamistavoitteet(6641)).isEqualTo("<p>Before -&gt; after</p>")
        assertThat(muutOsaamistavoitteet(8480)).isEqualTo("<p>□ First<br />&nbsp;&nbsp;□ Second</p>")
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@KoulutusjaksoMuutOsaamistavoitteetMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261212163000_migrate_koulutusjakso_muut_osaamistavoitteet_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO koulutusjakso VALUES (?, ?)", id, text)
    }

    private fun muutOsaamistavoitteet(id: Long): String? =
        jdbc.queryForObject("SELECT muut_osaamistavoitteet FROM koulutusjakso WHERE id = ?", String::class.java, id)

    private fun migrationSql() =
        RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_koulutusjakso_muut_osaamistavoitteet_to_html.sql")

    private fun withFixtureFingerprint(sql: String, id: Long, fixture: String): String {
        val normalized = fixture.replace("\r\n", "\n").replace('\r', '\n')
        val digest = jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized)
        val fingerprint = Regex("""(?:\($id, '|id = $id AND md5\(normalized\) = ')([a-f0-9]{32})""")
            .findAll(sql).single().groups[1] ?: error("No fingerprint for $id")
        return sql.replaceRange(fingerprint.range, requireNotNull(digest))
    }
}
