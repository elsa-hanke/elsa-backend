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
class KoulutussuunnitelmaOpiskeluJaTyohistoriaMigrationIT {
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
        schema = "history_${UUID.randomUUID().toString().replace("-", "")}"
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE koulutussuunnitelma (id bigint PRIMARY KEY, opiskelu_ja_tyohistoria text)")
        jdbc.execute("CREATE TABLE koulutussuunnitelma_audit (id bigint PRIMARY KEY, opiskelu_ja_tyohistoria text)")
    }

    @Test
    fun `changeset converts legacy histories once and preserves blank and audit values`() {
        val original = "\r\nA  & B < 100 > 2  \r  indent\n"
        val whitespace = " \t\r\n\u00a0\u202f"
        val list = listOf("-|First", "  o|Second", "", "|Last|| ").joinToString("\n").replace('|', '\t')
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        insert(5, list)
        insert(6, "Before\u200Bafter")
        insert(5345, "Changed &#39; value")
        jdbc.update("INSERT INTO koulutussuunnitelma_audit VALUES (?, ?)", 1, original)

        migrate()
        migrate()

        assertThat(opiskeluJaTyohistoria(1)).isEqualTo(
            "<p>&nbsp;<br />A&nbsp; &amp; B &lt; 100 &gt; 2&nbsp;&nbsp;<br />&nbsp;&nbsp;indent<br />&nbsp;</p>"
        )
        assertThat(opiskeluJaTyohistoria(2)).isNull()
        assertThat(opiskeluJaTyohistoria(3)).isEmpty()
        assertThat(opiskeluJaTyohistoria(4)).isEqualTo(whitespace)
        assertThat(opiskeluJaTyohistoria(5)).isEqualTo("<p>- First<br />&nbsp;&nbsp;o Second<br /><br />&nbsp;&nbsp;&nbsp;&nbsp;Last</p>")
        assertThat(opiskeluJaTyohistoria(6)).isEqualTo("<p>Before\u200Bafter</p>")
        assertThat(opiskeluJaTyohistoria(5345)).isEqualTo("<p>Changed &amp;#39; value</p>")
        assertThat(jdbc.queryForObject("SELECT opiskelu_ja_tyohistoria FROM koulutussuunnitelma_audit", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261212184700")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val rows = mapOf(
            1L to "Ready\ntext",
            2L to "<p>Existing HTML</p>",
            3L to "Unknown\u2028separator",
            1929L to "Changed\talignment",
            6410L to "Changed\tcolumn"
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
        assertThat(opiskeluJaTyohistoria(1)).isEqualTo(rows.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        rows.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(opiskeluJaTyohistoria(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(rows)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    @Test
    fun `reviewed table blocks preserve three columns and the surrounding text`() {
        val firstBlock = List(11) { "A|B|C" }
        val secondBlock = listOf("D||E & F| < 2") + List(6) { "D|E|F" }
        val table = (listOf("Intro", "") + firstBlock + listOf("", "Between", "") + secondBlock)
            .joinToString("\n").replace('|', '\t')
        insert(6410, table)

        jdbc.execute(withFixtureFingerprint(migrationSql(), 6410, table))

        val html = opiskeluJaTyohistoria(6410)
        val secondBlockFirstRow = "<tr><td>D</td><td>E &amp; F</td><td>&lt; 2</td></tr>"
        assertThat(html).isEqualTo(
            "<p>Intro<br />&nbsp;</p><table><tbody>" +
                "<tr><td>A</td><td>B</td><td>C</td></tr>".repeat(11) +
                "</tbody></table><p>&nbsp;<br />Between<br />&nbsp;</p><table><tbody>" +
                secondBlockFirstRow + "<tr><td>D</td><td>E</td><td>F</td></tr>".repeat(6) +
                "</tbody></table>"
        )
        assertThat(RichTextHtmlSanitizer.sanitize(html)).contains(secondBlockFirstRow)
    }

    @Test
    fun `reviewed fingerprints enable tab expansion and the exact apostrophe repair`() {
        val alignment = listOf("12|A", "X||Y", " |Z|W").joinToString("\n").replace('|', '\t')
        val apostrophe = "A&#39;B\r\nC"
        insert(1929, alignment)
        insert(5345, apostrophe)

        val sql = withFixtureFingerprint(withFixtureFingerprint(migrationSql(), 1929, alignment), 5345, apostrophe)
        jdbc.execute(sql)

        assertThat(opiskeluJaTyohistoria(1929)).isEqualTo(
            "<p>12&nbsp; A<br />X" + "&nbsp;".repeat(6) + " Y<br />&nbsp;&nbsp;&nbsp;&nbsp;Z&nbsp;&nbsp; W</p>"
        )
        assertThat(opiskeluJaTyohistoria(5345)).isEqualTo("<p>A'B<br />C</p>")
    }

    @Test
    fun `fallback keeps the normalized list marker and escapes literal markup`() {
        val original = "-\tKohta\n<esimerkki>"
        insert(1, original)

        migrate()

        assertThat(opiskeluJaTyohistoria(1)).isEqualTo("<p>- Kohta<br />&lt;esimerkki&gt;</p>")
        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(mapOf("fallback:review_markup" to 1))
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).containsEntry(1L, original)
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@KoulutussuunnitelmaOpiskeluJaTyohistoriaMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261212184700_migrate_koulutussuunnitelma_opiskelu_ja_tyohistoria_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO koulutussuunnitelma VALUES (?, ?)", id, text)
    }

    private fun opiskeluJaTyohistoria(id: Long): String? =
        jdbc.queryForObject("SELECT opiskelu_ja_tyohistoria FROM koulutussuunnitelma WHERE id = ?", String::class.java, id)

    private fun migrationSql() =
        RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_koulutussuunnitelma_opiskelu_ja_tyohistoria_to_html.sql")

    private fun withFixtureFingerprint(sql: String, id: Long, fixture: String): String {
        val normalized = fixture.replace("\r\n", "\n").replace('\r', '\n')
        val digest = jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized)
        val fingerprint = Regex("""(?:\($id, '|id = $id AND md5\(normalized\) = ')([a-f0-9]{32})""")
            .findAll(sql).single().groups[1] ?: error("No fingerprint for $id")
        return sql.replaceRange(fingerprint.range, requireNotNull(digest))
    }
}
