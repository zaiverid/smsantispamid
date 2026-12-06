package com.smsantispamid.masking

import android.webkit.URLUtil
import com.smsantispamid.model.UrlInfo
import java.net.URI

/**
 * Extracts HTTP/HTTPS, schemeless domains, Punycode (xn--), and raw IPv4 URLs from SMS text.
 * Rejects false positives such as currency numbers ("Rp 50.000") or version numbers ("1.0").
 */
object UrlExtractor {

    private val URL_REGEX = Regex(
        """(?i)\b((?:https?://)?(?:www\.)?(?:\d{1,3}(?:\.\d{1,3}){3}|[a-z0-9\-]+(?:\.[a-z0-9\-]+)+)(?::\d{1,5})?(?:/[^\s<>"{}|\\^`\[\]]*)?)"""
    )

    private val IPV4_REGEX = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

    private val SHORTENER_DOMAINS = setOf(
        "bit.ly", "tinyurl.com", "t.co", "goo.gl", "ow.ly", "is.gd",
        "buff.ly", "cutt.ly", "rb.gy", "s.id", "shorturl.at", "tiny.cc",
        "clck.ru", "vk.cc", "gg.gg", "wa.me"
    )

    fun extract(smsId: Long, body: String): List<UrlInfo> {
        val found = LinkedHashMap<String, UrlInfo>()
        URL_REGEX.findAll(body).forEach { match ->
            val candidate = match.groupValues[1].trimEnd('.', ',', ';', ')', ']', '!', '?')
            if (candidate.isBlank()) return@forEach

            val hostPart = candidate.substringAfter("://")
                .substringBefore('/')
                .substringBefore(':')
                .lowercase()
                .removePrefix("www.")

            val isValidIpv4 = isValidIpv4(hostPart)
            if (!isValidIpv4) {
                // Reject plain decimal numbers like 50.000 or 1.0
                if (hostPart.all { it.isDigit() || it == '.' }) return@forEach
                val tldCandidate = hostPart.substringAfterLast('.')
                if (tldCandidate.length < 2 || tldCandidate.all { it.isDigit() }) return@forEach
            }

            val normalizedUrl = if (URLUtil.isNetworkUrl(candidate)) {
                candidate
            } else {
                "https://$candidate"
            }

            val domain = extractDomain(normalizedUrl).lowercase().removePrefix("www.")
            if (domain.isNotBlank() && (domain.contains('.') || isValidIpv4(domain))) {
                found.putIfAbsent(
                    normalizedUrl,
                    UrlInfo(
                        smsId = smsId,
                        rawUrl = normalizedUrl,
                        domain = domain,
                        isShortener = isShortenerDomain(domain)
                    )
                )
            }
        }
        return found.values.toList()
    }

    fun extractDomain(url: String): String {
        return try {
            val withScheme = if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                url
            } else {
                "https://$url"
            }
            URI(withScheme).host ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    fun isShortenerDomain(domain: String): Boolean {
        val clean = domain.lowercase().removePrefix("www.")
        return SHORTENER_DOMAINS.any { clean == it || clean.endsWith(".$it") }
    }

    fun isValidIpv4(host: String): Boolean {
        val match = IPV4_REGEX.matchEntire(host.trim()) ?: return false
        return match.groupValues.drop(1).all { octet ->
            val num = octet.toIntOrNull() ?: return false
            num in 0..255
        }
    }
}
