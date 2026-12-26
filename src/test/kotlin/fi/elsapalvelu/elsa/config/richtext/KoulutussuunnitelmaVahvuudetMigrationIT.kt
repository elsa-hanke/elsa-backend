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
class KoulutussuunnitelmaVahvuudetMigrationIT {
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
        schema = "strengths_${UUID.randomUUID().toString().replace("-", "")}"
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE koulutussuunnitelma (id bigint PRIMARY KEY, vahvuudet text)")
        jdbc.execute("CREATE TABLE koulutussuunnitelma_audit (id bigint PRIMARY KEY, vahvuudet text)")
    }

    @Test
    fun `changeset preserves line breaks spaces and literal symbols and runs once`() {
        val original = "\r\nA  & B < 100 > 2  \r  indent\n"
        val whitespace = " \t\r\n\u00a0\u202f"
        val list = listOf("-|”First”", "  o|Second", "|Indent", "| ", "Last |").joinToString("\n").replace('|', '\t')
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        insert(5, list)
        insert(6, "&amp; &#39;")
        jdbc.update("INSERT INTO koulutussuunnitelma_audit VALUES (?, ?)", 1, original)

        migrate()
        migrate()

        assertThat(vahvuudet(1)).isEqualTo(
            "<p>&nbsp;<br />A&nbsp; &amp; B &lt; 100 &gt; 2&nbsp;&nbsp;<br />&nbsp;&nbsp;indent<br />&nbsp;</p>"
        )
        assertThat(vahvuudet(2)).isNull()
        assertThat(vahvuudet(3)).isEmpty()
        assertThat(vahvuudet(4)).isEqualTo(whitespace)
        assertThat(vahvuudet(5)).isEqualTo(
            "<p>- ”First”<br />&nbsp;&nbsp;o Second<br />&nbsp;&nbsp;&nbsp;&nbsp;Indent<br /><br />Last&nbsp;</p>"
        )
        assertThat(vahvuudet(6)).isEqualTo("<p>&amp;amp; &amp;#39;</p>")
        assertThat(jdbc.queryForObject("SELECT vahvuudet FROM koulutussuunnitelma_audit WHERE id = 1", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261212193400")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val rows = mapOf(
            1L to "Ready\ntext",
            2L to "<p>Existing HTML</p>",
            3L to "Left\tRight",
            4L to "tieto\u0002osaamisen",
            2821L to "Muokattu tieto\u0002osaamisen kuvaus"
        )
        rows.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(
            mapOf(
                "fallback:review_markup" to 1,
                "fallback:review_tabs" to 1,
                "fallback:review_unicode" to 2
            )
        )
        assertThat(vahvuudet(1)).isEqualTo(rows.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        rows.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(vahvuudet(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(rows)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    @Test
    fun `verified record 2821 restores the hyphen and keeps its CRLF layout`() {
        val lines = listOf("Tieto", "", "tieto\u0002osaamisen kehittäminen")
        val original = lines.joinToString("\r\n")
        insert(2821, original)
        val digest = jdbc.queryForObject("SELECT md5(?)", String::class.java, lines.joinToString("\n"))
        val sql = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_koulutussuunnitelma_vahvuudet_to_html.sql")
        val fingerprint = Regex("""id = 2821 AND md5\(normalized\) = '([a-f0-9]{32})'""")
            .findAll(sql).single().groups[1] ?: error("No fingerprint for record 2821")

        jdbc.execute(sql.replaceRange(fingerprint.range, requireNotNull(digest)))

        assertThat(vahvuudet(2821)).isEqualTo("<p>Tieto<br /><br />tieto-osaamisen kehittäminen</p>")
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@KoulutussuunnitelmaVahvuudetMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261212193400_migrate_koulutussuunnitelma_vahvuudet_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO koulutussuunnitelma VALUES (?, ?)", id, text)
    }

    private fun vahvuudet(id: Long): String? =
        jdbc.queryForObject("SELECT vahvuudet FROM koulutussuunnitelma WHERE id = ?", String::class.java, id)
}
