package com.linksaver.app.core

/**
 * WeChat Official Account article parser.
 *
 * Reference: https://github.com/huanjuedadehen/wechat-article-parser
 *
 * Trade-off note
 * --------------
 * The reference project is a Python/BeautifulSoup tool that extracts the article body and
 * converts it to Markdown. It does not extract inline videos. Android cannot run that Python
 * stack, and the public article HTML already carries every needed field, so the extraction is
 * ported to local Kotlin:
 *   - images come from the `<img data-src>` tags inside `#js_content` (same source fields the
 *     Python parser used via BeautifulSoup);
 *   - inline native videos are read from the JS quality list (`mpvideo.qpic.cn/...f10002.mp4`),
 *     following the approach of the feedgrab project. The best format is picked by quality
 *     (10002 > 10102 > 10004 > 10104).
 *
 * Known limitation: WeChat Channels (视频号) videos embedded through `mp-common-videosnap`
 * or external Tencent Video iframes cannot be fetched from a public web page without login
 * or a separate yt-dlp-style downloader. Those are skipped with a warning; images and native
 * article videos are still parsed.
 */
object WechatParser {
    private val IMG_TAG = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val SCRIPT_OPEN = Regex("""<script\b""", RegexOption.IGNORE_CASE)
    private val CONTENT_OPEN =
        Regex("""<div\b[^>]*\bid\s*=\s*["']js_content["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val JS_NAME =
        Regex("""<([a-zA-Z][a-zA-Z0-9]*)\b[^>]*\bid\s*=\s*["']js_name["'][^>]*>([\s\S]*?)</\1>""", RegexOption.IGNORE_CASE)
    private val MSG_TITLE = Regex("""var\s+msg_title\s*=\s*(?:htmlDecode\s*\(\s*)?["']([^"']*)["']""")
    private val NICKNAME = Regex("""var\s+nickname\s*=\s*(?:htmlDecode\s*\(\s*)?["']([^"']*)["']""")
    private val ACTIVITY_NAME =
        Regex("""<h1\b[^>]*\bid\s*=\s*["']activity-name["'][^>]*>([\s\S]*?)</h1>""", RegexOption.IGNORE_CASE)

    private val IFRAME = Regex("""<iframe\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val DATA_COVER_ATTR = Regex("""data-cover\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val MPVIDEO_URL = Regex("""https?://mpvideo\.qpic\.cn/[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val VIDEO_KEY = Regex("""mpvideo\.qpic\.cn/([A-Za-z0-9_-]+)(?:\.f(\d+))?\.mp4""", RegexOption.IGNORE_CASE)
    private val FILESIZE = Regex("""filesize["']?\s*:\s*["']?(\d+)""")
    private val DURATION_MS = Regex("""duration_ms["']?\s*:\s*["']?(\d+)""")
    private val WX_FMT = Regex("""[?&]wx_fmt=([a-zA-Z0-9]+)""")
    private val SNAP_VIDEO = Regex("""mp-common-videosnap|finder\.video|videoSnap""", RegexOption.IGNORE_CASE)
    private val QQ_VIDEO =
        Regex("""<iframe\b[^>]*(?:v\.qq\.com|video\.qq\.com)[^>]*>""", RegexOption.IGNORE_CASE)

    fun parse(url: String): ParsedMedia {
        val response = HttpClient.get(url, RequestHeaders.forWechatHtml())
        return parseHtml(response.text(), response.finalUrl)
    }

    /**
     * Pure parser used by unit tests and by [parse]. [pageUrl] is kept for provenance/error text.
     */
    fun parseHtml(html: String, pageUrl: String): ParsedMedia {
        val warnings = ArrayList<String>()
        val title = extractTitle(html) ?: "微信公众号文章"
        val author = extractAuthor(html)
        val images = extractImages(html, title)
        val videos = extractVideos(html, title, warnings)
        val items = images + videos

        if (items.isEmpty()) {
            throw ParseException(describeEmptyArticle(html))
        }
        return ParsedMedia(
            platform = Platform.WECHAT,
            title = title,
            author = author,
            pageUrl = pageUrl,
            items = items,
            warnings = warnings
        )
    }

    private fun extractTitle(html: String): String? {
        val og = HtmlUtil.metaContent(html, "og:title")
        val fromVar = MSG_TITLE.find(html)?.groupValues?.get(1)
        val fromH1 = ACTIVITY_NAME.find(html)?.groupValues?.get(1)
        val raw = og ?: fromVar ?: fromH1 ?: return null
        val cleaned = HtmlUtil.stripTags(HtmlUtil.decodeEmbeddedText(raw))
            .replace(Regex("""\s*[-–—]\s*微信公众平台\s*$"""), "")
            .trim()
        return cleaned.takeIf { it.isNotEmpty() }
    }

    private fun extractAuthor(html: String): String? {
        val fromName = JS_NAME.find(html)?.let { match ->
            HtmlUtil.stripTags(HtmlUtil.decodeEmbeddedText(match.groupValues[2]))
        }?.takeIf { it.isNotEmpty() && it != "微信公众平台" }
        if (fromName != null) return fromName

        val fromMeta = HtmlUtil.metaContent(html, "author")
            ?.let { HtmlUtil.stripTags(it) }
            ?.takeIf { it.isNotEmpty() && it != "微信公众平台" }
        if (fromMeta != null) return fromMeta

        return NICKNAME.find(html)?.groupValues?.get(1)
            ?.let { HtmlUtil.stripTags(HtmlUtil.decodeEmbeddedText(it)) }
            ?.takeIf { it.isNotEmpty() && it != "微信公众平台" }
    }

    private fun extractImages(html: String, title: String): List<MediaItem> {
        val region = contentRegion(html)
        val seen = HashSet<String>()
        val items = ArrayList<MediaItem>()

        for (match in IMG_TAG.findAll(region)) {
            val tag = match.value
            val dataType = HtmlUtil.attr(tag, "data-type")?.trim()?.lowercase()
            val rawSrc = HtmlUtil.attr(tag, "data-src")?.takeIf { it.isNotBlank() }
                ?: HtmlUtil.attr(tag, "src")
            val url = cleanWechatMediaUrl(rawSrc) ?: continue
            val lower = url.lowercase()
            if (dataType == "svg" || lower.contains("wx_fmt=svg") || Regex("""\.svg(?:$|[?#])""").containsMatchIn(lower)) {
                continue
            }
            if (!seen.add(url)) continue

            items.add(
                MediaItem(
                    id = "wechat-img-${items.size + 1}",
                    platform = Platform.WECHAT,
                    type = MediaType.IMAGE,
                    url = url,
                    thumbnailUrl = url,
                    nameHint = "${title}_图片${items.size + 1}",
                    width = HtmlUtil.attr(tag, "data-w")?.toIntOrNull()?.takeIf { it > 0 },
                    extension = imageExtension(url, dataType)
                )
            )
        }
        return items
    }

    /** Cuts the article body at the next <script> so only real content images are examined. */
    private fun contentRegion(html: String): String {
        val open = CONTENT_OPEN.find(html) ?: return html
        val rest = html.substring(open.range.last + 1)
        val script = SCRIPT_OPEN.find(rest)
        return if (script != null) rest.substring(0, script.range.first) else rest
    }

    private fun imageExtension(url: String, dataType: String?): String {
        val fromQuery = WX_FMT.find(url)?.groupValues?.get(1)?.lowercase()
        val candidate = dataType?.takeIf { it in IMAGE_FORMATS } ?: fromQuery ?: "jpg"
        return when (candidate) {
            "jpeg" -> "jpg"
            in IMAGE_FORMATS -> candidate
            else -> "jpg"
        }
    }

    private fun extractVideos(html: String, title: String, warnings: MutableList<String>): List<MediaItem> {
        // Decode the whole document once so JS-escaped URLs (`\x26amp;`) become searchable text.
        val decoded = HtmlUtil.decodeEntities(HtmlUtil.decodeJsEscapes(html))
        val groups = LinkedHashMap<String, MutableList<VideoQuality>>()

        for (match in MPVIDEO_URL.findAll(decoded)) {
            val rawUrl = match.value.trimEnd('\\', '"', '\'', ',', ';')
            val url = HtmlUtil.normalizeUrl(rawUrl) ?: continue
            val keyMatch = VIDEO_KEY.find(url) ?: continue
            val key = keyMatch.groupValues[1]
            val format = keyMatch.groupValues[2].toIntOrNull() ?: 0
            val windowStart = (match.range.first - 3500).coerceAtLeast(0)
            val windowEnd = (match.range.last + 1 + 600).coerceAtMost(decoded.length)
            val before = decoded.substring(windowStart, match.range.first)
            val after = decoded.substring(match.range.last + 1, windowEnd)
            val size = lastGroup(before, FILESIZE)?.toLongOrNull()
                ?: firstGroup(after, FILESIZE)?.toLongOrNull()
            val duration = lastGroup(before, DURATION_MS)?.toLongOrNull()
                ?: firstGroup(after, DURATION_MS)?.toLongOrNull()
            groups.getOrPut(key) { ArrayList() }.add(
                VideoQuality(
                    url = url,
                    format = format,
                    sizeBytes = size?.takeIf { it > 0 },
                    durationMs = duration?.takeIf { it > 0 }
                )
            )
        }

        val covers = extractVideoCovers(html)
        val items = ArrayList<MediaItem>()
        var index = 0
        for ((_, qualities) in groups) {
            val best = qualities.maxWithOrNull(
                compareBy<VideoQuality> { formatPriority(it.format) }
                    .thenBy { it.sizeBytes ?: -1L }
            ) ?: continue
            val cover = covers.getOrNull(index)
            index++
            items.add(
                MediaItem(
                    id = "wechat-video-$index",
                    platform = Platform.WECHAT,
                    type = MediaType.VIDEO,
                    url = best.url,
                    thumbnailUrl = cover,
                    nameHint = "${title}_视频$index",
                    sizeBytes = best.sizeBytes,
                    durationMs = best.durationMs,
                    extension = "mp4",
                    qualityLabel = qualityLabel(best.format)
                )
            )
        }

        if (SNAP_VIDEO.containsMatchIn(html)) {
            warnings.add("文章包含视频号内容（mp-common-videosnap），公开网页无法获取视频文件，仅解析了图片和公众号原生视频。")
        }
        if (QQ_VIDEO.containsMatchIn(html) && groups.isEmpty()) {
            warnings.add("文章包含腾讯视频等外链视频，当前仅支持公众号原生视频和文章图片。")
        }
        if (items.isEmpty() && hasVideoIframe(html)) {
            warnings.add("检测到文章内嵌视频，但未能提取到视频地址（可能需要登录或在微信客户端内打开）。")
        }
        return items
    }

    private fun extractVideoCovers(html: String): List<String?> {
        val covers = ArrayList<String?>()
        for (match in IFRAME.findAll(html)) {
            val tag = match.value
            val isVideo = !HtmlUtil.attr(tag, "data-mpvid").isNullOrBlank() ||
                HtmlUtil.attr(tag, "class")?.contains("video_iframe", ignoreCase = true) == true ||
                HtmlUtil.attr(tag, "data-src")?.contains("action=mpvideo", ignoreCase = true) == true
            if (isVideo) {
                covers.add(cleanCover(HtmlUtil.attr(tag, "data-cover")))
            }
        }
        if (covers.isEmpty()) {
            for (match in DATA_COVER_ATTR.findAll(html)) {
                covers.add(cleanCover(match.groupValues[1]))
            }
        }
        return covers
    }

    private fun cleanCover(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val percentDecoded = HtmlUtil.decodePercent(raw)
        val url = HtmlUtil.normalizeUrl(percentDecoded) ?: return null
        val host = HtmlUtil.hostOf(url) ?: return null
        return url.takeIf { HtmlUtil.hostMatches(host, "qpic.cn") }
    }

    private fun hasVideoIframe(html: String): Boolean {
        for (match in IFRAME.findAll(html)) {
            val tag = match.value
            if (!HtmlUtil.attr(tag, "data-mpvid").isNullOrBlank() ||
                HtmlUtil.attr(tag, "data-src")?.contains("action=mpvideo", ignoreCase = true) == true ||
                HtmlUtil.attr(tag, "class")?.contains("video_iframe", ignoreCase = true) == true
            ) {
                return true
            }
        }
        return false
    }

    private fun cleanWechatMediaUrl(raw: String?): String? {
        val url = HtmlUtil.normalizeUrl(raw) ?: return null
        val host = HtmlUtil.hostOf(url) ?: return null
        return url.takeIf { HtmlUtil.hostMatches(host, "mmbiz.qpic.cn") || HtmlUtil.hostMatches(host, "mpvideo.qpic.cn") }
    }

    private fun describeEmptyArticle(html: String): String {
        val knownErrors = listOf(
            "该内容已被发布者删除" to "该微信公众号文章已被发布者删除",
            "此内容因违规无法查看" to "该微信公众号文章因违规无法查看",
            "该内容已被投诉且经审核涉嫌侵权" to "该微信公众号文章因侵权投诉无法查看",
            "链接已过期" to "微信分享链接已过期，请重新获取文章链接",
            "访问过于频繁" to "微信页面访问过于频繁，请稍后再试",
            "环境异常" to "微信页面提示环境异常，请在微信客户端内打开链接或稍后重试",
            "完成验证" to "微信页面要求完成验证，请在微信客户端内打开链接后重试"
        )
        for ((needle, message) in knownErrors) {
            if (html.contains(needle)) return message
        }
        if (SNAP_VIDEO.containsMatchIn(html)) {
            return "文章仅包含视频号内容，公开网页无法获取视频文件；请复制公众号图文文章链接后重试"
        }
        return "未在文章中提取到可下载的图片或视频（文章可能只有文字，或媒体内容需要登录/在微信客户端内查看）"
    }

    private fun formatPriority(format: Int): Int = when (format) {
        10002 -> 4
        10102 -> 3
        10004 -> 2
        10104 -> 1
        else -> 0
    }

    private fun qualityLabel(format: Int): String? = when (format) {
        10002 -> "超清"
        10102 -> "高清"
        10004 -> "标清"
        10104 -> "流畅"
        else -> null
    }

    private fun firstGroup(text: String, regex: Regex): String? =
        regex.find(text)?.groupValues?.get(1)

    private fun lastGroup(text: String, regex: Regex): String? =
        regex.findAll(text).lastOrNull()?.groupValues?.get(1)

    private data class VideoQuality(
        val url: String,
        val format: Int,
        val sizeBytes: Long?,
        val durationMs: Long?
    )

    private val IMAGE_FORMATS = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif")
}
