package com.linksaver.app.core

/**
 * Finds the first supported platform URL inside arbitrary share text.
 *
 * Share texts look like:
 *   7.87 复制打开抖音，看看【xxx的作品】... https://v.douyin.com/nWzAJk8H0-E/ 08/12 ...
 *   微信公众号文章链接 https://mp.weixin.qq.com/s/xxxx
 *   【标题 - 小红书】 http://xhslink.com/o/xxxx，复制本条信息...
 *
 * Only the URL is needed. Full-width punctuation, quotes and trailing Chinese text are not part
 * of the URL; scheme-less share domains are also accepted and upgraded to HTTPS.
 */
object LinkExtractor {
    private const val URL_CHARS = """[A-Za-z0-9\-._~:/?#\[\]@!$&'()*+,;=%]"""
    private const val HOST_CHARS = """[A-Za-z0-9\-._~:/?#\[\]@!$&'()*+,;=%]*"""

    private val URL_REGEX = Regex("""https?://$URL_CHARS+""", RegexOption.IGNORE_CASE)

    // For "v.douyin.com/abc/" style text pasted without a scheme.
    private val BARE_URL_REGEX = Regex(
        """(?i)(?<![A-Za-z0-9@./-])(?:[A-Za-z0-9-]+\.)*(?:mp\.weixin\.qq\.com|xiaohongshu\.com|xhslink\.com|xhslink\.cn|douyin\.com|iesdouyin\.com)/$HOST_CHARS"""
    )

    private const val TRAILING = ".,;:!?)]}>，。；：！？、）】》」』\"'"

    private data class Candidate(val start: Int, val end: Int, val url: String)

    /** Returns the first supported link in [text], or null when none is present. */
    fun find(text: String): LinkInfo? {
        for (candidate in candidates(text)) {
            val platform = classify(candidate.url) ?: continue
            return LinkInfo(platform, candidate.url)
        }
        return null
    }

    fun findUrl(text: String): String? = find(text)?.url

    /** True when [text] appears to contain any supported platform link. */
    fun hasSupportedLink(text: String): Boolean = find(text) != null

    /** Lists every supported, de-duplicated URL found in [text], in order of appearance. */
    fun findAll(text: String): List<LinkInfo> {
        val result = ArrayList<LinkInfo>()
        val seen = HashSet<String>()
        for (candidate in candidates(text)) {
            val platform = classify(candidate.url) ?: continue
            if (seen.add(candidate.url)) result.add(LinkInfo(platform, candidate.url))
        }
        return result
    }

    private fun candidates(text: String): List<Candidate> {
        // Zero-width characters sometimes ride along when copying from WeChat/XHS.
        val normalized = text.replace("\u200B", "").replace("\uFEFF", "").replace("\u200C", "")
        val schemeCandidates = ArrayList<Candidate>()
        val schemeRanges = ArrayList<IntRange>()
        for (match in URL_REGEX.findAll(normalized)) {
            val cleaned = cleanCandidate(match.value) ?: continue
            schemeCandidates.add(Candidate(match.range.first, match.range.last, cleaned))
            schemeRanges.add(match.range)
        }
        val all = ArrayList<Candidate>(schemeCandidates)
        for (match in BARE_URL_REGEX.findAll(normalized)) {
            // Skip a scheme-less match that sits inside an already captured scheme URL.
            if (schemeRanges.any { match.range.first >= it.first && match.range.last <= it.last }) continue
            val cleaned = cleanCandidate("https://${match.value}") ?: continue
            all.add(Candidate(match.range.first, match.range.last, cleaned))
        }
        all.sortBy { it.start }

        // If a bare match starts inside/overlaps a scheme candidate not captured above,
        // de-duplicate by URL while keeping the first occurrence.
        val result = ArrayList<Candidate>()
        val seen = HashSet<String>()
        for (c in all) {
            if (seen.add(c.url)) result.add(c)
        }
        return result
    }

    private fun cleanCandidate(raw: String): String? {
        if (raw.isBlank()) return null
        var value = raw.trim()
        // Trim punctuation that belongs to the surrounding share copy, not to the URL.
        while (value.isNotEmpty() && value.last() in TRAILING) value = value.dropLast(1)
        // Remove unmatched trailing ')' left over from markdown links like [text](url).
        while (value.endsWith(")") && value.count { it == ')' } > value.count { it == '(' }) {
            value = value.dropLast(1)
        }
        value = HtmlUtil.normalizeUrl(value) ?: return null
        // Trim again after normalization; some URLs end with an escaped quote.
        while (value.isNotEmpty() && value.last() in TRAILING) value = value.dropLast(1)
        return value
    }

    private fun classify(url: String): Platform? {
        val host = HtmlUtil.hostOf(url) ?: return null
        return when {
            HtmlUtil.hostMatches(host, "mp.weixin.qq.com") -> Platform.WECHAT
            HtmlUtil.hostMatches(host, "xhslink.com") ||
                HtmlUtil.hostMatches(host, "xhslink.cn") ||
                HtmlUtil.hostMatches(host, "xiaohongshu.com") -> Platform.XHS
            HtmlUtil.hostMatches(host, "douyin.com") ||
                HtmlUtil.hostMatches(host, "iesdouyin.com") -> Platform.DOUYIN
            else -> null
        }
    }
}
