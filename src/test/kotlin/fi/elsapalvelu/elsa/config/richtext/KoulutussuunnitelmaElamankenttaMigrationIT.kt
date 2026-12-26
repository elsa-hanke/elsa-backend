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
class KoulutussuunnitelmaElamankenttaMigrationIT {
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
        schema = "life_situation_${UUID.randomUUID().toString().replace("-", "")}"
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE koulutussuunnitelma (id bigint PRIMARY KEY, elamankentta text)")
        jdbc.execute("CREATE TABLE koulutussuunnitelma_audit (id bigint PRIMARY KEY, elamankentta text)")
    }

    @Test
    fun `changeset preserves line breaks and literal symbols and runs once`() {
        val original = "\r\nA  & B < 100 > 2  \r  indent\n"
        val whitespace = " \t\r\n\u00a0\u202f"
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        jdbc.update("INSERT INTO koulutussuunnitelma_audit VALUES (?, ?)", 1, original)

        migrate()
        migrate()

        assertThat(elamankentta(1)).isEqualTo(
            "<p>&nbsp;<br />A&nbsp; &amp; B &lt; 100 &gt; 2&nbsp;&nbsp;<br />&nbsp;&nbsp;indent<br />&nbsp;</p>"
        )
        assertThat(elamankentta(2)).isNull()
        assertThat(elamankentta(3)).isEmpty()
        assertThat(elamankentta(4)).isEqualTo(whitespace)
        assertThat(jdbc.queryForObject("SELECT elamankentta FROM koulutussuunnitelma_audit WHERE id = 1", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261213103500")
    }

    @Test
    fun `record 4578 preserves two columns and drops only the trailing tab`() {
        val lines = listOf(
            "Intro", "01/2020–03/2020|A & B", "4/2020–5/2020|C", "6/2020–7/2020|D",
            "Fifth", "Sixth", "Seventh |", "Eighth", "", "", "", ""
        )
        val normalized = lines.joinToString("\n").replace('|', '\t')
        insert(4578, normalized.replace("\n", "\r\n"))

        // Use the fixture digest in the production SQL so this test contains no replica text.
        val sql = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_koulutussuunnitelma_elamankentta_to_html.sql")
        val fingerprint = Regex("""\(4578, '([a-f0-9]{32})'""").findAll(sql).single().groups[1]
            ?: error("No fingerprint for record 4578")
        val digest = requireNotNull(jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized))
        jdbc.execute(sql.replaceRange(fingerprint.range, digest))

        val table = "<table><tbody><tr><td>01/2020–03/2020</td><td>A &amp; B</td></tr>" +
            "<tr><td>4/2020–5/2020</td><td>C</td></tr><tr><td>6/2020–7/2020</td><td>D</td></tr></tbody></table>"
        val html = elamankentta(4578)
        assertThat(html).isEqualTo(
            "<p>Intro</p>" + table + "<p>Fifth<br />Sixth<br />Seventh&nbsp;<br />Eighth" + "<br />".repeat(4) + "&nbsp;</p>"
        )
        assertThat(RichTextHtmlSanitizer.sanitize(html)).contains(table)
    }

    @Test
    fun `record 10426 keeps one space after each list marker and both line breaks`() {
        val lines = listOf("-|First", "-|Second", "-|Third")
        insert(10426, lines.joinToString("\r\n").replace('|', '\t'))

        migrate()

        assertThat(elamankentta(10426)).isEqualTo("<p>- First<br />- Second<br />- Third</p>")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val rows = mapOf(
            1L to "Ready\ntext",
            2L to "<p>Existing HTML</p>",
            3L to "Left\tRight",
            4L to "One\u2028Two",
            4578L to "Changed\tcolumn"
        )
        rows.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(
            mapOf(
                "fallback:review_markup" to 1,
                "fallback:review_tabs" to 2,
                "fallback:review_unicode" to 1
            )
        )
        assertThat(elamankentta(1)).isEqualTo(rows.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        rows.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(elamankentta(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(rows)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@KoulutussuunnitelmaElamankenttaMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261213103500_migrate_koulutussuunnitelma_elamankentta_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO koulutussuunnitelma VALUES (?, ?)", id, text)
    }

    private fun elamankentta(id: Long): String? =
        jdbc.queryForObject("SELECT elamankentta FROM koulutussuunnitelma WHERE id = ?", String::class.java, id)
}
