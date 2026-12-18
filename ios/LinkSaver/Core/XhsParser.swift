import Foundation

/// Xiaohongshu / RedNote note parser.
///
/// Reference: https://github.com/JoeanAmier/XHS-Downloader
///
/// Trade-off note
/// --------------
/// XHS-Downloader is a Python desktop app that requests the note page with a full browser-like
/// cookie set, repairs the JavaScript-ish `window.__INITIAL_STATE__` object, then reads
/// `note.noteDetailMap[noteId].note`. The repair + field extraction logic is ported to local
/// Swift so no backend is needed:
///   - `undefined`/`NaN` tokens outside strings become `null` before JSONSerialization;
///   - the 2026 public SSR layout keeps the note at `state.noteData.data.noteData`, while older
///     pages used `state.note.noteDetailMap`; both are supported (plus a bounded recursive search);
///   - images come from `imageList` (`url`/`urlDefault` and `infoList` H5_PRV thumbnails);
///   - videos prefer the H.264 stream, then H.265/AV1, picking the highest resolution/size stream.
///
/// No login is used. Image notes that require login can return an empty SSR payload, which is
/// reported with a clear Chinese message instead of a crash.
enum XhsParser {
    private static let noteId = RxRegex("/(?:explore|discovery/item|note)/([0-9a-fA-F]{24})", options: [])
    private static let verifyMarkers = ["安全验证", "验证码", "环境异常", "captcha", "verify"]
    private static let streamCodecs = ["h264", "h265", "h266", "av1"]
    private static let imageExtRegex = RxRegex("\\.(jpe?g|png|webp|gif|heic|heif)(?:$|[!?#])", options: [.caseInsensitive])

    private struct StreamCandidate {
        let urls: [String]
        let sizeBytes: Int64?
        let width: Int?
        let height: Int?
        let durationMs: Int64?
        let qualityLabel: String?
    }

    static func parse(url: String) async throws -> ParsedMedia {
        let response = try await HttpClient.get(url, headers: RequestHeaders.forXhsHtml())
        return try parseHtml(response.text(), pageUrl: response.finalUrl)
    }

    static func parseHtml(_ html: String, pageUrl: String) throws -> ParsedMedia {
        if pageUrl.contains("/user/profile/") {
            throw ParseError("该链接指向小红书用户主页，不是单篇笔记；请复制具体笔记的分享链接。")
        }
        guard let stateRaw = HtmlUtil.extractBalancedJson(html, marker: "window.__INITIAL_STATE__") else {
            throw ParseError(describeMissingState(html, pageUrl: pageUrl))
        }
        guard let stateObject = try? JSONSerialization.jsonObject(with: Data(HtmlUtil.jsToJson(stateRaw).utf8)),
              let state = stateObject as? [String: Any] else {
            throw ParseError("小红书页面数据解析失败（页面结构可能已更新，请稍后重试）")
        }
        guard let note = findNote(state, pageUrl: pageUrl) else {
            throw ParseError(describeMissingNote(html, pageUrl: pageUrl))
        }

        let title = extractTitle(note)
        let author = extractAuthor(note)
        let videoObject = note.dict("video")
        let isVideo = note.stringOrNull("type")?.lowercased() == "video"
            || videoObject?.dict("media")?.dict("stream") != nil
            || videoObject?.dict("consumer") != nil

        var items: [MediaItem] = []
        var warnings: [String] = []

        if isVideo {
            guard let videoItem = buildVideoItem(note: note, video: videoObject, title: title) else {
                throw ParseError("未找到该小红书笔记的视频地址（可能为受限内容或需要登录）")
            }
            items.append(videoItem)
        } else if let imageList = note.array("imageList") {
            var seen = Set<String>()
            var livePhotoSeen = false
            for rawImage in imageList {
                guard let image = rawImage as? [String: Any] else { continue }
                if image.boolValue("livePhoto") { livePhotoSeen = true }
                guard let url = imagePrimaryUrl(image), seen.insert(url).inserted else { continue }
                let index = items.count + 1
                items.append(
                    MediaItem(
                        id: "xhs-img-\(index)",
                        platform: .xhs,
                        type: .image,
                        url: url,
                        thumbnailUrl: imageThumbnailUrl(image) ?? url,
                        nameHint: "\(title)_图\(index)",
                        width: image.intOrNull("width").flatMap { $0 > 0 ? $0 : nil },
                        height: image.intOrNull("height").flatMap { $0 > 0 ? $0 : nil },
                        fileExtension: guessImageExtension(url)
                    )
                )
            }
            if livePhotoSeen {
                warnings.append("该笔记包含 Live Photo 实况照片，当前仅保存其中的静态图片，不提取实况视频。")
            }
        }

        if items.isEmpty {
            throw ParseError("该小红书笔记没有可下载的图片或视频（可能是纯文字笔记）。")
        }
        return ParsedMedia(
            platform: .xhs,
            title: title,
            author: author,
            pageUrl: pageUrl,
            items: items,
            warnings: warnings
        )
    }

    private static func describeMissingState(_ html: String, pageUrl: String) -> String {
        if html.contains("你访问的页面不见了") || pageUrl.contains("/404") || pageUrl.contains("/sec_") {
            return "小红书笔记不存在，或分享链接中的 xsec_token 已过期；请在小红书 App 内重新复制分享链接。"
        }
        if containsVerifyMarker(html) {
            return "小红书页面要求安全验证，请稍后重试，或在手机浏览器中打开分享链接。"
        }
        if pageUrl.contains("xiaohongshu.com/user/profile") {
            return "该链接指向小红书用户主页，不是单篇笔记。"
        }
        return "小红书页面未包含笔记数据：链接可能已失效，或分享的是主页/专题页而非笔记。"
    }

    private static func describeMissingNote(_ html: String, pageUrl: String) -> String {
        if pageUrl.contains("/404") || pageUrl.contains("/sec_") || html.contains("你访问的页面不见了") {
            return "小红书笔记不存在，或分享链接中的 xsec_token 已过期；请在小红书 App 内重新复制分享链接。"
        }
        if containsVerifyMarker(html) {
            return "小红书页面要求安全验证，请稍后重试，或在手机浏览器中打开分享链接。"
        }
        return "小红书未返回笔记内容：该笔记可能需要登录、为私密/已删除笔记，或分享链接已失效。请在小红书 App 内重新复制分享链接后重试。"
    }

    private static func containsVerifyMarker(_ html: String) -> Bool {
        verifyMarkers.contains { html.range(of: $0, options: .caseInsensitive) != nil }
    }

    /// Finds the note object across SSR generations:
    ///  1. 2026 layout: state.noteData.data.noteData;
    ///  2. legacy XHS-Downloader layout: state.note.noteDetailMap[noteId].note;
    ///  3. a bounded recursive search for an object carrying imageList plus note fields.
    private static func findNote(_ state: [String: Any], pageUrl: String) -> [String: Any]? {
        if let newLayout = state.dict("noteData")?.dict("data")?.dict("noteData"), looksLikeNote(newLayout) {
            return newLayout
        }
        if let dataLayout = state.dict("noteData")?.dict("data"), looksLikeNote(dataLayout) {
            return dataLayout
        }
        if let detailMap = state.dict("note")?.dict("noteDetailMap") {
            if let id = noteId.firstGroup(in: pageUrl) {
                let entry = detailMap.dict(id)
                if let candidate = entry?.dict("note") ?? entry, looksLikeNote(candidate) { return candidate }
            }
            for value in detailMap.values {
                guard let entry = value as? [String: Any] else { continue }
                let candidate = entry.dict("note") ?? entry
                if looksLikeNote(candidate) { return candidate }
            }
        }
        var visited = 0
        return findNoteRecursive(state, depth: 0, visited: &visited)
    }

    private static func findNoteRecursive(_ node: Any, depth: Int, visited: inout Int) -> [String: Any]? {
        if depth > 10 || visited > 6000 { return nil }
        visited += 1
        if let dictionary = node as? [String: Any] {
            if looksLikeNote(dictionary) { return dictionary }
            for value in dictionary.values {
                if let found = findNoteRecursive(value, depth: depth + 1, visited: &visited) { return found }
            }
        } else if let array = node as? [Any] {
            for value in array {
                if let found = findNoteRecursive(value, depth: depth + 1, visited: &visited) { return found }
            }
        }
        return nil
    }

    private static func looksLikeNote(_ object: [String: Any]) -> Bool {
        guard object.array("imageList") != nil else { return false }
        return object.hasValue("noteId") || object.hasValue("title") || object.hasValue("desc") || object.hasValue("video")
    }

    private static func extractTitle(_ note: [String: Any]) -> String {
        if let title = note.stringOrNull("title") { return title }
        if let desc = note.stringOrNull("desc") {
            for line in desc.components(separatedBy: .newlines) {
                let trimmed = line.trimmed
                if !trimmed.isEmpty { return trimmed }
            }
        }
        return "小红书笔记"
    }

    private static func extractAuthor(_ note: [String: Any]) -> String? {
        let user = note.dict("user")
        return user?.stringOrNull("nickName")
            ?? user?.stringOrNull("nickname")
            ?? user?.stringOrNull("name")
            ?? note.stringOrNull("nickname")
    }

    private static func imagePrimaryUrl(_ image: [String: Any]) -> String? {
        if let raw = image.stringOrNull("urlDefault"), let url = HtmlUtil.normalizeUrl(raw) { return url }
        if let raw = image.stringOrNull("url"), let url = HtmlUtil.normalizeUrl(raw) { return url }
        let infos = image.objects("infoList")
        if let detail = infos.first(where: { $0.stringOrNull("imageScene") == "H5_DTL" }),
           let raw = detail.stringOrNull("url"), let url = HtmlUtil.normalizeUrl(raw) {
            return url
        }
        for info in infos {
            if let raw = info.stringOrNull("url"), let url = HtmlUtil.normalizeUrl(raw) { return url }
        }
        if let raw = image.stringOrNull("urlPre"), let url = HtmlUtil.normalizeUrl(raw) { return url }
        if let raw = image.stringOrNull("urlMin"), let url = HtmlUtil.normalizeUrl(raw) { return url }
        return nil
    }

    private static func imageThumbnailUrl(_ image: [String: Any]) -> String? {
        let infos = image.objects("infoList")
        if let preview = infos.first(where: { $0.stringOrNull("imageScene") == "H5_PRV" }),
           let raw = preview.stringOrNull("url"), let url = HtmlUtil.normalizeUrl(raw) {
            return url
        }
        if let detail = infos.first(where: { $0.stringOrNull("imageScene") == "H5_DTL" }),
           let raw = detail.stringOrNull("url"), let url = HtmlUtil.normalizeUrl(raw) {
            return url
        }
        if let raw = image.stringOrNull("urlPre"), let url = HtmlUtil.normalizeUrl(raw) { return url }
        return imagePrimaryUrl(image)
    }

    private static func buildVideoItem(note: [String: Any], video: [String: Any]?, title: String) -> MediaItem? {
        guard let video, let choice = pickVideoChoice(video), let primary = choice.urls.first else { return nil }
        let cover = videoCoverUrl(note: note, video: video)
        return MediaItem(
            id: "xhs-video-1",
            platform: .xhs,
            type: .video,
            url: primary,
            backupUrls: Array(choice.urls.dropFirst()),
            thumbnailUrl: cover,
            nameHint: "\(title)_视频",
            sizeBytes: choice.sizeBytes,
            width: choice.width,
            height: choice.height,
            durationMs: choice.durationMs,
            fileExtension: "mp4",
            qualityLabel: choice.qualityLabel
        )
    }

    private static func pickVideoChoice(_ video: [String: Any]) -> StreamCandidate? {
        if let stream = video.dict("media")?.dict("stream") {
            for codec in streamCodecs {
                guard let array = stream.array(codec) else { continue }
                let candidates = array.objects().compactMap { candidateFromStream($0) }
                guard var best = candidates.first else { continue }
                let bestArea = Int64(best.width ?? 0) * Int64(best.height ?? 0)
                var bestAreaValue = bestArea
                for candidate in candidates.dropFirst() {
                    let area = Int64(candidate.width ?? 0) * Int64(candidate.height ?? 0)
                    if area > bestAreaValue
                        || (area == bestAreaValue && (candidate.sizeBytes ?? 0) > (best.sizeBytes ?? 0)) {
                        best = candidate
                        bestAreaValue = area
                    }
                }
                return best
            }
        }

        // Last resort used by some older notes: reconstruct the CDN URL from originVideoKey.
        if let originKey = video.dict("consumer")?.stringOrNull("originVideoKey"), !originKey.isEmpty {
            var trimmedKey = originKey
            while trimmedKey.hasPrefix("/") { trimmedKey.removeFirst() }
            let constructed = "https://sns-video-bd.xhscdn.com/" + trimmedKey
            if let url = HtmlUtil.normalizeUrl(originKey) ?? HtmlUtil.normalizeUrl(constructed) {
                return StreamCandidate(
                    urls: [url],
                    sizeBytes: nil,
                    width: video.intOrNull("width").flatMap { $0 > 0 ? $0 : nil },
                    height: video.intOrNull("height").flatMap { $0 > 0 ? $0 : nil },
                    durationMs: video.longOrNull("duration").flatMap { $0 > 0 ? $0 : nil },
                    qualityLabel: nil
                )
            }
        }
        return nil
    }

    private static func candidateFromStream(_ stream: [String: Any]) -> StreamCandidate? {
        let master = HtmlUtil.normalizeUrl(stream.stringOrNull("masterUrl"))
        var urls: [String] = []
        var seen = Set<String>()
        if let master, seen.insert(master).inserted { urls.append(master) }
        let backups = (stream.array("backupUrls")?.strings() ?? []).compactMap { HtmlUtil.normalizeUrl($0) }
        for backup in backups where seen.insert(backup).inserted { urls.append(backup) }
        guard !urls.isEmpty else { return nil }
        return StreamCandidate(
            urls: urls,
            sizeBytes: stream.longOrNull("size").flatMap { $0 > 0 ? $0 : nil },
            width: stream.intOrNull("width").flatMap { $0 > 0 ? $0 : nil },
            height: stream.intOrNull("height").flatMap { $0 > 0 ? $0 : nil },
            durationMs: stream.longOrNull("duration").flatMap { $0 > 0 ? $0 : nil },
            qualityLabel: stream.stringOrNull("streamDesc")
                ?? stream.stringOrNull("qualityType")
                ?? stream.stringOrNull("qualityDesc")
        )
    }

    private static func videoCoverUrl(note: [String: Any], video: [String: Any]) -> String? {
        if let firstImage = note.array("imageList")?.first as? [String: Any],
           let thumbnail = imageThumbnailUrl(firstImage) {
            return thumbnail
        }
        for key in ["image", "cover", "firstFrame"] {
            guard let object = video.dict(key) else { continue }
            let urls = object.strings("urlList") + object.strings("url_list")
            for raw in urls {
                if let url = HtmlUtil.normalizeUrl(raw) { return url }
            }
            if let raw = object.stringOrNull("url"), let url = HtmlUtil.normalizeUrl(raw) { return url }
        }
        return nil
    }

    private static func guessImageExtension(_ url: String) -> String {
        guard let group = imageExtRegex.first(in: url)?.group(1) else { return "jpg" }
        let lower = group.lowercased()
        return lower == "jpeg" ? "jpg" : lower
    }
}
