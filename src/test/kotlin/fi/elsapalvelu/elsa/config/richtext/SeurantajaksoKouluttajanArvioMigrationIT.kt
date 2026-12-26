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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.testcontainers.postgresql.PostgreSQLContainer

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SeurantajaksoKouluttajanArvioMigrationIT {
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
        schema = "follow_up_assessment_${UUID.randomUUID().toString().replace("-", "")}"
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE seurantajakso (id bigint PRIMARY KEY, kouluttajan_arvio text, oma_arviointi text)")
        jdbc.execute("CREATE TABLE seurantajakso_audit (id bigint PRIMARY KEY, kouluttajan_arvio text)")
    }

    @Test
    fun `changeset applies once and preserves legacy whitespace and literal text`() {
        val original = "\r\nA  & B < 100 > 2  \r  indent\n"
        val whitespace = " \t\r\n\u00a0\u202f"
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        insert(5, "A\u00a0B\u202fC")
        jdbc.update("INSERT INTO seurantajakso_audit VALUES (?, ?)", 1, original)
        jdbc.update("UPDATE seurantajakso SET oma_arviointi = ? WHERE id = 1", original)

        migrate()
        migrate()

        assertThat(kouluttajanArvio(1)).isEqualTo(
            "<p>&nbsp;<br />A&nbsp; &amp; B &lt; 100 &gt; 2&nbsp;&nbsp;<br />&nbsp;&nbsp;indent<br />&nbsp;</p>"
        )
        assertThat(kouluttajanArvio(2)).isNull()
        assertThat(kouluttajanArvio(3)).isEmpty()
        assertThat(kouluttajanArvio(4)).isEqualTo(whitespace)
        assertThat(kouluttajanArvio(5)).isEqualTo("<p>A\u00a0B\u202fC</p>")
        assertThat(jdbc.queryForObject("SELECT kouluttajan_arvio FROM seurantajakso_audit", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT oma_arviointi FROM seurantajakso WHERE id = 1", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261214091500")
    }

    @Test
    fun `956 replaces the two tabs after lettered markers with one space`() {
        val lines = listOf("a.\tFirst item", "b.\tSecond item", "")

        migrateReviewedFixture(956, lines.joinToString("\n"))

        assertThat(kouluttajanArvio(956)).isEqualTo("<p>a. First item<br />b. Second item<br />&nbsp;</p>")
    }

    @ParameterizedTest
    @CsvSource("2861,7,2,true", "2912,6,2,false", "2916,10,1,true", "2919,10,2,true")
    fun `removes reviewed trailing tabs while preserving breaks and bullet spacing`(
        id: Long,
        lineNumber: Int,
        tabCount: Int,
        spaceBeforeTab: Boolean
    ) {
        val heading = if (spaceBeforeTab) "Heading " else "Heading"
        val leadingLines = List(lineNumber - 1) { "Line ${it + 1}" }
        val lines = leadingLines + (heading + "\t".repeat(tabCount) + " ") + listOf("", "•\tItem")

        migrateReviewedFixture(id, lines.joinToString("\n"))

        val expectedHeading = if (spaceBeforeTab) "Heading&nbsp;" else "Heading"
        val expected = leadingLines + expectedHeading + listOf("", "• Item")
        assertThat(kouluttajanArvio(id)).isEqualTo(expected.joinToString("<br />", "<p>", "</p>"))
    }

    @Test
    fun `4805 replaces the smile at the end of the sentence and keeps its line break`() {
        val lines = listOf("Title", "Sentence. 🙂", "", "Next line")

        migrateReviewedFixture(4805, lines.joinToString("\n"))

        assertThat(kouluttajanArvio(4805)).isEqualTo("<p>Title<br />Sentence. :)<br /><br />Next line</p>")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val fixtures = mapOf(
            1L to "Ready\ntext",
            2L to "<p>Existing HTML</p>",
            956L to "a.\tChanged item",
            2861L to "Changed heading\t",
            4805L to "Changed sentence. 🙂\nNext line",
            4806L to "Another smile. 🙂\nNext line"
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
        assertThat(kouluttajanArvio(1)).isEqualTo(fixtures.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        fixtures.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(kouluttajanArvio(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(fixtures)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@SeurantajaksoKouluttajanArvioMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261214091500_migrate_seurantajakso_kouluttajan_arvio_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO seurantajakso (id, kouluttajan_arvio) VALUES (?, ?)", id, text)
    }

    private fun kouluttajanArvio(id: Long): String? =
        jdbc.queryForObject("SELECT kouluttajan_arvio FROM seurantajakso WHERE id = ?", String::class.java, id)

    private fun migrateReviewedFixture(id: Long, normalized: String) {
        val sql = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_seurantajakso_kouluttajan_arvio_to_html.sql")
        // Use the fixture fingerprint while retaining the exact production conversion rules.
        insert(id, normalized.replace("\n", "\r\n"))
        val fingerprint = Regex("""\($id, '([a-f0-9]{32})'""").findAll(sql).single().groups[1]
            ?: error("No fingerprint for record $id")
        val digest = requireNotNull(jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized))
        jdbc.execute(sql.replaceRange(fingerprint.range, digest))
    }
}
