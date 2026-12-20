package com.aegisplus.starry.core.llm

import java.net.URI

/** How an API base URL will be reached, for warnings in the connection editor. */
enum class UrlSecurity {
    /** https:// */
    Encrypted,

    /** http:// to this device or a private LAN address: allowed, but unencrypted. */
    CleartextLocal,

    /** http:// to a public host: blocked by the app's network security config. */
    CleartextPublic,

    /** Not an http(s) URL. */
    Invalid,

    ;

    companion object {
        /**
         * Classifies [url]. Local = `localhost`, `*.local`, `*.lan`, `*.home.arpa`, `10/8`, `172.16/12`,
         * `192.168/16`, `127/8`, `100.64/10` (Tailscale/CGNAT), `169.254/16` and IPv6 loopback/ULA/link-local.
         * Must match `app/src/main/res/xml/network_security_config.xml` as closely as the format allows.
         */
        fun of(url: String): UrlSecurity {
            val trimmed = url.trim()
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return Invalid
            val host = uri.host?.trim('[', ']')?.lowercase()
            return when (uri.scheme?.lowercase()) {
                "https" -> if (host.isNullOrEmpty()) Invalid else Encrypted
                "http" -> when {
                    host.isNullOrEmpty() -> Invalid
                    isLocalHost(host) -> CleartextLocal
                    else -> CleartextPublic
                }
                else -> Invalid
            }
        }

        fun isLocalHost(host: String): Boolean {
            val h = host.lowercase().trim('[', ']')
            if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".lan") ||
                h.endsWith(".home.arpa") || h.endsWith(".internal")
            ) {
                return true
            }
            val v4 = h.split('.').takeIf { it.size == 4 }?.map { it.toIntOrNull() ?: return false }
            if (v4 != null) {
                if (v4.any { it !in 0..255 }) return false
                val (a, b) = v4
                return a == 10 || a == 127 || (a == 172 && b in 16..31) || (a == 192 && b == 168) ||
                    (a == 100 && b in 64..127) || (a == 169 && b == 254)
            }
            if (h.contains(':')) {
                return h == "::1" || h.startsWith("fc") || h.startsWith("fd") || h.startsWith("fe80")
            }
            return false
        }
    }
}
