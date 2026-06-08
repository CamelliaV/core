package com.maxrave.domain.extension

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

fun String?.hasExpiredPlaybackUrl(referenceTime: LocalDateTime = now()): Boolean {
    if (this == null) return false
    val expireSeconds = parseQueryParameter("expire")?.toLongOrNull() ?: return false
    val referenceSeconds = referenceTime.toInstant(TimeZone.currentSystemDefault()).epochSeconds
    return expireSeconds <= referenceSeconds
}

private fun String.parseQueryParameter(name: String): String? {
    val query = substringAfter('?', missingDelimiterValue = "")
    if (query.isEmpty()) return null
    return query
        .substringBefore('#')
        .split('&')
        .firstNotNullOfOrNull { part ->
            val key = part.substringBefore('=')
            if (key == name) part.substringAfter('=', missingDelimiterValue = "") else null
        }
}
