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
class SeurantajaksoOmaArviointiMigrationIT {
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
        schema = "follow_up_self_assessment_" + UUID.randomUUID().toString().replace("-", "")
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE seurantajakso (id bigint PRIMARY KEY, oma_arviointi text NOT NULL, lisahuomioita text)")
        jdbc.execute("CREATE TABLE seurantajakso_audit (id bigint PRIMARY KEY, oma_arviointi text)")
    }

    @Test
    fun `replaces single tabs after standard list markers and preserves indentation`() {
        val lines = listOf("", "•\tFirst", "", "  - \t Second", "12.\tThird", "o\tFourth", "4)\tFifth", "")
        insert(1, lines.joinToString("\r\n"))

        migrate()

        val expected = listOf("&nbsp;", "• First", "", "&nbsp;&nbsp;- Second", "12. Third", "o Fourth", "4) Fifth", "&nbsp;")
        assertThat(omaArviointi(1)).isEqualTo(expected.joinToString("<br />", "<p>", "</p>"))
    }

    @Test
    fun `applies reviewed heading and inline tab repairs at their original lines`() {
        val roman = List(14) { "Text" }.toMutableList().apply {
            this[3] = "I.\tFirst heading"
            this[13] = "II.\tSecond heading"
        }
        val firstLines = List(7) { "Text" }
        val leading = List(64) { "Text" }
        val fixtures = mapOf(
            154L to roman.joinToString("\n"),
            2607L to (firstLines + listOf("A.\tFirst", "B.\tSecond", "C.\tThird")).joinToString("\n"),
            5755L to (leading + "Text \tcontinues ").joinToString("\n")
        )

        migrateReviewedFixtures(fixtures)

        roman[3] = "I. First heading"
        roman[13] = "II. Second heading"
        assertThat(omaArviointi(154)).isEqualTo(roman.joinToString("<br />", "<p>", "</p>"))
        assertThat(omaArviointi(2607)).isEqualTo(
            (firstLines + listOf("A. First", "B. Second", "C. Third")).joinToString("<br />", "<p>", "</p>")
        )
        assertThat(omaArviointi(5755)).isEqualTo(
            (leading + "Text continues&nbsp;").joinToString("<br />", "<p>", "</p>")
        )
    }

    @Test
    fun `4547 preserves two columns and blank lines around the tables`() {
        val lines = listOf(
            "Summary", "", "Task A & B\t1.1.25", "Task C\t2.1.25", "Comment", "Another comment",
            "Task D\t3.1.25", "Task E\t4.1.25", ""
        )

        migrateReviewedFixtures(mapOf(4547L to lines.joinToString("\n")))

        assertThat(omaArviointi(4547)).isEqualTo(
            "<p>Summary<br />&nbsp;</p>" +
                "<table><tbody><tr><td>Task A &amp; B</td><td>1.1.25</td></tr>" +
                "<tr><td>Task C</td><td>2.1.25</td></tr></tbody></table>" +
                "<p>Comment<br />Another comment</p>" +
                "<table><tbody><tr><td>Task D</td><td>3.1.25</td></tr>" +
                "<tr><td>Task E</td><td>4.1.25</td></tr></tbody></table><p>&nbsp;</p>"
        )
    }

    @Test
    fun `replaces reviewed smile and private-use arrow without changing adjacent text`() {
        migrateReviewedFixtures(
            mapOf(5365L to "Palaute😊 ", 5398L to "Havainto \uF0E0(seuranta)")
        )

        assertThat(omaArviointi(5365)).isEqualTo("<p>Palaute:)&nbsp;</p>")
        assertThat(omaArviointi(5398)).isEqualTo("<p>Havainto -&gt;(seuranta)</p>")
    }

    @Test
    fun `changeset applies once and preserves the original Unicode spaces`() {
        val original = "A\u00a0B\u202fC & D, &amp; and < 5 > 3"
        val indentation = "\u2002".repeat(4)
        val lines = listOf("Summary", indentation + "-First", indentation + "-Second", indentation + "-Third")
        val whitespace = " \t\r\n\u00a0\u202f"
        insert(2042, original)
        insert(6552, lines.joinToString("\n"))
        insert(1, "")
        insert(2, whitespace)
        jdbc.update("INSERT INTO seurantajakso_audit VALUES (?, ?)", 2042, original)
        jdbc.update("UPDATE seurantajakso SET lisahuomioita = ? WHERE id = 2042", "Other notes")

        migrate()
        migrate()

        assertThat(omaArviointi(2042)).isEqualTo("<p>A\u00a0B\u202fC &amp; D, &amp;amp; and &lt; 5 &gt; 3</p>")
        assertThat(omaArviointi(6552)).isEqualTo(lines.joinToString("<br />", "<p>", "</p>"))
        assertThat(omaArviointi(1)).isEmpty()
        assertThat(omaArviointi(2)).isEqualTo(whitespace)
        assertThat(jdbc.queryForObject("SELECT oma_arviointi FROM seurantajakso_audit", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT lisahuomioita FROM seurantajakso WHERE id = 2042", String::class.java))
            .isEqualTo("Other notes")
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261214191000")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val fixtures = mapOf(
            1L to "Ready\ntext",
            2L to "Label\tValue",
            3L to "<p>Existing HTML</p>",
            4547L to "Changed description\t1.1.25",
            5365L to "Changed assessment😊",
            5398L to "Changed \uF0E0(assessment)"
        )
        fixtures.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(
            mapOf(
                "fallback:review_tabs" to 2,
                "fallback:review_markup" to 1,
                "fallback:review_unicode" to 2
            )
        )
        assertThat(omaArviointi(1)).isEqualTo(fixtures.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        fixtures.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(omaArviointi(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(fixtures)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@SeurantajaksoOmaArviointiMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261214191000_migrate_seurantajakso_oma_arviointi_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun migrateReviewedFixtures(fixtures: Map<Long, String>) {
        val sql = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_seurantajakso_oma_arviointi_to_html.sql")
        // Use the fixture fingerprints while retaining the exact production conversion rules.
        fixtures.forEach { (id, normalized) -> insert(id, normalized.replace("\n", "\r\n")) }
        val fixtureSql = fixtures.entries.fold(sql) { source, (id, normalized) ->
            val fingerprint = Regex("""\($id, '([a-f0-9]{32})'""").findAll(source).single().groups[1]
                ?: error("No fingerprint for record $id")
            val digest = requireNotNull(jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized))
            source.replaceRange(fingerprint.range, digest)
        }
        jdbc.execute(fixtureSql)
    }

    private fun insert(id: Long, text: String) {
        jdbc.update("INSERT INTO seurantajakso (id, oma_arviointi) VALUES (?, ?)", id, text)
    }

    private fun omaArviointi(id: Long): String? =
        jdbc.queryForObject("SELECT oma_arviointi FROM seurantajakso WHERE id = ?", String::class.java, id)
}
