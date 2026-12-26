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
class KoulutussuunnitelmaOsaamisenKartuttaminenMigrationIT {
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
        schema = "competence_${UUID.randomUUID().toString().replace("-", "")}"
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE koulutussuunnitelma (id bigint PRIMARY KEY, osaamisen_kartuttaminen text)")
        jdbc.execute("CREATE TABLE koulutussuunnitelma_audit (id bigint PRIMARY KEY, osaamisen_kartuttaminen text)")
    }

    @Test
    fun `changeset preserves line breaks literal symbols and list markers and runs once`() {
        val original = "\r\nA  & B < 100 > 2  \r  indent\n"
        val whitespace = " \t\r\n\u00a0\u202f"
        val list = listOf("-|First", "  o|Second", "3.)| Third", "•| Fourth").joinToString("\n").replace('|', '\t')
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        insert(5, list)
        jdbc.update("INSERT INTO koulutussuunnitelma_audit VALUES (?, ?)", 1, original)

        migrate()
        migrate()

        assertThat(osaamisenKartuttaminen(1)).isEqualTo(
            "<p>&nbsp;<br />A&nbsp; &amp; B &lt; 100 &gt; 2&nbsp;&nbsp;<br />&nbsp;&nbsp;indent<br />&nbsp;</p>"
        )
        assertThat(osaamisenKartuttaminen(2)).isNull()
        assertThat(osaamisenKartuttaminen(3)).isEmpty()
        assertThat(osaamisenKartuttaminen(4)).isEqualTo(whitespace)
        assertThat(osaamisenKartuttaminen(5)).isEqualTo(
            "<p>- First<br />&nbsp;&nbsp;o Second<br />3.) Third<br />• Fourth</p>"
        )
        assertThat(
            jdbc.queryForObject("SELECT osaamisen_kartuttaminen FROM koulutussuunnitelma_audit WHERE id = 1", String::class.java)
        ).isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261213090400")
    }

    @Test
    fun `record 6477 retains indentation on all four lines`() {
        val lines = listOf("Intro", "", "Heading", "", "|First", "|Second", "|Third", "", "Next", "|Fourth")
        insert(6477, lines.joinToString("\r\n").replace('|', '\t'))

        migrate()

        val expectedLines = lines.map { it.replace("|", "&nbsp;".repeat(4)) }
        val expected = expectedLines.joinToString("<br />", "<p>", "</p>")
        val html = osaamisenKartuttaminen(6477)
        assertThat(html).isEqualTo(expected)
        assertThat(HtmlUtils.htmlUnescape(RichTextHtmlSanitizer.sanitize(html).orEmpty()))
            .isEqualTo(HtmlUtils.htmlUnescape(expected))
    }

    @Test
    fun `record 2508 retains both nonbreaking spaces and all eleven line breaks`() {
        val lines = listOf(
            "Intro", "", "Goals", "Suunnitelma\u00a0-tavoite\u00a0(kurssi)", "",
            "First", "Second", "", "Next", "Third", "", "End"
        )
        insert(2508, lines.joinToString("\n"))

        migrate()

        val expected = lines.joinToString("<br />", "<p>", "</p>")
        val html = osaamisenKartuttaminen(2508)
        assertThat(html).isEqualTo(expected)
        assertThat(HtmlUtils.htmlUnescape(RichTextHtmlSanitizer.sanitize(html).orEmpty())).isEqualTo(expected)
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val rows = mapOf(
            1L to "Ready\ntext",
            2L to "<p>Existing HTML</p>",
            3L to "Left\tRight",
            4L to "One\u2028Two",
            5L to listOf("Line", "\t ", "Next").joinToString("\n"),
            6L to "Line\t"
        )
        rows.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(
            mapOf(
                "fallback:review_markup" to 1,
                "fallback:review_tabs" to 3,
                "fallback:review_unicode" to 1
            )
        )
        assertThat(osaamisenKartuttaminen(1)).isEqualTo(rows.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        rows.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(osaamisenKartuttaminen(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(rows)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@KoulutussuunnitelmaOsaamisenKartuttaminenMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261213090400_migrate_koulutussuunnitelma_osaamisen_kartuttaminen_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO koulutussuunnitelma VALUES (?, ?)", id, text)
    }

    private fun osaamisenKartuttaminen(id: Long): String? =
        jdbc.queryForObject("SELECT osaamisen_kartuttaminen FROM koulutussuunnitelma WHERE id = ?", String::class.java, id)
}
