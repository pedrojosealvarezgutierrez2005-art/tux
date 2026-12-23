package com.tux.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Search and page reading with plain HTTP, so it works without a browser
 * engine and returns text the model can read.
 */
object WebTools {

    private const val UA =
        "Mozilla/5.0 (Linux; Android 11; Redmi) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0 Mobile Safari/537.36"

    suspend fun search(query: String): String = withContext(Dispatchers.IO) {
        try {
            val url = "https://html.duckduckgo.com/html/?q=" + URLEncoder.encode(query, "UTF-8")
            val html = fetch(url)
            val links = Regex(
                """<a[^>]+class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
                RegexOption.DOT_MATCHES_ALL,
            ).findAll(html).toList()
            val snippets = Regex(
                """<a[^>]+class="result__snippet"[^>]*>(.*?)</a>""",
                RegexOption.DOT_MATCHES_ALL,
            ).findAll(html).map { clean(it.groupValues[1]) }.toList()

            if (links.isEmpty()) return@withContext "No encontré resultados para: $query"

            buildString {
                links.take(6).forEachIndexed { index, match ->
                    append("${index + 1}. ${clean(match.groupValues[2])}\n")
                    append(decodeDuckDuckGoLink(match.groupValues[1])).append("\n")
                    snippets.getOrNull(index)?.takeIf { it.isNotBlank() }?.let { append(it).append("\n") }
                    append("\n")
                }
            }.take(3500)
        } catch (t: Throwable) {
            "Error de red al buscar: ${t.message}"
        }
    }

    suspend fun readPage(url: String): String = withContext(Dispatchers.IO) {
        try {
            val html = fetch(url)
            val text = clean(html)
            if (text.isBlank()) "La página no tiene texto legible." else text.take(6000)
        } catch (t: Throwable) {
            "No pude abrir $url: ${t.message}"
        }
    }

    private fun fetch(rawUrl: String): String {
        var current = rawUrl.trim()
        if (!current.startsWith("http")) current = "https://$current"
        var redirects = 0
        while (redirects < 4) {
            val connection = (URL(current).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept-Language", "es-ES,es;q=0.9,en;q=0.8")
                instanceFollowRedirects = false
            }
            val status = connection.responseCode
            if (status in 300..399) {
                val location = connection.getHeaderField("Location") ?: return ""
                current = if (location.startsWith("http")) location else URL(URL(current), location).toString()
                connection.disconnect()
                redirects++
                continue
            }
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            connection.disconnect()
            return body
        }
        return ""
    }

    private fun decodeDuckDuckGoLink(link: String): String {
        val marker = "uddg="
        if (!link.contains(marker)) return link
        val encoded = link.substringAfter(marker).substringBefore("&")
        return runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(link)
    }

    private fun clean(html: String): String {
        var text = html
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("(?is)<noscript.*?</noscript>"), " ")
            .replace(Regex("(?is)<head.*?</head>"), " ")
            .replace(Regex("(?is)<svg.*?</svg>"), " ")
            .replace(Regex("(?s)<[^>]+>"), " ")
        val entities = mapOf(
            "&nbsp;" to " ", "&amp;" to "&", "&quot;" to "\"", "&#39;" to "'", "&apos;" to "'",
            "&lt;" to "<", "&gt;" to ">", "&mdash;" to "—", "&ndash;" to "–", "&hellip;" to "…",
        )
        entities.forEach { (key, value) -> text = text.replace(key, value) }
        text = text.replace(Regex("&#\\d+;")) { match ->
            match.value.drop(2).dropLast(1).toIntOrNull()?.toChar()?.toString() ?: ""
        }
        return text.replace(Regex("[ \\t\\x0B\\f\\r]+"), " ")
            .replace(Regex("\\n\\s*\\n+"), "\n\n")
            .trim()
    }
}
