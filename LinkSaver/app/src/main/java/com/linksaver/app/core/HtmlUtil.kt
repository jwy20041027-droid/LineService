package com.linksaver.app.core

import java.net.URL
import java.net.URLDecoder

/**
 * Small HTML/JS helpers shared by the parsers.
 *
 * The reference projects use Python libraries (BeautifulSoup, json, yt-dlp) that are not
 * available inside an Android app. Because the three pages expose either plain HTML attributes
 * or server-rendered JSON, a focused set of string utilities is enough and stays testable on the JVM.
 */
internal object HtmlUtil {
    private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z][a-zA-Z0-9]+);")

    private val NAMED_ENTITIES = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to "\u00A0",
        "ensp" to "\u2002",
        "emsp" to "\u2003",
        "hellip" to "\u2026",
        "mdash" to "\u2014",
        "ndash" to "\u2013",
        "ldquo" to "\u201C",
        "rdquo" to "\u201D",
        "lsquo" to "\u2018",
        "rsquo" to "\u2019",
        "middot" to "\u00B7",
        "copy" to "\u00A9",
        "reg" to "\u00AE",
        "trade" to "\u2122",
        "times" to "\u00D7",
        "divide" to "\u00F7",
        "deg" to "\u00B0",
        "laquo" to "\u00AB",
        "raquo" to "\u00BB",
        "bull" to "\u2022"
    )

    fun decodeEntities(input: String): String {
        if ('&' !in input) return input
        return ENTITY.replace(input) { match ->
            val body = match.groupValues[1]
            val codePoint = when {
                body.startsWith("#x", ignoreCase = true) -> body.substring(2).toIntOrNull(16)
                body.startsWith("#") -> body.substring(1).toIntOrNull()
                else -> null
            }
            if (codePoint != null) {
                if (codePoint in 1..0x10FFFF) String(Character.toChars(codePoint)) else match.value
            } else {
                NAMED_ENTITIES[body.lowercase()] ?: match.value
            }
        }
    }

    fun stripTags(input: String): String {
        val withoutTags = input.replace(Regex("""<[^>]*>"""), " ")
        return decodeEntities(withoutTags).replace(Regex("""\s+"""), " ").trim()
    }

    /** Reads an HTML attribute value (double-quoted, single-quoted or unquoted). */
    fun attr(tag: String, name: String): String? {
        val pattern = Regex(
            """(?:^|[\s<])${Regex.escape(name)}\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))""",
            RegexOption.IGNORE_CASE
        )
        val match = pattern.find(tag) ?: return null
        val raw = when {
            match.groups[1] != null -> match.groupValues[1]
            match.groups[2] != null -> match.groupValues[2]
            else -> match.groupValues[3]
        }
        return decodeEntities(raw)
    }

    fun metaContent(html: String, key: String): String? {
        val tagRegex = Regex("""<meta\b[^>]*>""", RegexOption.IGNORE_CASE)
        for (match in tagRegex.findAll(html)) {
            val tag = match.value
            val name = attr(tag, "property") ?: attr(tag, "name") ?: attr(tag, "itemprop") ?: continue
            if (name.equals(key, ignoreCase = true)) {
                val content = attr(tag, "content")
                if (!content.isNullOrBlank()) return content.trim()
            }
        }
        return null
    }

    /** Decodes JavaScript string escapes such as \x26, \u0026, \/ and \" inside a document. */
    fun decodeJsEscapes(input: String): String {
        if ('\\' !in input) return input
        val out = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c != '\\' || i + 1 >= input.length) {
                out.append(c)
                i++
                continue
            }
            val n = input[i + 1]
            when (n) {
                'x' -> {
                    val hex = input.substring(i + 2, minOf(i + 4, input.length))
                    val code = if (hex.length == 2 && hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
                        hex.toInt(16)
                    } else {
                        null
                    }
                    if (code != null) {
                        out.append(code.toChar())
                        i += 4
                    } else {
                        out.append('x')
                        i += 2
                    }
                }
                'u' -> {
                    val hex = input.substring(i + 2, minOf(i + 6, input.length))
                    val code = if (hex.length == 4 && hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
                        hex.toInt(16)
                    } else {
                        null
                    }
                    if (code != null) {
                        out.append(code.toChar())
                        i += 6
                    } else {
                        out.append('u')
                        i += 2
                    }
                }
                'n' -> {
                    out.append('\n')
                    i += 2
                }
                'r' -> {
                    out.append('\r')
                    i += 2
                }
                't' -> {
                    out.append('\t')
                    i += 2
                }
                'b' -> {
                    out.append('\b')
                    i += 2
                }
                'f' -> {
                    out.append('\u000C')
                    i += 2
                }
                else -> {
                    // \/, \", \', \\ and unknown escapes: keep the escaped character itself.
                    out.append(n)
                    i += 2
                }
            }
        }
        return out.toString()
    }

    /**
     * Trims, unescapes and normalizes a URL to HTTPS. Only http/https URLs are accepted.
     * The WeChat pages contain escaped URLs (\/, \x26amp;), XHS returns http CDN links and
     * the app forbids cleartext traffic, so every URL goes through this helper.
     */
    fun normalizeUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var value = raw.trim()
        if (value.startsWith("data:", ignoreCase = true) || value.startsWith("javascript:", ignoreCase = true)) {
            return null
        }
        value = decodeJsEscapes(value)
        value = decodeEntities(value)
        while (value.contains("\\/")) value = value.replace("\\/", "/")
        if (value.startsWith("//")) value = "https:$value"
        if (value.startsWith("http://", ignoreCase = true)) value = "https://" + value.substring(7)
        if (!value.startsWith("https://", ignoreCase = true)) return null
        value = value.trim().trimEnd(',', ';', '，', '。', '；')
        if (value.length < 10 || value.length > 8192) return null
        if (value.any { it.isWhitespace() || it == '"' || it == '\'' || it == '<' || it == '>' }) return null
        return value
    }

    fun decodePercent(raw: String): String {
        return try {
            URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
        } catch (_: Exception) {
            raw
        }
    }

    /** Returns the host part of an absolute URL in lower case, or null for malformed input. */
    fun hostOf(url: String): String? {
        return try {
            URL(url).host?.lowercase()?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun hostMatches(host: String?, domain: String): Boolean {
        if (host == null) return false
        val h = host.lowercase()
        val d = domain.lowercase()
        return h == d || h.endsWith(".$d")
    }

    /**
     * Extracts a balanced {...} blob that follows [marker] in a script, skipping braces that
     * appear inside quoted strings. This is how the app reads `window.__INITIAL_STATE__` and
     * `window._ROUTER_DATA` without a JavaScript engine.
     */
    fun extractBalancedJson(html: String, marker: String): String? {
        val markerIndex = html.indexOf(marker)
        if (markerIndex < 0) return null
        val start = html.indexOf('{', markerIndex + marker.length)
        if (start < 0) return null
        val between = html.substring(markerIndex + marker.length, start)
        // Guard against matching an unrelated object far away from the assignment.
        if (between.length > 200 || between.any { it == ';' || it == '}' }) return null

        var depth = 0
        var inString = false
        var quote = '"'
        var escaped = false
        for (i in start until html.length) {
            val c = html[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == quote) {
                    inString = false
                }
                continue
            }
            when (c) {
                '"', '\'' -> {
                    inString = true
                    quote = c
                }
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return html.substring(start, i + 1)
                }
            }
        }
        return null
    }

    /**
     * Converts JavaScript object literals into JSON. Both SSR blobs are JSON apart from bare
     * `undefined`/`NaN` values (XHS emits `undefined` for missing fields). Only tokens outside
     * string literals are replaced so titles/descriptions stay intact.
     */
    fun jsToJson(raw: String): String {
        val out = StringBuilder(raw.length + 16)
        var i = 0
        var quote: Char? = null
        while (i < raw.length) {
            val c = raw[i]
            if (quote != null) {
                out.append(c)
                if (c == '\\' && i + 1 < raw.length) {
                    out.append(raw[i + 1])
                    i += 2
                    continue
                }
                if (c == quote) quote = null
                i++
                continue
            }
            if (c == '"' || c == '\'') {
                quote = c
                out.append(c)
                i++
                continue
            }
            if (matchesToken(raw, i, "undefined") || matchesToken(raw, i, "NaN")) {
                val tokenLength = if (raw.startsWith("undefined", i)) 9 else 3
                out.append("null")
                i += tokenLength
                continue
            }
            if (matchesToken(raw, i, "Infinity")) {
                out.append("null")
                i += 8
                continue
            }
            out.append(c)
            i++
        }
        return out.toString()
    }

    private fun matchesToken(text: String, index: Int, token: String): Boolean {
        if (!text.startsWith(token, index)) return false
        val beforeOk = index == 0 || !isIdentifierPart(text[index - 1])
        val afterIndex = index + token.length
        val afterOk = afterIndex >= text.length || !isIdentifierPart(text[afterIndex])
        return beforeOk && afterOk
    }

    private fun isIdentifierPart(c: Char): Boolean = c.isLetterOrDigit() || c == '_' || c == '$'

    /** Decodes a JavaScript/JSON string literal's escapes for text fields. */
    fun decodeEmbeddedText(raw: String): String {
        return decodeEntities(decodeJsEscapes(raw)).trim()
    }
}
