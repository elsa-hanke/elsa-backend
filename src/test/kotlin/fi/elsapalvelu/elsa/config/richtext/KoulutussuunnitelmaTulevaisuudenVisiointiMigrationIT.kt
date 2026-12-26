package fi.elsapalvelu.elsa.config.richtext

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
class KoulutussuunnitelmaTulevaisuudenVisiointiMigrationIT {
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
        schema = "vision_${UUID.randomUUID().toString().replace("-", "")}"
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE koulutussuunnitelma (id bigint PRIMARY KEY, tulevaisuuden_visiointi text)")
        jdbc.execute("CREATE TABLE koulutussuunnitelma_audit (id bigint PRIMARY KEY, tulevaisuuden_visiointi text)")
    }

    @Test
    fun `changeset preserves line breaks spaces and literal symbols and runs once`() {
        val original = "\r\nA  & B < 100 > 2  \r  indent\n"
        val whitespace = " \t\r\n\u00a0\u202f"
        val list = listOf("-|First", "  o|Second", "|Indent", "| ", "Last |").joinToString("\n").replace('|', '\t')
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        insert(5, list)
        insert(6, "&amp; &#39;")
        jdbc.update("INSERT INTO koulutussuunnitelma_audit VALUES (?, ?)", 1, original)

        migrate()
        migrate()

        assertThat(tulevaisuudenVisiointi(1)).isEqualTo(
            "<p>&nbsp;<br />A&nbsp; &amp; B &lt; 100 &gt; 2&nbsp;&nbsp;<br />&nbsp;&nbsp;indent<br />&nbsp;</p>"
        )
        assertThat(tulevaisuudenVisiointi(2)).isNull()
        assertThat(tulevaisuudenVisiointi(3)).isEmpty()
        assertThat(tulevaisuudenVisiointi(4)).isEqualTo(whitespace)
        assertThat(tulevaisuudenVisiointi(5)).isEqualTo(
            "<p>- First<br />&nbsp;&nbsp;o Second<br />&nbsp;&nbsp;&nbsp;&nbsp;Indent<br /><br />Last&nbsp;</p>"
        )
        assertThat(tulevaisuudenVisiointi(6)).isEqualTo("<p>&amp;amp; &amp;#39;</p>")
        assertThat(jdbc.queryForObject("SELECT tulevaisuuden_visiointi FROM koulutussuunnitelma_audit", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261212195300")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val rows = mapOf(
            1L to "Ready\ntext",
            2L to "<p>Existing HTML</p>",
            3L to "❖ Other record",
            8489L to "❖ Changed item\n➢ Changed subitem",
            8640L to "a)\tChanged list"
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
        assertThat(tulevaisuudenVisiointi(1)).isEqualTo(rows.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        rows.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(tulevaisuudenVisiointi(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(rows)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    @Test
    fun `record 8489 replaces the reviewed markers at their original line positions`() {
        val diamonds = setOf(20, 21, 25, 26, 29, 31, 33, 35, 36, 37, 38)
        val arrows = 22..24
        val lines = (1..39).map { line ->
            when (line) {
                in diamonds -> "❖ Item $line"
                in arrows -> "➢ Subitem $line"
                4 -> ""
                else -> "Line $line"
            }
        }
        val original = lines.joinToString("\r\n")
        insert(8489, original)

        jdbc.execute(withFixtureFingerprint(migrationSql(), 8489, original))

        val expectedLines = lines.map { it.replaceFirst("❖ ", "♦ ").replaceFirst("➢ ", "→ ") }
        assertThat(tulevaisuudenVisiointi(8489)).isEqualTo("<p>" + expectedLines.joinToString("<br />") + "</p>")
    }

    @Test
    fun `record 8640 keeps lettered list markers while replacing the reviewed tabs`() {
        val original = listOf("a)|A", "b)|B", "c)|C", "d)|D", "a.|E").joinToString("\n").replace('|', '\t')
        insert(8640, original)

        jdbc.execute(withFixtureFingerprint(migrationSql(), 8640, original))

        assertThat(tulevaisuudenVisiointi(8640)).isEqualTo("<p>a) A<br />b) B<br />c) C<br />d) D<br />a. E</p>")
    }

    @Test
    fun `fallback keeps the normalized list marker and escapes literal markup`() {
        val original = "-\tKohta\n<esimerkki>"
        insert(1, original)

        migrate()

        assertThat(tulevaisuudenVisiointi(1)).isEqualTo("<p>- Kohta<br />&lt;esimerkki&gt;</p>")
        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(mapOf("fallback:review_markup" to 1))
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).containsEntry(1L, original)
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@KoulutussuunnitelmaTulevaisuudenVisiointiMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261212195300_migrate_koulutussuunnitelma_tulevaisuuden_visiointi_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO koulutussuunnitelma VALUES (?, ?)", id, text)
    }

    private fun tulevaisuudenVisiointi(id: Long): String? =
        jdbc.queryForObject("SELECT tulevaisuuden_visiointi FROM koulutussuunnitelma WHERE id = ?", String::class.java, id)

    private fun migrationSql() =
        RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_koulutussuunnitelma_tulevaisuuden_visiointi_to_html.sql")

    private fun withFixtureFingerprint(sql: String, id: Long, fixture: String): String {
        val normalized = fixture.replace("\r\n", "\n").replace('\r', '\n')
        val digest = jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized)
        val fingerprint = Regex("""(?:src\.)?id = $id AND md5\((?:src\.)?normalized\) = '([a-f0-9]{32})'""")
            .findAll(sql).single().groups[1] ?: error("No fingerprint for record $id")
        return sql.replaceRange(fingerprint.range, requireNotNull(digest))
    }
}
