import Foundation

/// WeChat Official Account article parser.
///
/// Reference: https://github.com/huanjuedadehen/wechat-article-parser
///
/// Trade-off note
/// --------------
/// The reference project is a Python/BeautifulSoup tool that extracts the article body and
/// converts it to Markdown. It does not extract inline videos. iOS cannot run that Python stack,
/// and the public article HTML already carries every needed field, so the extraction is ported
/// to local Swift:
///   - images come from `<img data-src>` tags inside `#js_content`;
///   - inline native videos are read from the JS quality list (`mpvideo.qpic.cn/...f10002.mp4`),
///     following the feedgrab approach. Best format: 10002 > 10102 > 10004 > 10104.
///
/// Known limitation: WeChat Channels (视频号) videos embedded through `mp-common-videosnap` or
/// external Tencent Video iframes cannot be fetched from a public web page without login.
/// Those are skipped with a warning; images and native article videos are still parsed.
enum WechatParser {
    private static let imgTag = RxRegex("<img\\b[^>]*>", options: [.caseInsensitive])
    private static let scriptOpen = RxRegex("<script\\b", options: [.caseInsensitive])
    private static let contentOpen = RxRegex("<div\\b[^>]*\\bid\\s*=\\s*[\"']js_content[\"'][^>]*>", options: [.caseInsensitive])
    private static let jsName = RxRegex(
        "<([a-zA-Z][a-zA-Z0-9]*)\\b[^>]*\\bid\\s*=\\s*[\"']js_name[\"'][^>]*>([\\s\\S]*?)</\\1>",
        options: [.caseInsensitive]
    )
    private static let msgTitle = RxRegex("var\\s+msg_title\\s*=\\s*(?:htmlDecode\\s*\\(\\s*)?[\"']([^\"']*)[\"']", options: [])
    private static let nickname = RxRegex("var\\s+nickname\\s*=\\s*(?:htmlDecode\\s*\\(\\s*)?[\"']([^\"']*)[\"']", options: [])
    private static let activityName = RxRegex(
        "<h1\\b[^>]*\\bid\\s*=\\s*[\"']activity-name[\"'][^>]*>([\\s\\S]*?)</h1>",
        options: [.caseInsensitive]
    )
    private static let iframe = RxRegex("<iframe\\b[^>]*>", options: [.caseInsensitive])
    private static let dataCoverAttr = RxRegex("data-cover\\s*=\\s*[\"']([^\"']+)[\"']", options: [.caseInsensitive])
    private static let mpvideoUrl = RxRegex("https?://mpvideo\\.qpic\\.cn/[^\\s\"'<>]+", options: [.caseInsensitive])
    private static let videoKey = RxRegex("mpvideo\\.qpic\\.cn/([A-Za-z0-9_-]+)(?:\\.f(\\d+))?\\.mp4", options: [.caseInsensitive])
    private static let fileSize = RxRegex("filesize[\"']?\\s*:\\s*[\"']?(\\d+)", options: [])
    private static let durationMs = RxRegex("duration_ms[\"']?\\s*:\\s*[\"']?(\\d+)", options: [])
    private static let wxFmt = RxRegex("[?&]wx_fmt=([a-zA-Z0-9]+)", options: [])
    private static let snapVideo = RxRegex("mp-common-videosnap|finder\\.video|videoSnap", options: [.caseInsensitive])
    private static let qqVideo = RxRegex("<iframe\\b[^>]*(?:v\\.qq\\.com|video\\.qq\\.com)[^>]*>", options: [.caseInsensitive])
    private static let titleSuffix = RxRegex("\\s*[-–—]\\s*微信公众平台\\s*$", options: [])
    private static let imageFormats: Set<String> = ["jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif"]

    private struct VideoQuality {
        let url: String
        let format: Int
        let sizeBytes: Int64?
        let durationMs: Int64?
    }

    static func parse(url: String) async throws -> ParsedMedia {
        let response = try await HttpClient.get(url, headers: RequestHeaders.forWechatHtml())
        return try parseHtml(response.text(), pageUrl: response.finalUrl)
    }

    /// Pure parser used by tests and by `parse`. `pageUrl` is kept for provenance/error text.
    static func parseHtml(_ html: String, pageUrl: String) throws -> ParsedMedia {
        var warnings: [String] = []
        let title = extractTitle(html) ?? "微信公众号文章"
        let author = extractAuthor(html)
        let images = extractImages(html, title: title)
        let videos = extractVideos(html, title: title, warnings: &warnings)
        let items = images + videos
        if items.isEmpty {
            throw ParseError(describeEmptyArticle(html))
        }
        return ParsedMedia(
            platform: .wechat,
            title: title,
            author: author,
            pageUrl: pageUrl,
            items: items,
            warnings: warnings
        )
    }

    private static func extractTitle(_ html: String) -> String? {
        let og = HtmlUtil.metaContent(html, "og:title")
        let fromVar = msgTitle.firstGroup(in: html)
        let fromH1 = activityName.firstGroup(in: html)
        guard let raw = og ?? fromVar ?? fromH1 else { return nil }
        var cleaned = HtmlUtil.stripTags(HtmlUtil.decodeEmbeddedText(raw))
        if let range = titleSuffix.first(in: cleaned)?.range, let swiftRange = Range(range, in: cleaned) {
            cleaned.removeSubrange(swiftRange)
        }
        cleaned = cleaned.trimmed
        return cleaned.isEmpty ? nil : cleaned
    }

    private static func extractAuthor(_ html: String) -> String? {
        if let match = jsName.first(in: html), let content = match.group(2) {
            let name = HtmlUtil.stripTags(HtmlUtil.decodeEmbeddedText(content))
            if !name.isEmpty, name != "微信公众平台" { return name }
        }
        if let meta = HtmlUtil.metaContent(html, "author") {
            let name = HtmlUtil.stripTags(meta)
            if !name.isEmpty, name != "微信公众平台" { return name }
        }
        if let raw = nickname.firstGroup(in: html) {
            let name = HtmlUtil.stripTags(HtmlUtil.decodeEmbeddedText(raw))
            if !name.isEmpty, name != "微信公众平台" { return name }
        }
        return nil
    }

    private static func extractImages(_ html: String, title: String) -> [MediaItem] {
        let region = contentRegion(html)
        var seen = Set<String>()
        var items: [MediaItem] = []
        for match in imgTag.matches(in: region) {
            guard let tag = match.group(0) else { continue }
            let dataType = HtmlUtil.attr(tag, "data-type")?.trimmed.lowercased()
            let rawSrc: String?
            if let dataSrc = HtmlUtil.attr(tag, "data-src")?.trimmed, !dataSrc.isEmpty {
                rawSrc = dataSrc
            } else {
                rawSrc = HtmlUtil.attr(tag, "src")
            }
            guard let url = cleanWechatMediaUrl(rawSrc) else { continue }
            let lower = url.lowercased()
            if dataType == "svg" || lower.contains("wx_fmt=svg") || svgSuffixRegex.contains(in: lower) { continue }
            if !seen.insert(url).inserted { continue }
            let index = items.count + 1
            let width = HtmlUtil.attr(tag, "data-w").flatMap { Int($0.trimmed) }.flatMap { $0 > 0 ? $0 : nil }
            items.append(
                MediaItem(
                    id: "wechat-img-\(index)",
                    platform: .wechat,
                    type: .image,
                    url: url,
                    thumbnailUrl: url,
                    nameHint: "\(title)_图片\(index)",
                    width: width,
                    fileExtension: imageExtension(url, dataType: dataType)
                )
            )
        }
        return items
    }

    private static let svgSuffixRegex = RxRegex("\\.svg(?:$|[?#])", options: [.caseInsensitive])

    /// Cuts the article body at the next `<script>` so only real content images are examined.
    private static func contentRegion(_ html: String) -> String {
        guard let open = contentOpen.first(in: html) else { return html }
        let ns = html as NSString
        let restStart = open.range.location + open.range.length
        guard restStart <= ns.length else { return "" }
        let rest = ns.substring(from: restStart)
        guard let script = scriptOpen.first(in: rest) else { return rest }
        return (rest as NSString).substring(to: script.range.location)
    }

    private static func imageExtension(_ url: String, dataType: String?) -> String {
        let fromQuery = wxFmt.firstGroup(in: url)?.lowercased()
        let candidate: String
        if let dataType, imageFormats.contains(dataType) {
            candidate = dataType
        } else if let fromQuery {
            candidate = fromQuery
        } else {
            candidate = "jpg"
        }
        if candidate == "jpeg" { return "jpg" }
        return imageFormats.contains(candidate) ? candidate : "jpg"
    }

    private static func extractVideos(_ html: String, title: String, warnings: inout [String]) -> [MediaItem] {
        // Decode the whole document once so JS-escaped URLs (\x26amp;) become searchable.
        let decoded = HtmlUtil.decodeEntities(HtmlUtil.decodeJsEscapes(html))
        let ns = decoded as NSString
        var groups: [(key: String, qualities: [VideoQuality])] = []
        var groupIndex: [String: Int] = [:]

        for match in mpvideoUrl.matches(in: decoded) {
            guard let rawMatch = match.group(0) else { continue }
            var rawUrl = rawMatch
            let trimSet: Set<Character> = ["\\", "\"", "'", ",", ";"]
            while let last = rawUrl.last, trimSet.contains(last) { rawUrl.removeLast() }
            guard let url = HtmlUtil.normalizeUrl(rawUrl), let keyMatch = videoKey.first(in: url) else { continue }
            guard let key = keyMatch.group(1) else { continue }
            let format = keyMatch.group(2).flatMap { Int($0) } ?? 0

            let range = match.range
            let windowStart = max(0, range.location - 3500)
            let before = ns.substring(with: NSRange(location: windowStart, length: range.location - windowStart))
            let afterStart = range.location + range.length
            let windowEnd = min(ns.length, afterStart + 600)
            let after = afterStart < windowEnd ? ns.substring(with: NSRange(location: afterStart, length: windowEnd - afterStart)) : ""
            let size = lastGroup(before, fileSize).flatMap { Int64($0) }
                ?? firstGroup(after, fileSize).flatMap { Int64($0) }
            let duration = lastGroup(before, durationMs).flatMap { Int64($0) }
                ?? firstGroup(after, durationMs).flatMap { Int64($0) }
            let quality = VideoQuality(
                url: url,
                format: format,
                sizeBytes: (size ?? 0) > 0 ? size : nil,
                durationMs: (duration ?? 0) > 0 ? duration : nil
            )
            if let index = groupIndex[key] {
                groups[index].qualities.append(quality)
            } else {
                groupIndex[key] = groups.count
                groups.append((key: key, qualities: [quality]))
            }
        }

        let covers = extractVideoCovers(html)
        var items: [MediaItem] = []
        var index = 0
        for group in groups {
            guard var best = group.qualities.first else { continue }
            for quality in group.qualities.dropFirst() {
                let candidatePriority = formatPriority(quality.format)
                let bestPriority = formatPriority(best.format)
                if candidatePriority > bestPriority
                    || (candidatePriority == bestPriority && (quality.sizeBytes ?? -1) > (best.sizeBytes ?? -1)) {
                    best = quality
                }
            }
            let cover = index < covers.count ? covers[index] : nil
            index += 1
            items.append(
                MediaItem(
                    id: "wechat-video-\(index)",
                    platform: .wechat,
                    type: .video,
                    url: best.url,
                    thumbnailUrl: cover,
                    nameHint: "\(title)_视频\(index)",
                    sizeBytes: best.sizeBytes,
                    durationMs: best.durationMs,
                    fileExtension: "mp4",
                    qualityLabel: qualityLabel(best.format)
                )
            )
        }

        if snapVideo.contains(in: html) {
            warnings.append("文章包含视频号内容（mp-common-videosnap），公开网页无法获取视频文件，仅解析了图片和公众号原生视频。")
        }
        if qqVideo.contains(in: html), groups.isEmpty {
            warnings.append("文章包含腾讯视频等外链视频，当前仅支持公众号原生视频和文章图片。")
        }
        if items.isEmpty, hasVideoIframe(html) {
            warnings.append("检测到文章内嵌视频，但未能提取到视频地址（可能需要登录或在微信客户端内打开）。")
        }
        return items
    }

    private static func extractVideoCovers(_ html: String) -> [String?] {
        var covers: [String?] = []
        for match in iframe.matches(in: html) {
            guard let tag = match.group(0) else { continue }
            let mpvid = HtmlUtil.attr(tag, "data-mpvid")?.trimmed ?? ""
            let cls = HtmlUtil.attr(tag, "class")?.lowercased() ?? ""
            let src = HtmlUtil.attr(tag, "data-src")?.lowercased() ?? ""
            let isVideo = !mpvid.isEmpty || cls.contains("video_iframe") || src.contains("action=mpvideo")
            if isVideo {
                covers.append(cleanCover(HtmlUtil.attr(tag, "data-cover")))
            }
        }
        if covers.isEmpty {
            for match in dataCoverAttr.matches(in: html) {
                covers.append(cleanCover(match.group(1)))
            }
        }
        return covers
    }

    private static func cleanCover(_ raw: String?) -> String? {
        guard let raw, !raw.trimmed.isEmpty else { return nil }
        let percentDecoded = HtmlUtil.decodePercent(raw)
        guard let url = HtmlUtil.normalizeUrl(percentDecoded), let host = HtmlUtil.hostOf(url) else { return nil }
        return HtmlUtil.hostMatches(host, "qpic.cn") ? url : nil
    }

    private static func hasVideoIframe(_ html: String) -> Bool {
        for match in iframe.matches(in: html) {
            guard let tag = match.group(0) else { continue }
            let mpvid = HtmlUtil.attr(tag, "data-mpvid")?.trimmed ?? ""
            let cls = HtmlUtil.attr(tag, "class")?.lowercased() ?? ""
            let src = HtmlUtil.attr(tag, "data-src")?.lowercased() ?? ""
            if !mpvid.isEmpty || src.contains("action=mpvideo") || cls.contains("video_iframe") {
                return true
            }
        }
        return false
    }

    private static func cleanWechatMediaUrl(_ raw: String?) -> String? {
        guard let url = HtmlUtil.normalizeUrl(raw), let host = HtmlUtil.hostOf(url) else { return nil }
        return (HtmlUtil.hostMatches(host, "mmbiz.qpic.cn") || HtmlUtil.hostMatches(host, "mpvideo.qpic.cn")) ? url : nil
    }

    private static func describeEmptyArticle(_ html: String) -> String {
        let knownErrors: [(String, String)] = [
            ("该内容已被发布者删除", "该微信公众号文章已被发布者删除"),
            ("此内容因违规无法查看", "该微信公众号文章因违规无法查看"),
            ("该内容已被投诉且经审核涉嫌侵权", "该微信公众号文章因侵权投诉无法查看"),
            ("链接已过期", "微信分享链接已过期，请重新获取文章链接"),
            ("访问过于频繁", "微信页面访问过于频繁，请稍后再试"),
            ("环境异常", "微信页面提示环境异常，请在微信客户端内打开链接或稍后重试"),
            ("完成验证", "微信页面要求完成验证，请在微信客户端内打开链接后重试")
        ]
        for (needle, message) in knownErrors where html.contains(needle) {
            return message
        }
        if snapVideo.contains(in: html) {
            return "文章仅包含视频号内容，公开网页无法获取视频文件；请复制公众号图文文章链接后重试"
        }
        return "未在文章中提取到可下载的图片或视频（文章可能只有文字，或媒体内容需要登录/在微信客户端内查看）"
    }

    private static func formatPriority(_ format: Int) -> Int {
        switch format {
        case 10002: return 4
        case 10102: return 3
        case 10004: return 2
        case 10104: return 1
        default: return 0
        }
    }

    private static func qualityLabel(_ format: Int) -> String? {
        switch format {
        case 10002: return "超清"
        case 10102: return "高清"
        case 10004: return "标清"
        case 10104: return "流畅"
        default: return nil
        }
    }

    private static func firstGroup(_ text: String, _ regex: RxRegex) -> String? {
        regex.firstGroup(in: text)
    }

    private static func lastGroup(_ text: String, _ regex: RxRegex) -> String? {
        regex.matches(in: text).last?.group(1)
    }
}
