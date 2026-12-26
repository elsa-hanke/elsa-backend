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
class SeurantajaksoJatkotoimetJaRaportointiMigrationIT {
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
        schema = "follow_up_actions_" + UUID.randomUUID().toString().replace("-", "")
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute(
            """
            CREATE TABLE seurantajakso (
                id bigint PRIMARY KEY,
                jatkotoimet_ja_raportointi text,
                erikoisalan_tyoskentelyvalmiudet text
            )
            """.trimIndent()
        )
        jdbc.execute("CREATE TABLE seurantajakso_audit (id bigint PRIMARY KEY, jatkotoimet_ja_raportointi text)")
    }

    @Test
    fun `replaces single tabs after verified list markers and preserves line structure`() {
        val lines = listOf("", "•\tFirst", "", "  - \t Second", "12.\tThird", "o\tFourth", "4)\tFifth", "")
        insert(1, lines.joinToString("\r\n"))

        migrate()

        val expectedLines = listOf("&nbsp;", "• First", "", "&nbsp;&nbsp;- Second", "12. Third", "o Fourth", "4) Fifth", "&nbsp;")
        assertThat(jatkotoimetJaRaportointi(1)).isEqualTo(expectedLines.joinToString("<br />", "<p>", "</p>"))
    }

    @Test
    fun `3070 replaces both private-use list markers and keeps their lines`() {
        val preceding = List(13) { "Line " + (it + 1) }
        val original = preceding + listOf("\uF0A7\tFirst", "\uF0A7\tSecond", "", "o\tThird")
        insert(3070, original.joinToString("\n"))

        migrate()

        val expected = preceding + listOf("◦ First", "◦ Second", "", "o Third")
        assertThat(jatkotoimetJaRaportointi(3070)).isEqualTo(expected.joinToString("<br />", "<p>", "</p>"))
    }

    @Test
    fun `changeset applies once and preserves nonbreaking spaces and literal ampersands`() {
        val original = "A\u00a0B\u202fC & D, &amp; and < 5 > 3"
        val whitespace = " \t\r\n\u00a0\u202f"
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        jdbc.update("INSERT INTO seurantajakso_audit VALUES (?, ?)", 1, original)
        jdbc.update("UPDATE seurantajakso SET erikoisalan_tyoskentelyvalmiudet = ? WHERE id = 1", "<p>Other trainer notes</p>")

        migrate()
        migrate()

        assertThat(jatkotoimetJaRaportointi(1)).isEqualTo("<p>A\u00a0B\u202fC &amp; D, &amp;amp; and &lt; 5 &gt; 3</p>")
        assertThat(jatkotoimetJaRaportointi(2)).isNull()
        assertThat(jatkotoimetJaRaportointi(3)).isEmpty()
        assertThat(jatkotoimetJaRaportointi(4)).isEqualTo(whitespace)
        assertThat(
            jdbc.queryForObject("SELECT jatkotoimet_ja_raportointi FROM seurantajakso_audit", String::class.java)
        ).isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT erikoisalan_tyoskentelyvalmiudet FROM seurantajakso WHERE id = 1", String::class.java))
            .isEqualTo("<p>Other trainer notes</p>")
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261214142900")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val privateBullet = "\uF0A7\tUnreviewed marker"
        val fixtures = mapOf(
            1L to "Ready\ntext",
            2L to "Label\tValue",
            3L to "•\t\tPossible alignment",
            4L to "<p>Existing HTML</p>",
            3070L to (List(12) { "Text" } + privateBullet).joinToString("\n"),
            3071L to (List(13) { "Text" } + privateBullet).joinToString("\n")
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
        assertThat(jatkotoimetJaRaportointi(1)).isEqualTo(fixtures.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        fixtures.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(jatkotoimetJaRaportointi(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(fixtures)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@SeurantajaksoJatkotoimetJaRaportointiMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261214142900_migrate_seurantajakso_jatkotoimet_ja_raportointi_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO seurantajakso (id, jatkotoimet_ja_raportointi) VALUES (?, ?)", id, text)
    }

    private fun jatkotoimetJaRaportointi(id: Long): String? =
        jdbc.queryForObject("SELECT jatkotoimet_ja_raportointi FROM seurantajakso WHERE id = ?", String::class.java, id)
}
