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
class ValmistumispyyntoVanhentuneetSuorituksetMigrationIT {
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
        schema = "expired_credits_" + UUID.randomUUID().toString().replace("-", "")
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute(
            "CREATE TABLE valmistumispyynto (id bigint PRIMARY KEY, selvitys_vanhentuneista_suorituksista text, virkailijan_saate text)"
        )
        jdbc.execute("CREATE TABLE valmistumispyynto_audit (id bigint PRIMARY KEY, selvitys_vanhentuneista_suorituksista text)")
    }

    @Test
    fun `649 keeps both eight-space indents and the blank line between them`() {
        val opening = (1..14).map { "Line $it" }
        val original = opening + listOf("\tFirst paragraph", "\t", "\tSecond paragraph", "Next line")
        migrateReviewedFixture(649, original.joinToString("\n"))

        val indent = "&nbsp;".repeat(8)
        val expected = opening + listOf("${indent}First paragraph", "", "${indent}Second paragraph", "Next line")
        assertThat(selvitysVanhentuneistaSuorituksista(649)).isEqualTo(expected.joinToString("<br />", "<p>", "</p>"))
    }

    @Test
    fun `3196 removes U+E113 but keeps line twenty-five blank`() {
        val opening = (1..23).map { "Line $it" } + ""
        val original = opening + listOf("\uE113", "Next paragraph")
        migrateReviewedFixture(3196, original.joinToString("\n"))

        val expected = opening + listOf("", "Next paragraph")
        assertThat(selvitysVanhentuneistaSuorituksista(3196)).isEqualTo(expected.joinToString("<br />", "<p>", "</p>"))
    }

    @Test
    fun `changeset runs once and preserves blank values and unrelated columns`() {
        val original = "A\u00A0B\u202FC & D\n•\tNext"
        val whitespace = " \t\r\n\u00A0"
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        jdbc.update("INSERT INTO valmistumispyynto_audit VALUES (?, ?)", 1, original)
        jdbc.update("UPDATE valmistumispyynto SET virkailijan_saate = ? WHERE id = 1", "Other notes")

        migrate()
        migrate()

        assertThat(selvitysVanhentuneistaSuorituksista(1)).isEqualTo("<p>A\u00A0B\u202FC &amp; D<br />• Next</p>")
        assertThat(selvitysVanhentuneistaSuorituksista(2)).isNull()
        assertThat(selvitysVanhentuneistaSuorituksista(3)).isEmpty()
        assertThat(selvitysVanhentuneistaSuorituksista(4)).isEqualTo(whitespace)
        assertThat(jdbc.queryForObject("SELECT selvitys_vanhentuneista_suorituksista FROM valmistumispyynto_audit", String::class.java))
            .isEqualTo(original)
        assertThat(
            jdbc.queryForObject("SELECT virkailijan_saate FROM valmistumispyynto WHERE id = 1", String::class.java)
        ).isEqualTo("Other notes")
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261217141600")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val fixtures = mapOf(
            1L to "Ready\nnote",
            649L to ((1..14).map { "Line $it" } + "\tChanged").joinToString("\n"),
            3196L to ((1..24).map { "Line $it" } + "\uE113" + "Changed").joinToString("\n")
        )
        fixtures.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(mapOf("fallback:review_tabs" to 1, "fallback:review_unicode" to 1))
        assertThat(selvitysVanhentuneistaSuorituksista(1)).isEqualTo(fixtures.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        fixtures.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(selvitysVanhentuneistaSuorituksista(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(fixtures)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@ValmistumispyyntoVanhentuneetSuorituksetMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/" +
            "20261217141600_migrate_valmistumispyynto_selvitys_vanhentuneista_suorituksista_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun migrateReviewedFixture(id: Long, normalized: String) {
        val sql = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_valmistumispyynto_selvitys_vanhentuneista_suorituksista_to_html.sql")
        // Substitute only the fingerprint so synthetic data exercises the same SQL as the verified record.
        val fingerprint = Regex("""\($id, '([a-f0-9]{32})'""").findAll(sql).single().groups[1]
            ?: error("No fingerprint for record $id")
        val digest = requireNotNull(jdbc.queryForObject("SELECT md5(?)", String::class.java, normalized))
        insert(id, normalized.replace("\n", "\r\n"))
        jdbc.execute(sql.replaceRange(fingerprint.range, digest))
    }

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO valmistumispyynto (id, selvitys_vanhentuneista_suorituksista) VALUES (?, ?)", id, text)
    }

    private fun selvitysVanhentuneistaSuorituksista(id: Long): String? =
        jdbc.queryForObject("SELECT selvitys_vanhentuneista_suorituksista FROM valmistumispyynto WHERE id = ?", String::class.java, id)
}
