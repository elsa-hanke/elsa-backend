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
class KoejaksonValiarviointiVahvuudetMigrationIT {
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
        schema = "interim_strengths_" + UUID.randomUUID().toString().replace("-", "")
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute(
            "CREATE TABLE koejakson_valiarviointi (id bigint PRIMARY KEY, vahvuudet text, kehittamistoimenpiteet text)"
        )
        jdbc.execute("CREATE TABLE koejakson_valiarviointi_audit (id bigint PRIMARY KEY, vahvuudet text)")
    }

    @Test
    fun `2167 replaces both private-use markers and preserves the nested indent`() {
        val indent = " ".repeat(8)
        val original = listOf("•\tStrength", "${indent}\uF076\tFirst detail", "${indent}\uF076\tSecond detail", "", "Next")
        migrateReviewedFixture(2167, original.joinToString("\n"))

        val htmlIndent = "&nbsp;".repeat(8)
        val expected = listOf("• Strength", "${htmlIndent}◦ First detail", "${htmlIndent}◦ Second detail", "", "Next")
        assertThat(vahvuudet(2167)).isEqualTo(expected.joinToString("<br />", "<p>", "</p>"))
    }

    @Test
    fun `2442 replaces eleven leading tabs with eight spaces each`() {
        val items = (1..4).map { "-> Detail $it" } + (1..7).map { "-Item $it" }
        val original = listOf("Strengths", "") + items.map { "\t$it" } + "Summary"
        migrateReviewedFixture(2442, original.joinToString("\n"))

        val htmlIndent = "&nbsp;".repeat(8)
        val expected = listOf("Strengths", "") + items.map { htmlIndent + it.replace(">", "&gt;") } + "Summary"
        assertThat(vahvuudet(2442)).isEqualTo(expected.joinToString("<br />", "<p>", "</p>"))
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
        jdbc.update("UPDATE koejakson_valiarviointi SET kehittamistoimenpiteet = ? WHERE id = 1", "Other notes")

        migrate()
        migrate()

        assertThat(vahvuudet(1)).isEqualTo("<p>A\u00A0B\u202FC &amp; D<br />• Next</p>")
        assertThat(vahvuudet(2)).isNull()
        assertThat(vahvuudet(3)).isEmpty()
        assertThat(vahvuudet(4)).isEqualTo(whitespace)
        assertThat(jdbc.queryForObject("SELECT vahvuudet FROM koejakson_valiarviointi_audit", String::class.java))
            .isEqualTo(original)
        assertThat(
            jdbc.queryForObject("SELECT kehittamistoimenpiteet FROM koejakson_valiarviointi WHERE id = 1", String::class.java)
        ).isEqualTo("Other notes")
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261216115200")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val fixtures = mapOf(
            1L to "Ready\nnote",
            2167L to " ".repeat(8) + "\uF076\tChanged",
            2442L to "\t-Changed"
        )
        fixtures.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(mapOf("fallback:review_tabs" to 1, "fallback:review_unicode" to 1))
        assertThat(vahvuudet(1)).isEqualTo(fixtures.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        fixtures.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(vahvuudet(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(fixtures)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@KoejaksonValiarviointiVahvuudetMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261216115200_migrate_koejakson_valiarviointi_vahvuudet_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun migrateReviewedFixture(id: Long, normalized: String) {
        val sql = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_koejakson_valiarviointi_vahvuudet_to_html.sql")
        // Substitute only the fingerprint so synthetic data exercises the same SQL as the verified record.
        val fingerprint = Regex("""\($id, '([a-f0-9]{32})'""").findAll(sql).single().groups[1]
            ?: error("No fingerprint for record $id")
        val digest = requireNotNull(jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized))
        insert(id, normalized.replace("\n", "\r\n"))
        jdbc.execute(sql.replaceRange(fingerprint.range, digest))
    }

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO koejakson_valiarviointi (id, vahvuudet) VALUES (?, ?)", id, text)
    }

    private fun vahvuudet(id: Long): String? =
        jdbc.queryForObject("SELECT vahvuudet FROM koejakson_valiarviointi WHERE id = ?", String::class.java, id)
}
