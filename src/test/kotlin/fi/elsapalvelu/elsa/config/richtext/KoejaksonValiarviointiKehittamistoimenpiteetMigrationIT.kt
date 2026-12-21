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
class KoejaksonValiarviointiKehittamistoimenpiteetMigrationIT {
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
        schema = "interim_actions_" + UUID.randomUUID().toString().replace("-", "")
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute(
            "CREATE TABLE koejakson_valiarviointi (id bigint PRIMARY KEY, kehittamistoimenpiteet text, vahvuudet text)"
        )
        jdbc.execute("CREATE TABLE koejakson_valiarviointi_audit (id bigint PRIMARY KEY, kehittamistoimenpiteet text)")
    }

    @Test
    fun `2434 replaces the tab after the period with a single space`() {
        val original = "First sentence.\tSecond sentence.\nNext line"
        migrateReviewedFixture(2434, original)

        assertThat(kehittamistoimenpiteet(2434)).isEqualTo("<p>First sentence. Second sentence.<br />Next line</p>")
    }

    @Test
    fun `3045 preserves an eight-space indent on line seventeen`() {
        val opening = (1..15).map { "Line $it" } + "Recommendations:"
        val original = opening + listOf(" \t-Indented item", "-Unindented item")
        migrateReviewedFixture(3045, original.joinToString("\n"))

        val indent = "&nbsp;".repeat(8)
        val expected = opening + listOf("$indent-Indented item", "-Unindented item")
        assertThat(kehittamistoimenpiteet(3045)).isEqualTo(expected.joinToString("<br />", "<p>", "</p>"))
    }

    @Test
    fun `changeset runs once and preserves blank values and unrelated columns`() {
        val original = "A\u00A0B\u202FC & D\n•\tNext"
        val whitespace = " \t\r\n\u00A0"
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        jdbc.update("INSERT INTO koejakson_valiarviointi_audit VALUES (?, ?)", 1, original)
        jdbc.update("UPDATE koejakson_valiarviointi SET vahvuudet = ? WHERE id = 1", "Other notes")

        migrate()
        migrate()

        assertThat(kehittamistoimenpiteet(1)).isEqualTo("<p>A\u00A0B\u202FC &amp; D<br />• Next</p>")
        assertThat(kehittamistoimenpiteet(2)).isNull()
        assertThat(kehittamistoimenpiteet(3)).isEmpty()
        assertThat(kehittamistoimenpiteet(4)).isEqualTo(whitespace)
        assertThat(jdbc.queryForObject("SELECT kehittamistoimenpiteet FROM koejakson_valiarviointi_audit", String::class.java))
            .isEqualTo(original)
        assertThat(
            jdbc.queryForObject("SELECT vahvuudet FROM koejakson_valiarviointi WHERE id = 1", String::class.java)
        ).isEqualTo("Other notes")
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261216121000")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val fixtures = mapOf(
            1L to "Ready\nnote",
            2434L to "Changed.\tNext sentence",
            3045L to ((1..16).map { "Line $it" } + " \t-Changed").joinToString("\n")
        )
        fixtures.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(mapOf("fallback:review_tabs" to 2))
        assertThat(kehittamistoimenpiteet(1)).isEqualTo(fixtures.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        fixtures.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(kehittamistoimenpiteet(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(fixtures)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@KoejaksonValiarviointiKehittamistoimenpiteetMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261216121000_migrate_koejakson_valiarviointi_kehittamistoimenpiteet_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun migrateReviewedFixture(id: Long, normalized: String) {
        val sql = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_koejakson_valiarviointi_kehittamistoimenpiteet_to_html.sql")
        // Substitute only the fingerprint so synthetic data exercises the same SQL as the verified record.
        val fingerprint = Regex("""\($id, '([a-f0-9]{32})'""").findAll(sql).single().groups[1]
            ?: error("No fingerprint for record $id")
        val digest = requireNotNull(jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized))
        insert(id, normalized.replace("\n", "\r\n"))
        jdbc.execute(sql.replaceRange(fingerprint.range, digest))
    }

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO koejakson_valiarviointi (id, kehittamistoimenpiteet) VALUES (?, ?)", id, text)
    }

    private fun kehittamistoimenpiteet(id: Long): String? =
        jdbc.queryForObject("SELECT kehittamistoimenpiteet FROM koejakson_valiarviointi WHERE id = ?", String::class.java, id)
}
