package com.linksaver.app.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Xiaohongshu / RedNote note parser.
 *
 * Reference: https://github.com/JoeanAmier/XHS-Downloader
 *
 * Trade-off note
 * --------------
 * XHS-Downloader is a Python desktop app that requests the note page with a full browser-like
 * cookie set, repairs the JavaScript-ish `window.__INITIAL_STATE__` object, then reads
 * `note.noteDetailMap[noteId].note`. The repair + field extraction logic is ported here to
 * local Kotlin so no backend is needed:
 *   - `undefined`/`NaN` tokens outside strings are replaced with `null` before org.json parsing;
 *   - the 2026 public SSR layout keeps the note at `state.noteData.data.noteData`, while older
 *     pages used `state.note.noteDetailMap`; both are supported (plus a bounded recursive search);
 *   - images come from `imageList` (`url`/`urlDefault` and `infoList` H5_PRV thumbnails);
 *   - videos prefer the H.264 stream (`video.media.stream.h264`), then H.265/AV1, picking the
 *     highest resolution/size stream. Master URL first, CDN backups after it.
 *
 * No login is used. Public video notes and image notes work; image notes that require login can
 * return an empty SSR payload, which is reported with a clear Chinese message instead of a crash.
 */
object XhsParser {
    private val NOTE_ID = Regex("""/(?:explore|discovery/item|note)/([0-9a-fA-F]{24})""")
    private val HTML_VERIFY_MARKERS = listOf("安全验证", "验证码", "环境异常", "captcha", "verify")
    private val STREAM_CODECS = listOf("h264", "h265", "h266", "av1")

    fun parse(url: String): ParsedMedia {
        val response = HttpClient.get(url, RequestHeaders.forXhsHtml())
        return parseHtml(response.text(), response.finalUrl)
    }

    fun parseHtml(html: String, pageUrl: String): ParsedMedia {
        if (isUserProfileUrl(pageUrl)) {
            throw ParseException("该链接指向小红书用户主页，不是单篇笔记；请复制具体笔记的分享链接。")
        }

        val stateRaw = HtmlUtil.extractBalancedJson(html, "window.__INITIAL_STATE__")
            ?: throw ParseException(describeMissingState(html, pageUrl))

        val state = try {
            JSONObject(HtmlUtil.jsToJson(stateRaw))
        } catch (_: Exception) {
            throw ParseException("小红书页面数据解析失败（页面结构可能已更新，请稍后重试）")
        }

        val note = findNote(state, pageUrl)
            ?: throw ParseException(describeMissingNote(html, pageUrl))

        val title = extractTitle(note)
        val author = extractAuthor(note)
        val videoObj = note.optJSONObject("video")
        val isVideo = note.stringOrNull("type").equals("video", ignoreCase = true) ||
            videoObj?.optJSONObject("media")?.optJSONObject("stream") != null ||
            videoObj?.optJSONObject("consumer") != null

        val items = ArrayList<MediaItem>()
        val warnings = ArrayList<String>()

        if (isVideo) {
            val videoItem = buildVideoItem(note, videoObj, title)
                ?: throw ParseException("未找到该小红书笔记的视频地址（可能为受限内容或需要登录）")
            items.add(videoItem)
        } else {
            val imageList = note.optJSONArray("imageList")
            if (imageList != null) {
                val seen = HashSet<String>()
                var livePhotoSeen = false
                for (i in 0 until imageList.length()) {
                    val img = imageList.optJSONObject(i) ?: continue
                    if (img.optBoolean("livePhoto", false)) livePhotoSeen = true
                    val url = imagePrimaryUrl(img) ?: continue
                    if (!seen.add(url)) continue
                    val index = items.size + 1
                    items.add(
                        MediaItem(
                            id = "xhs-img-$index",
                            platform = Platform.XHS,
                            type = MediaType.IMAGE,
                            url = url,
                            thumbnailUrl = imageThumbnailUrl(img) ?: url,
                            nameHint = "${title}_图$index",
                            width = img.intOrNull("width")?.takeIf { it > 0 },
                            height = img.intOrNull("height")?.takeIf { it > 0 },
                            extension = guessImageExtension(url).ifEmpty { "jpg" }
                        )
                    )
                }
                if (livePhotoSeen) {
                    warnings.add("该笔记包含 Live Photo 实况照片，当前仅保存其中的静态图片，不提取实况视频。")
                }
            }
        }

        if (items.isEmpty()) {
            throw ParseException("该小红书笔记没有可下载的图片或视频（可能是纯文字笔记）。")
        }

        return ParsedMedia(
            platform = Platform.XHS,
            title = title,
            author = author,
            pageUrl = pageUrl,
            items = items,
            warnings = warnings
        )
    }

    private fun isUserProfileUrl(url: String): Boolean = url.contains("/user/profile/")

    private fun describeMissingState(html: String, pageUrl: String): String {
        if (html.contains("你访问的页面不见了") || pageUrl.contains("/404") || pageUrl.contains("/sec_")) {
            return "小红书笔记不存在，或分享链接中的 xsec_token 已过期；请在小红书 App 内重新复制分享链接。"
        }
        if (containsVerifyMarker(html)) {
            return "小红书页面要求安全验证，请稍后重试，或在手机浏览器中打开分享链接。"
        }
        if (pageUrl.contains("xiaohongshu.com/user/profile")) {
            return "该链接指向小红书用户主页，不是单篇笔记。"
        }
        return "小红书页面未包含笔记数据：链接可能已失效，或分享的是主页/专题页而非笔记。"
    }

    private fun describeMissingNote(html: String, pageUrl: String): String {
        if (pageUrl.contains("/404") || pageUrl.contains("/sec_") || html.contains("你访问的页面不见了")) {
            return "小红书笔记不存在，或分享链接中的 xsec_token 已过期；请在小红书 App 内重新复制分享链接。"
        }
        if (containsVerifyMarker(html)) {
            return "小红书页面要求安全验证，请稍后重试，或在手机浏览器中打开分享链接。"
        }
        return "小红书未返回笔记内容：该笔记可能需要登录、为私密/已删除笔记，或分享链接已失效。请在小红书 App 内重新复制分享链接后重试。"
    }

    private fun containsVerifyMarker(html: String): Boolean =
        HTML_VERIFY_MARKERS.any { html.contains(it, ignoreCase = true) }

    /**
     * Finds the note object across SSR generations. Order:
     *  1. 2026 layout: state.noteData.data.noteData;
     *  2. legacy XHS-Downloader layout: state.note.noteDetailMap[noteId].note;
     *  3. a bounded recursive search for an object that carries imageList plus note fields.
     */
    private fun findNote(state: JSONObject, pageUrl: String): JSONObject? {
        val newLayout = state.optJSONObject("noteData")
            ?.optJSONObject("data")
            ?.optJSONObject("noteData")
        if (newLayout != null && looksLikeNote(newLayout)) return newLayout

        val dataLayout = state.optJSONObject("noteData")?.optJSONObject("data")
        if (dataLayout != null && looksLikeNote(dataLayout)) return dataLayout

        val detailMap = state.optJSONObject("note")?.optJSONObject("noteDetailMap")
        if (detailMap != null) {
            val id = NOTE_ID.find(pageUrl)?.groupValues?.get(1)
            if (id != null) {
                val entry = detailMap.optJSONObject(id)
                val candidate = entry?.optJSONObject("note") ?: entry
                if (candidate != null && looksLikeNote(candidate)) return candidate
            }
            for (key in detailMap.keys()) {
                val entry = detailMap.optJSONObject(key) ?: continue
                val candidate = entry.optJSONObject("note") ?: entry
                if (looksLikeNote(candidate)) return candidate
            }
        }

        return findNoteRecursive(state, 0, intArrayOf(0))
    }

    private fun findNoteRecursive(node: Any?, depth: Int, visited: IntArray): JSONObject? {
        if (depth > 10 || visited[0] > 6000) return null
        visited[0]++
        when (node) {
            is JSONObject -> {
                if (looksLikeNote(node)) return node
                for (key in node.keys()) {
                    findNoteRecursive(node.opt(key), depth + 1, visited)?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    findNoteRecursive(node.opt(i), depth + 1, visited)?.let { return it }
                }
            }
        }
        return null
    }

    private fun looksLikeNote(obj: JSONObject): Boolean {
        return obj.optJSONArray("imageList") != null &&
            (obj.has("noteId") || obj.has("title") || obj.has("desc") || obj.has("video"))
    }

    private fun extractTitle(note: JSONObject): String {
        val title = note.stringOrNull("title")
        if (title != null) return title
        val desc = note.stringOrNull("desc")
        if (desc != null) {
            val firstLine = desc.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            if (!firstLine.isNullOrEmpty()) return firstLine
        }
        return "小红书笔记"
    }

    private fun extractAuthor(note: JSONObject): String? {
        val user = note.optJSONObject("user")
        return user?.stringOrNull("nickName")
            ?: user?.stringOrNull("nickname")
            ?: user?.stringOrNull("name")
            ?: note.stringOrNull("nickname")
    }

    private fun imagePrimaryUrl(img: JSONObject): String? {
        img.stringOrNull("urlDefault")?.let { HtmlUtil.normalizeUrl(it) }?.let { return it }
        img.stringOrNull("url")?.let { HtmlUtil.normalizeUrl(it) }?.let { return it }
        val infos = img.objects("infoList")
        infos.firstOrNull { it.stringOrNull("imageScene") == "H5_DTL" }
            ?.stringOrNull("url")
            ?.let { HtmlUtil.normalizeUrl(it) }
            ?.let { return it }
        for (info in infos) {
            info.stringOrNull("url")?.let { HtmlUtil.normalizeUrl(it) }?.let { return it }
        }
        img.stringOrNull("urlPre")?.let { HtmlUtil.normalizeUrl(it) }?.let { return it }
        img.stringOrNull("urlMin")?.let { HtmlUtil.normalizeUrl(it) }?.let { return it }
        return null
    }

    private fun imageThumbnailUrl(img: JSONObject): String? {
        val infos = img.objects("infoList")
        infos.firstOrNull { it.stringOrNull("imageScene") == "H5_PRV" }
            ?.stringOrNull("url")
            ?.let { HtmlUtil.normalizeUrl(it) }
            ?.let { return it }
        infos.firstOrNull { it.stringOrNull("imageScene") == "H5_DTL" }
            ?.stringOrNull("url")
            ?.let { HtmlUtil.normalizeUrl(it) }
            ?.let { return it }
        img.stringOrNull("urlPre")?.let { HtmlUtil.normalizeUrl(it) }?.let { return it }
        return imagePrimaryUrl(img)
    }

    private fun buildVideoItem(note: JSONObject, video: JSONObject?, title: String): MediaItem? {
        if (video == null) return null
        val choice = pickVideoChoice(video) ?: return null
        val cover = videoCoverUrl(note, video)
        return MediaItem(
            id = "xhs-video-1",
            platform = Platform.XHS,
            type = MediaType.VIDEO,
            url = choice.candidate.urls.first(),
            backupUrls = choice.candidate.urls.drop(1),
            thumbnailUrl = cover,
            nameHint = "${title}_视频",
            sizeBytes = choice.candidate.sizeBytes,
            width = choice.candidate.width,
            height = choice.candidate.height,
            durationMs = choice.candidate.durationMs,
            extension = "mp4",
            qualityLabel = choice.candidate.qualityLabel
        )
    }

    private fun pickVideoChoice(video: JSONObject): VideoChoice? {
        val stream = video.optJSONObject("media")?.optJSONObject("stream")
        if (stream != null) {
            for (codec in STREAM_CODECS) {
                val array = stream.optJSONArray(codec) ?: continue
                val candidates = array.objects().mapNotNull { candidateFromStream(it) }
                if (candidates.isNotEmpty()) {
                    val best = candidates.sortedWith(
                        compareByDescending<StreamCandidate> { (it.width ?: 0).toLong() * (it.height ?: 0) }
                            .thenByDescending { it.sizeBytes ?: 0L }
                    ).first()
                    return VideoChoice(best, codec)
                }
            }
        }

        // Last resort used by some older notes: reconstruct the CDN URL from originVideoKey.
        val originKey = video.optJSONObject("consumer")?.stringOrNull("originVideoKey")
        if (!originKey.isNullOrBlank()) {
            val url = HtmlUtil.normalizeUrl(originKey)
                ?: HtmlUtil.normalizeUrl("https://sns-video-bd.xhscdn.com/${originKey.trimStart('/')}")
            if (url != null) {
                return VideoChoice(
                    StreamCandidate(
                        urls = listOf(url),
                        sizeBytes = null,
                        width = video.intOrNull("width")?.takeIf { it > 0 },
                        height = video.intOrNull("height")?.takeIf { it > 0 },
                        durationMs = video.longOrNull("duration")?.takeIf { it > 0 },
                        qualityLabel = null
                    ),
                    "originVideoKey"
                )
            }
        }
        return null
    }

    private fun candidateFromStream(stream: JSONObject): StreamCandidate? {
        val master = HtmlUtil.normalizeUrl(stream.stringOrNull("masterUrl"))
        val backups = stream.optJSONArray("backupUrls")
            ?.strings()
            ?.mapNotNull { HtmlUtil.normalizeUrl(it) }
            .orEmpty()
        val urls = (listOfNotNull(master) + backups).distinct()
        if (urls.isEmpty()) return null
        return StreamCandidate(
            urls = urls,
            sizeBytes = stream.longOrNull("size")?.takeIf { it > 0 },
            width = stream.intOrNull("width")?.takeIf { it > 0 },
            height = stream.intOrNull("height")?.takeIf { it > 0 },
            durationMs = stream.longOrNull("duration")?.takeIf { it > 0 },
            qualityLabel = stream.stringOrNull("streamDesc")
                ?: stream.stringOrNull("qualityType")
                ?: stream.stringOrNull("qualityDesc")
        )
    }

    private fun videoCoverUrl(note: JSONObject, video: JSONObject): String? {
        val firstImage = note.optJSONArray("imageList")?.optJSONObject(0)
        if (firstImage != null) {
            imageThumbnailUrl(firstImage)?.let { return it }
        }
        for (key in listOf("image", "cover", "firstFrame")) {
            val obj = video.optJSONObject(key) ?: continue
            val urls = obj.optJSONArray("urlList")?.strings().orEmpty() +
                obj.optJSONArray("url_list")?.strings().orEmpty()
            urls.firstNotNullOfOrNull { HtmlUtil.normalizeUrl(it) }?.let { return it }
            obj.stringOrNull("url")?.let { HtmlUtil.normalizeUrl(it) }?.let { return it }
        }
        return null
    }

    private fun guessImageExtension(url: String): String {
        val lower = url.lowercase()
        val match = Regex("""\.(jpe?g|png|webp|gif|heic|heif)(?:$|[!?#])""").find(lower)
        return when (match?.groupValues?.get(1)) {
            null -> "jpg"
            "jpeg" -> "jpg"
            else -> match.groupValues[1]
        }
    }

    private data class StreamCandidate(
        val urls: List<String>,
        val sizeBytes: Long?,
        val width: Int?,
        val height: Int?,
        val durationMs: Long?,
        val qualityLabel: String?
    )

    private data class VideoChoice(val candidate: StreamCandidate, val codec: String)
}
