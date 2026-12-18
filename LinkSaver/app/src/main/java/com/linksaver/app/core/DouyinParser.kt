package com.linksaver.app.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Douyin share-page parser.
 *
 * Reference: https://github.com/DLWangSan/douyin_parse
 *
 * Trade-off note
 * --------------
 * douyin_parse resolves the short link, reads the server-rendered `_ROUTER_DATA` JSON from the
 * share page and swaps `playwm` for `play` in the video address to obtain a no-watermark MP4.
 * That logic is self-contained and needs no backend or login, so it is ported to local Kotlin:
 *   - the short link is followed with normal HTTPS redirects;
 *   - `window._ROUTER_DATA` is balanced-brace extracted and parsed with org.json;
 *   - the aweme object is located at `loaderData["video_<id>/page"].videoInfoRes.item_list[0]`,
 *     or found by a bounded recursive search when Douyin renames the loader key;
 *   - video URLs come from `video.play_addr.url_list` (playwm -> play) with `bit_rate` entries as
 *     CDN backups, and an `aweme.snssdk.com/aweme/v1/play/` URL is constructed from `uri` if needed;
 *   - image posts list every image in `images[]` (url_list + dimensions).
 *
 * No Cookie/login is used; a page that requires verification produces a clear Chinese error.
 */
object DouyinParser {
    private val AWEME_ID_PATTERNS = listOf(
        Regex("""/(?:video|note)/(\d{10,})"""),
        Regex("""[?&](?:modal_id|aweme_id|item_id|item_ids|vid)=(\d{10,})""")
    )
    private val VERIFY_MARKERS = listOf("captcha", "verify", "验证码", "安全验证", "环境异常", "完成验证", "访问频繁")
    private val LOADER_RESULT_KEYS = listOf("videoInfoRes", "noteInfoRes", "awemeInfoRes")

    fun parse(url: String): ParsedMedia {
        val response = HttpClient.get(url, RequestHeaders.forDouyinHtml())
        val html = response.text()
        tryParseHtml(html, response.finalUrl)?.let { return it }

        // www.douyin.com/video/<id> (or a link with modal_id) sometimes returns a page without
        // SSR data. The standard iesdouyin share endpoint still serves it to a mobile user agent.
        val id = extractAwemeId(response.finalUrl) ?: extractAwemeId(url)
        val alreadyOnShareEndpoint = response.finalUrl.contains("iesdouyin.com/share/")
        if (id != null && !alreadyOnShareEndpoint) {
            val shareResponse =
                HttpClient.get("https://www.iesdouyin.com/share/video/$id/", RequestHeaders.forDouyinHtml())
            tryParseHtml(shareResponse.text(), shareResponse.finalUrl)?.let { return it }
            throw ParseException(describeNoData(shareResponse.text(), shareResponse.finalUrl))
        }
        throw ParseException(describeNoData(html, response.finalUrl))
    }

    /**
     * Parses one HTML document. Returns a [ParsedMedia] for a complete SSR payload, otherwise
     * throws a [ParseException] explaining what was missing.
     */
    fun parseHtml(html: String, pageUrl: String): ParsedMedia {
        return tryParseHtml(html, pageUrl) ?: throw ParseException(describeNoData(html, pageUrl))
    }

    /**
     * Returns null only when the page has no usable SSR payload, so [parse] can try the standard
     * share endpoint. A payload that contains a work with no downloadable media throws directly.
     */
    private fun tryParseHtml(html: String, pageUrl: String): ParsedMedia? {
        val rawState = HtmlUtil.extractBalancedJson(html, "window._ROUTER_DATA") ?: return null
        val root = try {
            JSONObject(HtmlUtil.jsToJson(rawState))
        } catch (_: Exception) {
            return null
        }
        val aweme = findAweme(root) ?: return null

        val title = aweme.stringOrNull("desc")
            ?.replace(Regex("""\s+"""), " ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: "抖音作品"
        val author = aweme.optJSONObject("author")?.stringOrNull("nickname")?.takeIf { it.isNotBlank() }

        val items = ArrayList<MediaItem>()
        val images = extractImages(aweme, title)
        if (images.isNotEmpty()) {
            items.addAll(images)
        } else {
            extractVideo(aweme, title)?.let { items.add(it) }
        }
        if (items.isEmpty()) {
            throw ParseException("该抖音作品没有可下载的图片或视频（可能是纯文字作品或受限制内容）。")
        }

        return ParsedMedia(
            platform = Platform.DOUYIN,
            title = title,
            author = author,
            pageUrl = pageUrl,
            items = items
        )
    }

    private fun extractAwemeId(url: String): String? {
        for (pattern in AWEME_ID_PATTERNS) {
            val id = pattern.find(url)?.groupValues?.get(1)
            if (!id.isNullOrBlank()) return id
        }
        return null
    }

    private fun findAweme(root: JSONObject): JSONObject? {
        val loaderData = root.optJSONObject("loaderData") ?: root
        for (key in loaderData.keys()) {
            val page = loaderData.optJSONObject(key) ?: continue
            for (resultKey in LOADER_RESULT_KEYS) {
                val itemList = page.optJSONObject(resultKey)?.optJSONArray("item_list") ?: continue
                for (item in itemList.objects()) {
                    if (isAweme(item)) return item
                }
            }
        }
        return findAwemeRecursive(loaderData, 0, intArrayOf(0))
    }

    private fun findAwemeRecursive(node: Any?, depth: Int, visited: IntArray): JSONObject? {
        if (depth > 12 || visited[0] > 8000) return null
        visited[0]++
        when (node) {
            is JSONObject -> {
                if (isAweme(node)) return node
                for (key in node.keys()) {
                    findAwemeRecursive(node.opt(key), depth + 1, visited)?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    findAwemeRecursive(node.opt(i), depth + 1, visited)?.let { return it }
                }
            }
        }
        return null
    }

    private fun isAweme(obj: JSONObject): Boolean {
        return (obj.has("aweme_id") || obj.has("awemeId")) &&
            (obj.has("video") || obj.has("images"))
    }

    private fun extractImages(aweme: JSONObject, title: String): List<MediaItem> {
        val images = aweme.optJSONArray("images") ?: return emptyList()
        val seen = HashSet<String>()
        val items = ArrayList<MediaItem>()
        for (image in images.objects()) {
            val urls = image.optJSONArray("url_list")
                ?.strings()
                ?.mapNotNull { HtmlUtil.normalizeUrl(it) }
                ?.distinct()
                ?: continue
            val primary = urls.firstOrNull() ?: continue
            if (!seen.add(primary)) continue
            val index = items.size + 1
            items.add(
                MediaItem(
                    id = "douyin-img-$index",
                    platform = Platform.DOUYIN,
                    type = MediaType.IMAGE,
                    url = primary,
                    backupUrls = urls.drop(1),
                    thumbnailUrl = primary,
                    nameHint = "${title}_图$index",
                    width = image.intOrNull("width")?.takeIf { it > 0 },
                    height = image.intOrNull("height")?.takeIf { it > 0 },
                    extension = guessImageExtension(primary)
                )
            )
        }
        return items
    }

    private fun extractVideo(aweme: JSONObject, title: String): MediaItem? {
        val video = aweme.optJSONObject("video") ?: return null
        val defaultAddr = video.optJSONObject("play_addr")
        val candidates = ArrayList<Pair<JSONObject, List<String>>>()

        val defaultUrls = playUrls(defaultAddr)
        if (defaultUrls.isNotEmpty() && defaultAddr != null) {
            candidates.add(defaultAddr to defaultUrls)
        }
        val bitRates = video.optJSONArray("bit_rate")?.objects().orEmpty()
        for (bitRate in bitRates) {
            val addr = bitRate.optJSONObject("play_addr") ?: continue
            val urls = playUrls(addr)
            if (urls.isNotEmpty()) candidates.add(addr to urls)
        }
        if (candidates.isEmpty()) return null

        val primaryAddr = candidates.first().first
        val primary = candidates.first().second.first()
        val backups = LinkedHashSet<String>()
        for ((_, urls) in candidates) {
            for (url in urls) {
                if (url != primary) backups.add(url)
            }
        }

        val cover = coverUrl(video)
        val size = primaryAddr.longOrNull("data_size")?.takeIf { it > 0 }
            ?: defaultAddr?.longOrNull("data_size")?.takeIf { it > 0 }
        return MediaItem(
            id = "douyin-video-1",
            platform = Platform.DOUYIN,
            type = MediaType.VIDEO,
            url = primary,
            backupUrls = backups.toList(),
            thumbnailUrl = cover,
            nameHint = "${title}_视频",
            sizeBytes = size,
            width = video.intOrNull("width")?.takeIf { it > 0 }
                ?: primaryAddr.intOrNull("width")?.takeIf { it > 0 },
            height = video.intOrNull("height")?.takeIf { it > 0 }
                ?: primaryAddr.intOrNull("height")?.takeIf { it > 0 },
            durationMs = video.longOrNull("duration")?.takeIf { it > 0 },
            extension = "mp4"
        )
    }

    private fun playUrls(addr: JSONObject?): List<String> {
        if (addr == null) return emptyList()
        val urls = addr.optJSONArray("url_list")
            ?.strings()
            ?.mapNotNull { raw ->
                val normalized = HtmlUtil.normalizeUrl(raw) ?: return@mapNotNull null
                // Removing the watermark is what changing playwm -> play accomplishes.
                normalized.replace("playwm", "play")
            }
            ?.distinct()
            .orEmpty()
        if (urls.isNotEmpty()) return urls

        val uri = addr.stringOrNull("uri") ?: return emptyList()
        val constructed = "https://aweme.snssdk.com/aweme/v1/play/?video_id=$uri&ratio=1080p&line=0"
        return listOfNotNull(HtmlUtil.normalizeUrl(constructed))
    }

    private fun coverUrl(video: JSONObject): String? {
        for (key in listOf("cover", "origin_cover", "dynamic_cover")) {
            val cover = video.optJSONObject(key) ?: continue
            val urls = cover.optJSONArray("url_list")?.strings().orEmpty()
            urls.firstNotNullOfOrNull { HtmlUtil.normalizeUrl(it) }?.let { return it }
        }
        val thumbs = video.optJSONArray("big_thumbs")?.objects().orEmpty()
        for (thumb in thumbs) {
            thumb.optJSONArray("url_list")?.strings()
                ?.firstNotNullOfOrNull { HtmlUtil.normalizeUrl(it) }
                ?.let { return it }
        }
        return null
    }

    private fun describeNoData(html: String, pageUrl: String): String {
        if (VERIFY_MARKERS.any { html.contains(it, ignoreCase = true) }) {
            return "抖音页面要求验证码/登录验证，请稍后重试，或在手机浏览器中打开分享链接后再试。"
        }
        if (extractAwemeId(pageUrl) == null) {
            return "抖音分享短链可能已失效，或落地页不是作品页面；请重新复制抖音分享链接。"
        }
        return "未能从抖音页面提取作品数据：作品可能已删除、设为私密，或页面结构已发生变化。"
    }

    private fun guessImageExtension(url: String): String {
        val lower = url.lowercase()
        return when {
            lower.contains("webp") -> "webp"
            Regex("""\.(png)(?:$|[?#~:])""").containsMatchIn(lower) -> "png"
            Regex("""\.(gif)(?:$|[?#~:])""").containsMatchIn(lower) -> "gif"
            else -> "jpg"
        }
    }
}
