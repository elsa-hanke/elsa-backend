package fi.elsapalvelu.elsa.config.richtext

import org.springframework.core.io.ClassPathResource
import org.springframework.jdbc.core.ConnectionCallback
import org.springframework.jdbc.core.JdbcTemplate

object RichTextMigrationTestSupport {
    private const val SUPPORT_SQL = "config/liquibase/sql/rich_text_migration_support.sql"

    fun read(path: String): String = ClassPathResource(path).inputStream.bufferedReader().use { it.readText() }

    // The field scripts call session-scoped helper functions, so they must run in the same execute call.
    fun sqlWithSupport(path: String): String = read(SUPPORT_SQL) + "\n" + read(path)

    fun fallbackHtml(jdbc: JdbcTemplate, text: String): String = requireNotNull(
        jdbc.execute(ConnectionCallback { connection ->
            connection.createStatement().use { it.execute(read(SUPPORT_SQL)) }
            connection.prepareStatement("SELECT pg_temp.rich_text_plain_to_html(?)").use { statement ->
                statement.setString(1, text)
                statement.executeQuery().use { result -> result.next(); result.getString(1) }
            }
        })
    )

    fun fallbackStatusCounts(jdbc: JdbcTemplate): Map<String, Int> =
        jdbc.queryForList(
            "SELECT status, count(*)::int AS entries FROM rich_text_migration_backup " +
                "WHERE status LIKE 'fallback:%' GROUP BY status"
        ).associate { it["status"] as String to it["entries"] as Int }

    fun backupOriginals(jdbc: JdbcTemplate): Map<Long, String?> =
        jdbc.queryForList("SELECT row_id, original_value FROM rich_text_migration_backup")
            .associate { (it["row_id"] as Number).toLong() to it["original_value"] as String? }
}
