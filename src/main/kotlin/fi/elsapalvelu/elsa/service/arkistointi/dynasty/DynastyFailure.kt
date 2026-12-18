package fi.elsapalvelu.elsa.service.arkistointi.dynasty

/** Local Dynasty policies; persisted codes stay stable even when categories have different retry rules. */
internal enum class DynastyFailureCategory(
    val code: String,
    val retryable: Boolean,
    val definitelyNotProcessed: Boolean
) {
    CONFIGURATION_INVALID("DYNASTY_CONFIGURATION_INVALID", retryable = false, definitelyNotProcessed = false),
    REGULATION_UNCONFIGURED("DYNASTY_REGULATION_UNCONFIGURED", retryable = false, definitelyNotProcessed = false),
    AUTH_FAILED("DYNASTY_AUTH_FAILED", retryable = false, definitelyNotProcessed = true),
    AUTH_TEMPORARILY_REJECTED("DYNASTY_AUTH_FAILED", retryable = true, definitelyNotProcessed = true),
    AUTH_UNAVAILABLE("DYNASTY_AUTH_UNAVAILABLE", retryable = true, definitelyNotProcessed = true),
    CONNECTION_FAILED("DYNASTY_UNAVAILABLE", retryable = true, definitelyNotProcessed = true),
    TLS_FAILED("DYNASTY_UNAVAILABLE", retryable = false, definitelyNotProcessed = true),
    HTTP_REJECTED("DYNASTY_HTTP_REJECTED", retryable = false, definitelyNotProcessed = true),
    DELIVERY_UNCONFIRMED("DYNASTY_DELIVERY_UNCONFIRMED", retryable = false, definitelyNotProcessed = false),
    TOS_UNAVAILABLE("DYNASTY_TOS_UNAVAILABLE", retryable = true, definitelyNotProcessed = true),
    TOS_INVALID("DYNASTY_TOS_INVALID", retryable = false, definitelyNotProcessed = true),
    RESPONSE_INVALID("DYNASTY_RESPONSE_INVALID", retryable = false, definitelyNotProcessed = false),
    STEP_IN_PROGRESS("DYNASTY_STEP_IN_PROGRESS", retryable = true, definitelyNotProcessed = false)
}

internal enum class DynastyDiagnosticReason {
    INVALID_JSON,
    INVALID_ACCESS_TOKEN,
    INVALID_EXPIRY,
    RESPONSE_TOO_LARGE,
    INVALID_PHASE_ID,
    PHASE_ID_MISMATCH,
    CASE_CLASS_MISMATCH,
    INVALID_TITLE_LIST,
    DUPLICATE_TITLE,
    TITLE_NOT_FOUND,
}

/**
 * No original exception or request data. A failed HTTP status and a sanitized, truncated summary of
 * the error response are kept for operator alerts, but never included in the exception message.
 */
internal class DynastyFailure(
    val category: DynastyFailureCategory,
    val diagnosticReason: DynastyDiagnosticReason? = null,
    val httpStatus: Int? = null,
    val responseSummary: String? = null
) : RuntimeException("Dynasty request failed [${category.code}]") {
    fun withHttpResponse(status: Int, summary: String?): DynastyFailure =
        if (httpStatus != null) this else DynastyFailure(category, diagnosticReason, status, summary)
}
