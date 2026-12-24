package com.luna.android.extractor

import com.luna.android.R

enum class ExtractFailure { NETWORK, RATE_LIMITED, LOGIN_REQUIRED }

data class ExtractResult(val media: List<ExtractedMedia>, val failure: ExtractFailure? = null)

/** [statuses] holds one entry per request: the HTTP status, or null when there was no response. */
internal fun classifyFailure(statuses: List<Int?>): ExtractFailure? = when {
    429 in statuses -> ExtractFailure.RATE_LIMITED
    statuses.isEmpty() -> null
    statuses.all { it == null } -> ExtractFailure.NETWORK
    statuses.any { it == 401 || it == 403 } && statuses.none { it in 200..299 } -> ExtractFailure.LOGIN_REQUIRED
    else -> null
}

fun ExtractFailure?.messageRes(): Int = when (this) {
    ExtractFailure.NETWORK -> R.string.info_fetch_offline
    ExtractFailure.RATE_LIMITED -> R.string.info_fetch_rate_limited
    ExtractFailure.LOGIN_REQUIRED -> R.string.info_fetch_login
    null -> R.string.info_fetch_failed
}
