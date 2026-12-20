package fi.elsapalvelu.elsa.config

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
class SeurantajaksoLisahuomioitaMigrationIT {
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
        schema = "follow_up_additional_notes_" + UUID.randomUUID().toString().replace("-", "")
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE seurantajakso (id bigint PRIMARY KEY, lisahuomioita text, oma_arviointi text)")
        jdbc.execute("CREATE TABLE seurantajakso_audit (id bigint PRIMARY KEY, lisahuomioita text)")
    }

    @Test
    fun `converts the four reviewed notes and preserves punctuation and line breaks`() {
        val lines2690 = listOf("1.\tFirst", "", "3.\tThird", "4.\tFourth", "Palaute 😊")
        val lines3160 = List(28) { "Text" }
        migrateReviewedFixtures(
            mapOf(
                1146L to "Kiitos😉",
                1436L to listOf("Heading: 1.\tFirst", "2.\tSecond", "").joinToString("\n"),
                2690L to lines2690.joinToString("\n"),
                3160L to (lines3160 + "Jatketaanko 😊? ").joinToString("\n")
            )
        )

        assertThat(additionalNotes(1146)).isEqualTo("<p>Kiitos;)</p>")
        assertThat(additionalNotes(1436)).isEqualTo("<p>Heading: 1. First<br />2. Second<br />&nbsp;</p>")
        assertThat(additionalNotes(2690)).isEqualTo("<p>1. First<br /><br />3. Third<br />4. Fourth<br />Palaute :)</p>")
        assertThat(additionalNotes(3160)).isEqualTo(
            (lines3160 + "Jatketaanko :)?&nbsp;").joinToString("<br />", "<p>", "</p>")
        )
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
        jdbc.update("UPDATE seurantajakso SET oma_arviointi = ? WHERE id = 1", "Other notes")

        migrate()
        migrate()

        assertThat(additionalNotes(1)).isEqualTo("<p>A\u00a0B &amp; C<br />- Next</p>")
        assertThat(additionalNotes(2)).isNull()
        assertThat(additionalNotes(3)).isEmpty()
        assertThat(additionalNotes(4)).isEqualTo(whitespace)
        assertThat(jdbc.queryForObject("SELECT lisahuomioita FROM seurantajakso_audit", String::class.java))
            .isEqualTo(original)
        assertThat(jdbc.queryForObject("SELECT oma_arviointi FROM seurantajakso WHERE id = 1", String::class.java))
            .isEqualTo("Other notes")
        assertThat(jdbc.queryForObject("SELECT id FROM databasechangelog", String::class.java)).isEqualTo("20261216105000")
    }

    @Test
    fun `rows outside the reviewed rules get the generic conversion and a backup`() {
        val fixtures = mapOf(
            1L to "Ready\nnote",
            1146L to "Changed 😉",
            1436L to "Changed.\tFirst",
            2690L to "Changed 😊",
            3160L to "Changed 😊?"
        )
        fixtures.forEach { (id, value) -> insert(id, value) }

        migrate()

        assertThat(RichTextMigrationTestSupport.fallbackStatusCounts(jdbc)).isEqualTo(mapOf("fallback:review_tabs" to 1, "fallback:review_unicode" to 3))
        assertThat(additionalNotes(1)).isEqualTo(fixtures.getValue(1L).split("\n").joinToString("<br />", "<p>", "</p>"))
        fixtures.filterKeys { it != 1L }.forEach { (id, value) ->
            assertThat(additionalNotes(id)).isEqualTo(RichTextMigrationTestSupport.fallbackHtml(jdbc, value))
        }
        assertThat(RichTextMigrationTestSupport.backupOriginals(jdbc)).isEqualTo(fixtures)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
    }

    private fun migrate() = SpringLiquibase().apply {
        dataSource = this@SeurantajaksoLisahuomioitaMigrationIT.dataSource
        changeLog = "classpath:/config/liquibase/rich-text/20261216105000_migrate_seurantajakso_lisahuomioita_to_html.xml"
        defaultSchema = schema
    }.afterPropertiesSet()

    private fun migrateReviewedFixtures(fixtures: Map<Long, String>) {
        val sql = RichTextMigrationTestSupport.sqlWithSupport("config/liquibase/sql/migrate_seurantajakso_lisahuomioita_to_html.sql")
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
        jdbc.update("INSERT INTO seurantajakso (id, lisahuomioita) VALUES (?, ?)", id, text)
    }

    private fun additionalNotes(id: Long): String? =
        jdbc.queryForObject("SELECT lisahuomioita FROM seurantajakso WHERE id = ?", String::class.java, id)
}
