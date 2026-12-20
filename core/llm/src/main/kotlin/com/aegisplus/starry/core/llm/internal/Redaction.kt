package com.aegisplus.starry.core.llm.internal

private val SECRET_HEADERS = setOf("authorization", "x-api-key", "x-goog-api-key", "api-key", "proxy-authorization")

/** Header map safe to log: secret header values are replaced by `***`. */
internal fun redactHeaders(headers: Map<String, String>): Map<String, String> =
    headers.mapValues { (name, value) -> if (name.lowercase() in SECRET_HEADERS) "***" else value }

/** Removes `key=` query values from a URL before logging. */
internal fun redactUrl(url: String): String = url.replace(Regex("([?&](?:key|api_key|apikey)=)[^&]*", RegexOption.IGNORE_CASE), "$1***")

/** Replaces any occurrence of [secret] in [text] (e.g. an API echoing the key back in an error). */
internal fun String.scrub(secret: String?): String =
    if (secret.isNullOrBlank() || secret.length < 4) this else replace(secret, "***")
