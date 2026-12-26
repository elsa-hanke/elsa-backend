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
class SuoritemerkintaLisatiedotMigrationIT {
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
        schema = "details_${UUID.randomUUID().toString().replace("-", "")}"
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE suoritemerkinta (id bigint PRIMARY KEY, lisatiedot text)")
        jdbc.execute("CREATE TABLE suoritemerkinta_audit (id bigint PRIMARY KEY, lisatiedot text)")
    }

    @Test
    fun `changeset converts legacy details once and preserves blank and audit values`() {
        val original = "\r\nA  & B < 100 > 2  \r  indent\n"
        val whitespace = " \t\r\n\u00a0\u202f"
        val list = listOf("-|First", "  o|Second", "", "|Last|| ").joinToString("\n").replace('|', '\t')
        val controls = listOf("Before\u000B", "Next", "\u0004 ", "After").joinToString("\n")
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        insert(5, "Text <name@example.test> &amp;")
        insert(6, list)
        insert(7, controls)
        insert(8, "Before\u200Bafter")
        jdbc.update("INSERT INTO suoritemerkinta_audit VALUES (?, ?)", 1, original)

        migrate()
        migrate()

        assertThat(lisatiedot(1)).isEqualTo(
            "<p>&nbsp;<br />A&nbsp; &amp; B &lt; 100 &gt; 2&nbsp;&nbsp;<br />&nbsp;&nbsp;indent<br />&nbsp;</p>"
        )
        assertThat(lisatiedot(2)).isNull()
        assertThat(lisatiedot(3)).isEmpty()
        assertThat(lisatiedot(4)).isEqualTo(whitespace)
        assertThat(lisatiedot(5)).isEqualTo("<p>Text &lt;name@example.test&gt; &amp;amp;</p>")
        assertThat(lisatiedot(6)).isEqualTo("<p>- First<br />&nbsp;&nbsp;o Second<br /><br />&nbsp;&nbsp;&nbsp;&nbsp;Last</p>")
        assertThat(lisatiedot(7)).isEqualTo("<p>Before<br /><br />Next<br />&nbsp;<br />After</p>")
        assertThat(lisatiedot(8)).isEqualTo("<p>Before\u200Bafter</p>")
        assertThat(jdbc.queryForObject("SELECT lisatiedot FROM suoritemerkinta_audit WHERE id = 1", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261212170000")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val rows = mapOf(
            1L to "Ready\ntext",
            2L to "<p>Existing HTML</p>",
            3L to "Before\u0004after",
            8351L to "Changed\u0002word",
            12498L to "Changed\tpair",
            185806L to "Changed\tcolumn"
        )
        rows.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(
            mapOf(
                "fallback:review_markup" to 1,
                "fallback:review_unicode" to 2,
                "fallback:review_tabs" to 2
            )
        )
        assertThat(lisatiedot(1)).isEqualTo(rows.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        rows.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(lisatiedot(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(rows)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    @Test
    fun `generic conversion keeps the reviewed vertical tab line break of the same record`() {
        insert(1, "A\u000B<kirjaimellinen>")
        insert(2, "B\u000BC\tD")

        migrate()

        assertThat(lisatiedot(1)).isEqualTo("<p>A<br />&lt;kirjaimellinen&gt;</p>")
        assertThat(lisatiedot(2)).isEqualTo("<p>B<br />C&nbsp;&nbsp;&nbsp; D</p>")
        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc))
            .isEqualTo(mapOf("fallback:review_markup" to 1, "fallback:review_tabs" to 1))
    }

    @Test
    fun `reviewed layout preserves six rows and two columns through sanitization`() {
        val lines = List(16) { "Intro" } + listOf(
            "A | X", "B|Y", "C|Z", "D|A & B", "E| < 2", "F|F", "", "Tail"
        )
        val table = lines.joinToString("\n").replace('|', '\t')
        insert(185806, table)

        jdbc.execute(withFixtureFingerprint(migrationSql(), 185806, table))

        val html = lisatiedot(185806)
        assertThat(html).isEqualTo(
            "<p>" + "Intro<br />".repeat(15) + "Intro</p><table><tbody>" +
                "<tr><td>A</td><td>X</td></tr><tr><td>B</td><td>Y</td></tr><tr><td>C</td><td>Z</td></tr>" +
                "<tr><td>D</td><td>A &amp; B</td></tr><tr><td>E</td><td>&lt; 2</td></tr><tr><td>F</td><td>F</td></tr>" +
                "</tbody></table><p>&nbsp;<br />Tail</p>"
        )
        assertThat(RichTextHtmlSanitizer.sanitize(html)).contains(
            "<td>D</td><td>A &amp; B</td>", "<td>E</td><td>&lt; 2</td>"
        )
    }

    @Test
    fun `reviewed fingerprints enable the specific word and inline tab repairs`() {
        val word = "Be\u0002fore"
        val pair = listOf("Title|Value||", "").joinToString("\r\n").replace('|', '\t')
        insert(8351, word)
        insert(12498, pair)

        val sql = withFixtureFingerprint(withFixtureFingerprint(migrationSql(), 8351, word), 12498, pair)
        jdbc.execute(sql)

        assertThat(lisatiedot(8351)).isEqualTo("<p>Before</p>")
        assertThat(lisatiedot(12498)).isEqualTo("<p>Title Value<br />&nbsp;</p>")
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@SuoritemerkintaLisatiedotMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261212170000_migrate_suoritemerkinta_lisatiedot_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO suoritemerkinta VALUES (?, ?)", id, text)
    }

    private fun lisatiedot(id: Long): String? =
        jdbc.queryForObject("SELECT lisatiedot FROM suoritemerkinta WHERE id = ?", String::class.java, id)

    private fun migrationSql() =
        RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_suoritemerkinta_lisatiedot_to_html.sql")

    private fun withFixtureFingerprint(sql: String, id: Long, fixture: String): String {
        val normalized = fixture.replace("\r\n", "\n").replace('\r', '\n')
        val digest = jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized)
        val fingerprint = Regex("""(?:\($id, '|id = $id AND md5\(normalized\) = ')([a-f0-9]{32})""")
            .findAll(sql).single().groups[1] ?: error("No fingerprint for $id")
        return sql.replaceRange(fingerprint.range, requireNotNull(digest))
    }
}
