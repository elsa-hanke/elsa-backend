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
class SuoritusarviointiSanallinenItsearviointiMigrationIT {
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
        schema = "self_assessment_${UUID.randomUUID().toString().replace("-", "")}"
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE suoritusarviointi (id bigint PRIMARY KEY, sanallinen_arviointi text, sanallinen_itsearviointi text)")
        jdbc.execute("CREATE TABLE suoritusarviointi_audit (id bigint PRIMARY KEY, sanallinen_itsearviointi text)")
    }

    @Test
    fun `changeset runs once and preserves legacy whitespace and literal text`() {
        val original = "\r\nA  & B < 100 > 2  \r  indent\n"
        val whitespace = " \t\r\n\u00a0\u202f"
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        insert(5, "A\u00a0B\u202fC")
        jdbc.update("INSERT INTO suoritusarviointi_audit VALUES (?, ?)", 1, original)
        jdbc.update("UPDATE suoritusarviointi SET sanallinen_arviointi = ? WHERE id = 1", original)

        migrate()
        migrate()

        assertThat(sanallinenItsearviointi(1)).isEqualTo(
            "<p>&nbsp;<br />A&nbsp; &amp; B &lt; 100 &gt; 2&nbsp;&nbsp;<br />&nbsp;&nbsp;indent<br />&nbsp;</p>"
        )
        assertThat(sanallinenItsearviointi(2)).isNull()
        assertThat(sanallinenItsearviointi(3)).isEmpty()
        assertThat(sanallinenItsearviointi(4)).isEqualTo(whitespace)
        assertThat(sanallinenItsearviointi(5)).isEqualTo("<p>A\u00a0B\u202fC</p>")
        assertThat(jdbc.queryForObject("SELECT sanallinen_itsearviointi FROM suoritusarviointi_audit", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT sanallinen_arviointi FROM suoritusarviointi WHERE id = 1", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261213183000")
    }

    @Test
    fun `19886 retains the spacing of all four eight-column tab stops`() {
        val lines = MutableList(22) { "Line ${it + 1}" }
        val expectedLines = lines.toMutableList()
        val headingLengthsAndSpaces = mapOf(15 to (47 to 1), 18 to (26 to 6), 20 to (22 to 2), 21 to (23 to 1))
        headingLengthsAndSpaces.forEach { (line, spacing) ->
            val (length, expectedSpaces) = spacing
            val heading = "1. " + "A".repeat(length - 3)
            lines[line - 1] = "$heading\tNotes"
            expectedLines[line - 1] = heading + "&nbsp;".repeat(expectedSpaces - 1) + " Notes"
        }

        migrateReviewedFixture(19886, lines.joinToString("\n"))

        assertThat(sanallinenItsearviointi(19886)).isEqualTo(expectedLines.joinToString("<br />", "<p>", "</p>"))
    }

    @Test
    fun `23999 converts both private-use bullets and keeps one space after list markers`() {
        val lines = listOf("o\tFirst item", "\uf0a7\tFirst heading", "•\tSecond item", "\uf0a7\tSecond heading")

        migrateReviewedFixture(23999, lines.joinToString("\n"))

        assertThat(sanallinenItsearviointi(23999)).isEqualTo("<p>o First item<br />◦ First heading<br />• Second item<br />◦ Second heading</p>")
    }

    @Test
    fun `24005 converts both private-use bullets and the arrow and retains line breaks`() {
        val lines = listOf("-\tFirst item", "\uf0a7\tFirst heading", "\uf0a7\tSecond heading", "o\t\uf0e0 Next step")

        migrateReviewedFixture(24005, lines.joinToString("\n"))

        assertThat(sanallinenItsearviointi(24005)).isEqualTo("<p>- First item<br />◦ First heading<br />◦ Second heading<br />o -&gt; Next step</p>")
    }

    @Test
    fun `27945 removes the trailing tab and retains the blank line`() {
        val lines = listOf("Before", "Heading\t ", "", "After")

        migrateReviewedFixture(27945, lines.joinToString("\n"))

        assertThat(sanallinenItsearviointi(27945)).isEqualTo("<p>Before<br />Heading<br /><br />After</p>")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val fixtures = mapOf(
            1L to "Ready\ntext",
            2L to "<p>Existing HTML</p>",
            19886L to "Changed heading\tNotes",
            23999L to "\uf0a7\tChanged heading",
            24005L to "o\t\uf0e0 Changed text",
            27945L to listOf("Before", "Changed heading\t", "After").joinToString("\n")
        )
        fixtures.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(
            mapOf(
                "fallback:review_markup" to 1,
                "fallback:review_tabs" to 2,
                "fallback:review_unicode" to 2
            )
        )
        assertThat(sanallinenItsearviointi(1)).isEqualTo(fixtures.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        // The generic conversion starts from the text after the reviewed list-marker tab normalization.
        val fallbackText = fixtures + (24005L to "o \uf0e0 Changed text")
        fallbackText.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(sanallinenItsearviointi(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(fixtures)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@SuoritusarviointiSanallinenItsearviointiMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261213183000_migrate_suoritusarviointi_sanallinen_itsearviointi_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO suoritusarviointi (id, sanallinen_itsearviointi) VALUES (?, ?)", id, text)
    }

    private fun sanallinenItsearviointi(id: Long): String? =
        jdbc.queryForObject("SELECT sanallinen_itsearviointi FROM suoritusarviointi WHERE id = ?", String::class.java, id)

    private fun migrateReviewedFixture(id: Long, normalized: String) {
        val sql = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_suoritusarviointi_sanallinen_itsearviointi_to_html.sql")
        // Use the fixture fingerprint while retaining the exact production conversion rules.
        insert(id, normalized.replace("\n", "\r\n"))
        val fingerprint = Regex("""\($id, '([a-f0-9]{32})'""").findAll(sql).single().groups[1]
            ?: error("No fingerprint for record $id")
        val digest = requireNotNull(jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized))
        jdbc.execute(sql.replaceRange(fingerprint.range, digest))
    }
}
