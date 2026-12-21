package fi.elsapalvelu.elsa.config.richtext

import fi.elsapalvelu.elsa.service.PdfHtmlText
import fi.elsapalvelu.elsa.service.PdfTextSanitizer
import fi.elsapalvelu.elsa.service.PdfTextValidator
import fi.elsapalvelu.elsa.service.RichTextHtmlSanitizer
import java.io.File
import java.util.Properties
import java.util.UUID
import liquibase.integration.spring.SpringLiquibase
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.core.io.ClassPathResource
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.testcontainers.postgresql.PostgreSQLContainer

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RichTextMigrationSupportIT {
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
        schema = "rich_text_support_" + UUID.randomUUID().toString().replace("-", "")
        dataSource = DriverManagerDataSource(database.jdbcUrl, database.username, database.password)
        jdbc = JdbcTemplate(dataSource)
        jdbc.execute("CREATE SCHEMA $schema")
        dataSource.connectionProperties = Properties().apply { setProperty("currentSchema", schema) }
        jdbc.execute("CREATE TABLE seurantajakso (id bigint PRIMARY KEY, lisahuomioita text, oma_arviointi text)")
        jdbc.execute("CREATE TABLE seurantajakso_audit (id bigint PRIMARY KEY, lisahuomioita text)")
    }

    @Test
    fun `generic conversion keeps the text as the old application showed it`() {
        assertThat(fallback("Line 1\r\nLine 2\rLine 3\u2028Line 4")).isEqualTo("<p>Line 1<br />Line 2<br />Line 3<br />Line 4</p>")
        assertThat(fallback("<b>A & B</b> > C")).isEqualTo("<p>&lt;b&gt;A &amp; B&lt;/b&gt; &gt; C</p>")
        assertThat(fallback("A\tB")).isEqualTo("<p>A&nbsp;&nbsp;&nbsp; B</p>")
        assertThat(fallback("  lead  mid  ")).isEqualTo("<p>&nbsp;&nbsp;lead&nbsp; mid&nbsp;&nbsp;</p>")
        val textWithBlankLines = listOf("", "middle", "", "end", "").joinToString("\n")
        assertThat(fallback(textWithBlankLines)).isEqualTo("<p>&nbsp;<br />middle<br /><br />end<br />&nbsp;</p>")
        assertThat(fallback("Be\u0002fore\u0085after\u000Bend")).isEqualTo("<p>Be\u0002fore<br />after\u000Bend</p>")
        assertThat(fallback("Kiitos 🙂 \uF0B7")).isEqualTo("<p>Kiitos 🙂 \uF0B7</p>")
        assertThat(fallback("")).isEmpty()
    }

    @Test
    fun `generic conversion does not make the PDF validation stricter than for the plain text`() {
        val validator = PdfTextValidator(
            ClassPathResource("fonts/LiberationSerif-Bold.ttf"),
            ClassPathResource("fonts/LiberationSerif-Regular.ttf"),
            ClassPathResource("fonts/NotoSans-Italic.ttf"),
            ClassPathResource("fonts/NotoSans-Regular.ttf")
        )
        fun unsupported(text: String?) =
            validator.findUnsupportedCharacters(text?.let(PdfTextSanitizer::sanitize)).map { it.codePoint }
        // The rich-text read path: sanitized on read, then decoded to the text the PDF validator checks.
        fun unsupportedAfterMigration(text: String) =
            unsupported(PdfHtmlText.text(RichTextHtmlSanitizer.sanitize(fallback(text))))

        listOf(
            "A\tB < C & D\r\n" + listOf("  sisennys  ", "", "loppu ").joinToString("\n"),
            listOf("\uF0B7\tLuettelo", "\uF0A7\tAlakohta").joinToString("\n"),
            "Rivi\u2028toinen"
        ).forEach { text ->
            assertThat(unsupported(text)).isEmpty()
            assertThat(unsupportedAfterMigration(text)).describedAs(text).isEmpty()
        }

        // Characters that already blocked the PDF keep blocking it with the same message.
        assertThat(unsupportedAfterMigration("Kiitos 🙂\nRivi")).isEqualTo(unsupported("Kiitos 🙂\nRivi")).isNotEmpty()

        // Control characters stay in the stored value; the existing read sanitizer drops them.
        val control = "tieto\u0002osaamisen\u000Bjatkuu"
        assertThat(unsupported(control)).isNotEmpty()
        assertThat(unsupportedAfterMigration(control)).isEmpty()

        // Next Line already blocked the PDF; the conversion turns it into a line break.
        assertThat(unsupported("Rivi\u0085toinen")).isNotEmpty()
        assertThat(unsupportedAfterMigration("Rivi\u0085toinen")).isEmpty()
    }

    @Test
    fun `backup keeps the original and the converted value of every updated row`() {
        insert(1, "Ready\nnote")
        insert(2, "Changed 😉")
        insert(3, null)

        jdbc.execute(RichTextMigrationTestSupport.sqlWithSupport(SCRIPT))

        assertThat(jdbc.queryForList(
            "SELECT table_name, column_name, row_id, status, original_value, migrated_value " +
                "FROM rich_text_migration_backup ORDER BY row_id"
        )).containsExactly(
            mapOf(
                "table_name" to "seurantajakso", "column_name" to "lisahuomioita", "row_id" to 1L,
                "status" to "ready", "original_value" to "Ready\nnote", "migrated_value" to "<p>Ready<br />note</p>"
            ),
            mapOf(
                "table_name" to "seurantajakso", "column_name" to "lisahuomioita", "row_id" to 2L,
                "status" to "fallback:review_unicode", "original_value" to "Changed 😉",
                "migrated_value" to "<p>Changed 😉</p>"
            )
        )
        assertThat(lisahuomioita(3)).isNull()
    }

    @Test
    fun `fields converted by an earlier per-field changeset are not converted again`() {
        jdbc.execute("CREATE TABLE databasechangelog (id varchar(255), author varchar(255), filename varchar(255))")
        jdbc.update(
            "INSERT INTO databasechangelog VALUES (?, 'elsa', ?)",
            "20261216105000",
            "config/liquibase/changelog/20261216105000_migrate_seurantajakso_lisahuomioita_to_html.xml"
        )
        insert(1, "<p>Already converted</p>")

        jdbc.execute(RichTextMigrationTestSupport.sqlWithSupport(SCRIPT))

        assertThat(lisahuomioita(1)).isEqualTo("<p>Already converted</p>")
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rich_text_migration_backup", Long::class.java)).isZero()
    }

    @Test
    fun `a changeset with the same id from another changelog does not skip the field`() {
        jdbc.execute("CREATE TABLE databasechangelog (id varchar(255), author varchar(255), filename varchar(255))")
        jdbc.update(
            "INSERT INTO databasechangelog VALUES (?, 'elsa', ?)",
            "20261216105000",
            "config/liquibase/rich-text/20261216105000_migrate_seurantajakso_lisahuomioita_to_html.xml"
        )
        insert(1, "Plain <text>")

        jdbc.execute(RichTextMigrationTestSupport.sqlWithSupport(SCRIPT))

        assertThat(lisahuomioita(1)).isEqualTo("<p>Plain &lt;text&gt;</p>")
    }

    @Test
    fun `restore returns the plain text and lets a later deployment convert it again`() {
        createMigratedColumns()
        val rows = mapOf(1L to "Ready\nnote", 2L to "Changed 😉", 3L to null, 4L to "  ")
        rows.forEach { (id, value) -> insert(id, value) }
        val literalMarkup = "<p>Example</p>"
        jdbc.update("INSERT INTO paivakirjamerkinta (id, reflektio) VALUES (6212, ?)", literalMarkup)
        val migration = SpringLiquibase().apply {
            dataSource = this@RichTextMigrationSupportIT.dataSource
            changeLog = "classpath:/config/liquibase/changelog/20261218090000_migrate_rich_text_fields_to_html.xml"
            defaultSchema = schema
        }
        migration.afterPropertiesSet()
        assertThat(lisahuomioita(1)).isEqualTo("<p>Ready<br />note</p>")
        val reflectionSql = "SELECT reflektio FROM paivakirjamerkinta WHERE id = 6212"
        assertThat(jdbc.queryForObject(reflectionSql, String::class.java))
            .isEqualTo("<p>&lt;p&gt;Example&lt;/p&gt;</p>")

        jdbc.execute(restoreSql())

        rows.forEach { (id, value) -> assertThat(lisahuomioita(id)).isEqualTo(value) }
        assertThat(jdbc.queryForObject(reflectionSql, String::class.java)).isEqualTo(literalMarkup)
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isZero()
        assertThat(jdbc.queryForObject("SELECT to_regclass('rich_text_migration_backup')::text", String::class.java)).isNull()

        migration.afterPropertiesSet()

        assertThat(jdbc.queryForObject(reflectionSql, String::class.java))
            .isEqualTo("<p>&lt;p&gt;Example&lt;/p&gt;</p>")
    }

    @Test
    fun `restore changes nothing when values were written after the migration`() {
        createMigratedColumns()
        insert(1, "Ready\nnote")
        insert(2, null)
        insert(3, "Unchanged")
        migrateWithChangelogRow()
        jdbc.update("UPDATE seurantajakso SET lisahuomioita = '<p>Edited</p>' WHERE id = 1")
        jdbc.update("UPDATE seurantajakso SET lisahuomioita = '<p>Filled later</p>' WHERE id = 2")
        jdbc.update("INSERT INTO seurantajakso (id, lisahuomioita) VALUES (4, '<p>Created later</p>')")
        jdbc.update("INSERT INTO paivakirjamerkinta (id, reflektio) VALUES (5, '<p>Created later</p>')")

        assertThatThrownBy { jdbc.execute(restoreSql()) }.hasMessageContainingAll(
            "paivakirjamerkinta.reflektio=1 (first id 5)", "seurantajakso.lisahuomioita=3 (first id 1)"
        )

        assertThat(lisahuomioita(1)).isEqualTo("<p>Edited</p>")
        assertThat(lisahuomioita(3)).isEqualTo("<p>Unchanged</p>")
        assertThat(jdbc.queryForObject("SELECT count(*) FROM databasechangelog", Long::class.java)).isOne()
        assertThat(jdbc.queryForObject("SELECT count(*) FROM rich_text_migration_backup", Long::class.java)).isEqualTo(2)
    }

    private fun createMigratedColumns() {
        MIGRATED_COLUMNS.forEach { (table, column) ->
            jdbc.execute("CREATE TABLE IF NOT EXISTS $table (id bigint PRIMARY KEY)")
            jdbc.execute("ALTER TABLE $table ADD COLUMN IF NOT EXISTS $column text")
        }
    }

    private fun migrateWithChangelogRow() {
        jdbc.execute(RichTextMigrationTestSupport.sqlWithSupport(SCRIPT))
        jdbc.execute("CREATE TABLE databasechangelog (id varchar(255), author varchar(255), filename varchar(255))")
        jdbc.update(
            "INSERT INTO databasechangelog VALUES ('20261218090000', 'elsa', ?)",
            "config/liquibase/changelog/20261218090000_migrate_rich_text_fields_to_html.xml"
        )
    }

    // The runbook is run with psql; JDBC does not understand its meta-commands.
    private fun restoreSql() = File("ops/rich-text/restore-plain-text.sql").readLines()
        .filterNot { it.startsWith("\\") }.joinToString("\n")

    private fun fallback(text: String) = RichTextMigrationTestSupport.fallbackHtml(jdbc, text)

    private fun insert(id: Long, text: String?) {
        jdbc.update("INSERT INTO seurantajakso (id, lisahuomioita) VALUES (?, ?)", id, text)
    }

    private fun lisahuomioita(id: Long): String? =
        jdbc.queryForObject("SELECT lisahuomioita FROM seurantajakso WHERE id=?", String::class.java, id)

    private companion object {
        const val SCRIPT = "config/liquibase/sql/migrate_seurantajakso_lisahuomioita_to_html.sql"
        val MIGRATED_COLUMNS = listOf(
            "koejakson_aloituskeskustelu" to "koejakson_osaamistavoitteet",
            "koejakson_valiarviointi" to "kehittamistoimenpiteet",
            "koejakson_valiarviointi" to "vahvuudet",
            "koulutusjakso" to "muut_osaamistavoitteet",
            "koulutussuunnitelma" to "elamankentta",
            "koulutussuunnitelma" to "motivaatiokirje",
            "koulutussuunnitelma" to "opiskelu_ja_tyohistoria",
            "koulutussuunnitelma" to "osaamisen_kartuttaminen",
            "koulutussuunnitelma" to "tulevaisuuden_visiointi",
            "koulutussuunnitelma" to "vahvuudet",
            "paivakirjamerkinta" to "reflektio",
            "seurantajakso" to "erikoisalan_tyoskentelyvalmiudet",
            "seurantajakso" to "jatkotoimet_ja_raportointi",
            "seurantajakso" to "kouluttajan_arvio",
            "seurantajakso" to "lisahuomioita",
            "seurantajakso" to "oma_arviointi",
            "seurantajakso" to "seuraavan_jakson_tavoitteet",
            "suoritemerkinta" to "lisatiedot",
            "suoritusarviointi" to "sanallinen_arviointi",
            "suoritusarviointi" to "sanallinen_itsearviointi",
            "valmistumispyynto" to "selvitys_vanhentuneista_suorituksista"
        )
    }
}
