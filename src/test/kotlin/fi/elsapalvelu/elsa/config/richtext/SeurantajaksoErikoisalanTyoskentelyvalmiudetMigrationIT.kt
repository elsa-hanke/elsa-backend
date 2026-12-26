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
class SeurantajaksoErikoisalanTyoskentelyvalmiudetMigrationIT {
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
        schema = "specialty_readiness_" + UUID.randomUUID().toString().replace("-", "")
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute(
            """
            CREATE TABLE seurantajakso (
                id bigint PRIMARY KEY,
                erikoisalan_tyoskentelyvalmiudet text,
                kouluttajan_arvio text
            )
            """.trimIndent()
        )
        jdbc.execute("CREATE TABLE seurantajakso_audit (id bigint PRIMARY KEY, erikoisalan_tyoskentelyvalmiudet text)")
    }

    @Test
    fun `collapses one tab after each verified list marker and preserves blank lines and indentation`() {
        val lines = listOf("", "•\tFirst", "", "  - \t Second")
        insert(1, lines.joinToString("\r\n") + "\r12.\tThird\n")

        migrate()

        assertThat(erikoisalanTyoskentelyvalmiudet(1)).isEqualTo(
            "<p>&nbsp;<br />• First<br /><br />&nbsp;&nbsp;- Second<br />12. Third<br />&nbsp;</p>"
        )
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
        jdbc.update("UPDATE seurantajakso SET kouluttajan_arvio = ? WHERE id = 1", "<p>Other assessment</p>")

        migrate()
        migrate()

        assertThat(erikoisalanTyoskentelyvalmiudet(1)).isEqualTo("<p>A\u00a0B\u202fC &amp; D, &amp;amp; and &lt; 5 &gt; 3</p>")
        assertThat(erikoisalanTyoskentelyvalmiudet(2)).isNull()
        assertThat(erikoisalanTyoskentelyvalmiudet(3)).isEmpty()
        assertThat(erikoisalanTyoskentelyvalmiudet(4)).isEqualTo(whitespace)
        assertThat(
            jdbc.queryForObject("SELECT erikoisalan_tyoskentelyvalmiudet FROM seurantajakso_audit", String::class.java)
        ).isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT kouluttajan_arvio FROM seurantajakso WHERE id = 1", String::class.java))
            .isEqualTo("<p>Other assessment</p>")
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261214135500")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val fixtures = mapOf(
            1L to "Ready\ntext",
            2L to "Label\tValue",
            3L to "1)\tUnreviewed marker",
            4L to "•\t\tPossible alignment",
            5L to "<p>Existing HTML</p>",
            6L to "A\u2028B"
        )
        fixtures.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(
            mapOf(
                "fallback:review_tabs" to 3,
                "fallback:review_markup" to 1,
                "fallback:review_unicode" to 1
            )
        )
        assertThat(erikoisalanTyoskentelyvalmiudet(1)).isEqualTo(fixtures.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        fixtures.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(erikoisalanTyoskentelyvalmiudet(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(fixtures)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@SeurantajaksoErikoisalanTyoskentelyvalmiudetMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261214135500_migrate_seurantajakso_erikoisalan_tyoskentelyvalmiudet_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO seurantajakso (id, erikoisalan_tyoskentelyvalmiudet) VALUES (?, ?)", id, text)
    }

    private fun erikoisalanTyoskentelyvalmiudet(id: Long): String? =
        jdbc.queryForObject("SELECT erikoisalan_tyoskentelyvalmiudet FROM seurantajakso WHERE id = ?", String::class.java, id)
}
