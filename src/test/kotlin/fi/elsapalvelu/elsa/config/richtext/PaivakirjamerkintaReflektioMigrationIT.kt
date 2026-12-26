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
class PaivakirjamerkintaReflektioMigrationIT {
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
        schema = "diary_${UUID.randomUUID().toString().replace("-", "")}"
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE paivakirjamerkinta (id bigint PRIMARY KEY, reflektio text)")
        jdbc.execute("CREATE TABLE paivakirjamerkinta_audit (id bigint PRIMARY KEY, reflektio text)")
    }

    @Test
    fun `changeset converts legacy text once and preserves blank and audit values`() {
        val original = listOf("First", "", "A & B < 100 > 2").joinToString("\r\n") + "\r  indented\n"
        val html = "<p>First<br /><br />A &amp; B &lt; 100 &gt; 2<br />&nbsp;&nbsp;indented<br />&nbsp;</p>"
        val whitespace = " \t\r\n\u00a0"
        val literalMarkup = "<p>Example</p>"
        val arrowsAndBullets = "\uF0A7\titem\n".repeat(16) + "before \uF0E0 after\n".repeat(7)
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        insert(6212, literalMarkup)
        insert(62128, "First\n\u2028Second")
        insert(47189, "Text <infektoitunut parodontium\n--> continues")
        insert(31499, arrowsAndBullets)
        jdbc.update("INSERT INTO paivakirjamerkinta_audit VALUES (?, ?)", 1, original)

        migrate()
        migrate()

        assertThat(reflektio(1)).isEqualTo(html)
        assertThat(reflektio(2)).isNull()
        assertThat(reflektio(3)).isEmpty()
        assertThat(reflektio(4)).isEqualTo(whitespace)
        assertThat(reflektio(6212)).isEqualTo("<p>&lt;p&gt;Example&lt;/p&gt;</p>")
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).containsEntry(6212L, literalMarkup)
        assertThat(reflektio(62128)).isEqualTo("<p>First<br /><br />Second</p>")
        assertThat(reflektio(47189)).isEqualTo("<p>Text &lt;infektoitunut parodontium<br />--&gt; continues</p>")
        assertThat(reflektio(31499)).isEqualTo(
            "<p>" + "◦ item<br />".repeat(16) + "before -&gt; after<br />".repeat(7) + "&nbsp;</p>"
        )
        assertThat(jdbc.queryForObject("SELECT reflektio FROM paivakirjamerkinta_audit WHERE id=1", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isEqualTo(1L)
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val rows = mapOf(
            1L to "Ready\ntext",
            2L to "Literal <example> tag",
            3L to "Unknown \uF0EF symbol",
            25498L to "Changed\tcolumn\tcontent"
        )
        rows.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(
            mapOf(
                "fallback:review_markup" to 1,
                "fallback:review_unicode" to 1,
                "fallback:review_tabs" to 1
            )
        )
        assertThat(reflektio(1)).isEqualTo(rows.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        rows.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(reflektio(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(rows)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    @Test
    fun `validated layout keeps columns continuation lines and spacing through the sanitizer`() {
        val table = listOf("First", "", "Head A\tHead B", "09:00\tA & B", "Continues < here") +
            List(50) { "09:10\tItem ${it + 1}" } + "Last"
        val grid = table.joinToString("\n")
        val space = listOf("A\tB", "C\t\tD").joinToString("\n")
        insert(22977, grid)
        insert(2799, space)

        // Give these synthetic rows the fingerprints of their tested layout inputs.
        val sql = withFixtureFingerprint(withFixtureFingerprint(migrationSql(), 22977, grid), 2799, space)
        jdbc.execute(sql)

        assertThat(reflektio(2799)).isEqualTo("<p>A&nbsp;&nbsp; B<br />C&nbsp;&nbsp; &nbsp;&nbsp;&nbsp; D</p>")
        val migrated = reflektio(22977)
        assertThat(migrated).startsWith("<p>First<br />&nbsp;</p><table><tbody><tr><td>Head A</td><td>Head B</td></tr>")
            .contains("<tr><td>09:00</td><td>A &amp; B</td></tr>", "<tr><td colspan=\"2\">Continues &lt; here</td></tr>")
            .endsWith("</tbody></table><p>Last</p>")
        assertThat(RichTextHtmlSanitizer.sanitize(migrated)).contains(
            "<td colspan=\"2\">Continues &lt; here</td>", "<td>Item 50</td>"
        )
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@PaivakirjamerkintaReflektioMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261212090000_migrate_paivakirjamerkinta_reflektio_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO paivakirjamerkinta VALUES (?, ?)", id, text)
    }

    private fun reflektio(id: Long): String? =
        jdbc.queryForObject("SELECT reflektio FROM paivakirjamerkinta WHERE id=?", String::class.java, id)

    private fun migrationSql() = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_paivakirjamerkinta_reflektio_to_html.sql")

    private fun withFixtureFingerprint(sql: String, id: Long, fixture: String): String {
        val digest = jdbc.queryForObject("SELECT md5(?)", String::class.java, fixture)
        val entry = Regex("\\($id, '[a-f0-9]{32}'\\)").findAll(sql).single()
        return sql.replaceRange(entry.range, "($id, '$digest')")
    }
}
