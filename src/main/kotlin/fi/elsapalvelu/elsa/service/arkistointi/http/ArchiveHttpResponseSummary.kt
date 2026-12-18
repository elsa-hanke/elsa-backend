package fi.elsapalvelu.elsa.service.arkistointi.http

/**
 * Reduces an archive service error response to a short single line for operator alerts:
 * markup and control characters are removed, Finnish personal identity codes are masked
 * and the result is truncated.
 */
internal object ArchiveHttpResponseSummary {
    const val MAX_LENGTH = 300

    private val scriptOrStyle = Regex("""(?is)<(script|style)\b[^>]*>.*?</\1\s*>""")
    private val tag = Regex("(?s)<[^>]*>")
    private val unsafe = Regex("[\\p{Cntrl}\\p{Cf}<>`]")
    private val whitespace = Regex("\\s+")
    private val henkilotunnus = Regex("\\b[0-9]{6}[-+A-FU-Y][0-9]{3}[0-9A-Y]\\b", RegexOption.IGNORE_CASE)

    fun summarize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val text = raw.take(MAX_INPUT_LENGTH)
            .replace(scriptOrStyle, " ")
            .replace(tag, " ")
            .replace(unsafe, " ")
            .replace(henkilotunnus, "[hetu]")
            .replace(whitespace, " ")
            .trim()
        if (text.isEmpty()) return null
        return if (text.length <= MAX_LENGTH) text else text.take(MAX_LENGTH - 1).trimEnd() + "…"
    }

    private const val MAX_INPUT_LENGTH = 64 * 1024
}
