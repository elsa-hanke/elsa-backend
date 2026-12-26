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
class SeurantajaksoSeuraavanJaksonTavoitteetMigrationIT {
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
        schema = "next_period_goals_" + UUID.randomUUID().toString().replace("-", "")
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE seurantajakso (id bigint PRIMARY KEY, seuraavan_jakson_tavoitteet text, lisahuomioita text)")
        jdbc.execute("CREATE TABLE seurantajakso_audit (id bigint PRIMARY KEY, seuraavan_jakson_tavoitteet text)")
    }

    @Test
    fun `3579 and 3581 preserve five bullets each and their list spacing`() {
        val sections = listOf("First", "Second", "Third", "Fourth", "Fifth")
        val bullets = sections.map { "\uF0A7\t" + it }
        val expectedBullets = sections.map { "◦ " + it }
        val firstOpening = listOf("Goals", "1.\tMilestone", "")
        val secondOpening = listOf("Plan", "o\tMilestone", "", "Details")
        migrateReviewedFixtures(
            mapOf(
                3579L to (firstOpening + bullets).joinToString("\n"),
                3581L to (secondOpening + bullets).joinToString("\n")
            )
        )

        val expectedFirst = listOf("Goals", "1. Milestone", "") + expectedBullets
        val expectedSecond = listOf("Plan", "o Milestone", "", "Details") + expectedBullets
        assertThat(seuraavanJaksonTavoitteet(3579)).isEqualTo(expectedFirst.joinToString("<br />", "<p>", "</p>"))
        assertThat(seuraavanJaksonTavoitteet(3581)).isEqualTo(expectedSecond.joinToString("<br />", "<p>", "</p>"))
    }

    @Test
    fun `4974 removes the trailing tab and 5768 keeps four spaces before the date`() {
        val first = listOf("Goals", "", "Plan", "Final item \t ")
        val second = listOf("Next steps", "Review\t\t1.1.2027", "Continue")
        migrateReviewedFixtures(mapOf(4974L to first.joinToString("\n"), 5768L to second.joinToString("\n")))

        assertThat(seuraavanJaksonTavoitteet(4974)).isEqualTo("<p>Goals<br /><br />Plan<br />Final item&nbsp;</p>")
        assertThat(seuraavanJaksonTavoitteet(5768)).isEqualTo("<p>Next steps<br />Review&nbsp;&nbsp;&nbsp; 1.1.2027<br />Continue</p>")
    }

    @Test
    fun `changeset applies once and preserves empty values and nonbreaking spaces`() {
        val original = "A\u00a0B & C\n- \tNext"
        val whitespace = " \t\r\n\u00a0"
        insert(1, original)
        insert(2, null)
        insert(3, "")
        insert(4, whitespace)
        jdbc.update("INSERT INTO seurantajakso_audit VALUES (?, ?)", 1, original)
        jdbc.update("UPDATE seurantajakso SET lisahuomioita = ? WHERE id = 1", "Other notes")

        migrate()
        migrate()

        assertThat(seuraavanJaksonTavoitteet(1)).isEqualTo("<p>A\u00a0B &amp; C<br />- Next</p>")
        assertThat(seuraavanJaksonTavoitteet(2)).isNull()
        assertThat(seuraavanJaksonTavoitteet(3)).isEmpty()
        assertThat(seuraavanJaksonTavoitteet(4)).isEqualTo(whitespace)
        assertThat(jdbc.queryForObject("SELECT seuraavan_jakson_tavoitteet FROM seurantajakso_audit", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT lisahuomioita FROM seurantajakso WHERE id = 1", String::class.java))
            .isEqualTo("Other notes")
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261216112600")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val fixtures = mapOf(
            1L to "Ready\nnote",
            3579L to "\uF0A7\tChanged",
            3581L to "\uF0A7\tChanged",
            4974L to "Changed\t",
            5768L to "Changed\t\tDate"
        )
        fixtures.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(mapOf("fallback:review_tabs" to 2, "fallback:review_unicode" to 2))
        assertThat(seuraavanJaksonTavoitteet(1)).isEqualTo(fixtures.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        fixtures.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(seuraavanJaksonTavoitteet(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(fixtures)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@SeurantajaksoSeuraavanJaksonTavoitteetMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261216112600_migrate_seurantajakso_seuraavan_jakson_tavoitteet_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun migrateReviewedFixtures(fixtures: Map<Long, String>) {
        val sql = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_seurantajakso_seuraavan_jakson_tavoitteet_to_html.sql")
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

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO seurantajakso (id, seuraavan_jakson_tavoitteet) VALUES (?, ?)", id, text)
    }

    private fun seuraavanJaksonTavoitteet(id: Long): String? =
        jdbc.queryForObject("SELECT seuraavan_jakson_tavoitteet FROM seurantajakso WHERE id = ?", String::class.java, id)
}
