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
class SuoritusarviointiSanallinenArviointiMigrationIT {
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
        schema = "trainer_assessment_${UUID.randomUUID().toString().replace("-", "")}"
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE suoritusarviointi (id bigint PRIMARY KEY, sanallinen_arviointi text, sanallinen_itsearviointi text)")
        jdbc.execute("CREATE TABLE suoritusarviointi_audit (id bigint PRIMARY KEY, sanallinen_arviointi text)")
    }

    @Test
    fun `changeset runs once and preserves line breaks literal text and empty values`() {
        val original = "\r\nA  & B < 100 > 2  \r  indent\n"
        val whitespace = " \t\r\n\u00a0\u202f"
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        insert(5, "A\u00a0B\u202fC")
        jdbc.update("INSERT INTO suoritusarviointi_audit VALUES (?, ?)", 1, original)
        jdbc.update("UPDATE suoritusarviointi SET sanallinen_itsearviointi = ? WHERE id = 1", original)

        migrate()
        migrate()

        assertThat(sanallinenArviointi(1)).isEqualTo(
            "<p>&nbsp;<br />A&nbsp; &amp; B &lt; 100 &gt; 2&nbsp;&nbsp;<br />&nbsp;&nbsp;indent<br />&nbsp;</p>"
        )
        assertThat(sanallinenArviointi(2)).isNull()
        assertThat(sanallinenArviointi(3)).isEmpty()
        assertThat(sanallinenArviointi(4)).isEqualTo(whitespace)
        assertThat(sanallinenArviointi(5)).isEqualTo("<p>A\u00a0B\u202fC</p>")
        assertThat(jdbc.queryForObject("SELECT sanallinen_arviointi FROM suoritusarviointi_audit", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT sanallinen_itsearviointi FROM suoritusarviointi WHERE id = 1", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261213173000")
    }

    @Test
    fun `tab rules retain indentation blank lines and date alignment`() {
        insert(1, "1.\tNumbered item")
        migrateReviewedFixtures(
            mapOf(
                1773L to listOf("Trailing \t  ", "\t ", "\tIndented", "•\t Bullet", "Text \t separated").joinToString("\n"),
                3300L to listOf("Title", "", "  Date\t\t1.1.2020").joinToString("\n")
            )
        )

        assertThat(sanallinenArviointi(1)).isEqualTo("<p>1. Numbered item</p>")
        assertThat(sanallinenArviointi(1773)).isEqualTo(
            "<p>Trailing&nbsp;<br /><br />&nbsp;&nbsp;&nbsp;&nbsp;Indented<br />• Bullet<br />Text separated</p>"
        )
        val expectedGap = "&nbsp;".repeat(5) + " "
        assertThat(sanallinenArviointi(3300)).isEqualTo("<p>Title<br /><br />&nbsp;&nbsp;Date" + expectedGap + "1.1.2020</p>")
    }

    @Test
    fun `reviewed rubrics keep three columns and scores on their original lines`() {
        val lines = listOf("Before", "", "Heading\t\t", "1\tCriterion & detail\t3", "2\tLong criterion", "\t4") +
            List(14) { "Criterion note ${it + 1}" } + "After"
        migrateReviewedFixtures(mapOf(12321L to lines.joinToString("\n"), 15051L to lines.joinToString("\n")))

        val tableStart = "<table><tbody>" +
            """<tr><td colspan="3">Heading</td></tr>""" +
            "<tr><td>1</td><td>Criterion &amp; detail</td><td>3</td></tr>" +
            """<tr><td>2</td><td colspan="2">Long criterion</td></tr>""" +
            "<tr><td>&nbsp;</td><td>&nbsp;</td><td>4</td></tr>"
        for (id in listOf(12321L, 15051L)) {
            val html = requireNotNull(sanallinenArviointi(id))
            assertThat(html).startsWith("<p>Before<br />&nbsp;</p>" + tableStart)
                .endsWith("""<tr><td colspan="3">Criterion note 14</td></tr></tbody></table><p>After</p>""")
            assertThat(Regex("<tr>").findAll(html).count()).isEqualTo(18)
            assertThat(RichTextHtmlSanitizer.sanitize(html)).contains(tableStart.replace("&nbsp;", "\u00a0"))
        }
    }

    @Test
    fun `reviewed Unicode fixes retain the literal text and line breaks`() {
        migrateReviewedFixtures(
            mapOf(
                21733L to "TUR\u0002BT-lastuilla",
                23996L to listOf("List", "\uf0b7", "First", " \uf0b7", "Second").joinToString("\n")
            )
        )

        assertThat(sanallinenArviointi(21733)).isEqualTo("<p>TUR-BT-lastuilla</p>")
        assertThat(sanallinenArviointi(23996)).isEqualTo("<p>List<br />•<br />First<br />&nbsp;•<br />Second</p>")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val fixtures = mapOf(
            1L to "Ready\ntext",
            2L to "<p>Existing HTML</p>",
            1773L to "Changed\t",
            12321L to "Changed\tcolumn",
            21733L to "Changed TUR\u0002BT-lastuilla",
            23996L to "Changed\n\uf0b7"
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
        assertThat(sanallinenArviointi(1)).isEqualTo(fixtures.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        fixtures.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(sanallinenArviointi(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(fixtures)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@SuoritusarviointiSanallinenArviointiMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261213173000_migrate_suoritusarviointi_sanallinen_arviointi_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO suoritusarviointi (id, sanallinen_arviointi) VALUES (?, ?)", id, text)
    }

    private fun sanallinenArviointi(id: Long): String? =
        jdbc.queryForObject("SELECT sanallinen_arviointi FROM suoritusarviointi WHERE id = ?", String::class.java, id)

    private fun migrateReviewedFixtures(fixtures: Map<Long, String>) {
        val sql = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_suoritusarviointi_sanallinen_arviointi_to_html.sql")
        // Use the fixture fingerprints while retaining the exact production conversion rules.
        val withFixtureFingerprints = fixtures.entries.fold(sql) { source, (id, normalized) ->
            insert(id, normalized.replace("\n", "\r\n"))
            val fingerprint = Regex("""\($id, '([a-f0-9]{32})'""").findAll(source).single().groups[1]
                ?: error("No fingerprint for record $id")
            val digest = requireNotNull(jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized))
            source.replaceRange(fingerprint.range, digest)
        }
        jdbc.execute(withFixtureFingerprints)
    }
}
