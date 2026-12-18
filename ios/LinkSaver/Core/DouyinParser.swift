import Foundation

/// Douyin share-page parser.
///
/// Reference: https://github.com/DLWangSan/douyin_parse
///
/// Trade-off note
/// --------------
/// douyin_parse resolves the short link, reads the server-rendered `_ROUTER_DATA` JSON from the
/// share page and swaps `playwm` for `play` in the video address to obtain a no-watermark MP4.
/// That logic is self-contained and needs no backend or login, so it is ported to local Swift:
///   - the short link is followed with normal HTTPS redirects;
///   - `window._ROUTER_DATA` is balanced-brace extracted and parsed with JSONSerialization;
///   - the aweme object is at `loaderData["video_<id>/page"].videoInfoRes.item_list[0]`,
///     or found by a bounded recursive search when Douyin renames the loader key;
///   - video URLs come from `video.play_addr.url_list` (playwm -> play) with `bit_rate` entries
///     as CDN backups, and an `aweme.snssdk.com/aweme/v1/play/` URL is built from `uri` if needed;
///   - image posts list every image in `images[]` (url_list + dimensions).
///
/// No Cookie/login is used; a page that requires verification produces a clear Chinese error.
enum DouyinParser {
    private static let awemeIdPatterns = [
        RxRegex("/(?:video|note)/(\\d{10,})", options: []),
        RxRegex("[?&](?:modal_id|aweme_id|item_id|item_ids|vid)=(\\d{10,})", options: [])
    ]
    private static let verifyMarkers = ["captcha", "verify", "验证码", "安全验证", "环境异常", "完成验证", "访问频繁"]
    private static let loaderResultKeys = ["videoInfoRes", "noteInfoRes", "awemeInfoRes"]
    private static let whitespaceRegex = RxRegex("\\s+", options: [])
    private static let pngRegex = RxRegex("\\.png(?:$|[?#~:])", options: [.caseInsensitive])
    private static let gifRegex = RxRegex("\\.gif(?:$|[?#~:])", options: [.caseInsensitive])

    static func parse(url: String) async throws -> ParsedMedia {
        let response = try await HttpClient.get(url, headers: RequestHeaders.forDouyinHtml())
        let html = response.text()
        if let parsed = try tryParseHtml(html, pageUrl: response.finalUrl) { return parsed }

        // www.douyin.com/video/<id> (or a link with modal_id) sometimes returns a page without
        // SSR data. The standard iesdouyin share endpoint still serves it to a mobile user agent.
        let id = extractAwemeId(response.finalUrl) ?? extractAwemeId(url)
        let alreadyOnShareEndpoint = response.finalUrl.contains("iesdouyin.com/share/")
        if let id, !alreadyOnShareEndpoint {
            let shareResponse = try await HttpClient.get(
                "https://www.iesdouyin.com/share/video/\(id)/",
                headers: RequestHeaders.forDouyinHtml()
            )
            if let parsed = try tryParseHtml(shareResponse.text(), pageUrl: shareResponse.finalUrl) { return parsed }
            throw ParseError(describeNoData(shareResponse.text(), pageUrl: shareResponse.finalUrl))
        }
        throw ParseError(describeNoData(html, pageUrl: response.finalUrl))
    }

    /// Parses one HTML document. Returns a ParsedMedia for a complete SSR payload, otherwise
    /// throws a ParseError explaining what was missing.
    static func parseHtml(_ html: String, pageUrl: String) throws -> ParsedMedia {
        if let parsed = try tryParseHtml(html, pageUrl: pageUrl) { return parsed }
        throw ParseError(describeNoData(html, pageUrl: pageUrl))
    }

    /// Returns nil only when the page has no usable SSR payload, so `parse` can try the standard
    /// share endpoint. A payload that contains a work with no downloadable media throws directly.
    private static func tryParseHtml(_ html: String, pageUrl: String) throws -> ParsedMedia? {
        guard let rawState = HtmlUtil.extractBalancedJson(html, marker: "window._ROUTER_DATA") else { return nil }
        guard let rootObject = try? JSONSerialization.jsonObject(with: Data(HtmlUtil.jsToJson(rawState).utf8)),
              let root = rootObject as? [String: Any],
              let aweme = findAweme(root) else { return nil }

        var title = aweme.stringOrNull("desc") ?? ""
        title = whitespaceRegex.replacingMatches(in: title, with: " ").trimmed
        if title.isEmpty { title = "抖音作品" }
        let author = aweme.dict("author")?.stringOrNull("nickname").flatMap { $0.isEmpty ? nil : $0 }

        var items: [MediaItem] = []
        let images = extractImages(aweme, title: title)
        if !images.isEmpty {
            items.append(contentsOf: images)
        } else if let video = extractVideo(aweme, title: title) {
            items.append(video)
        }
        if items.isEmpty {
            throw ParseError("该抖音作品没有可下载的图片或视频（可能是纯文字作品或受限制内容）。")
        }
        return ParsedMedia(
            platform: .douyin,
            title: title,
            author: author,
            pageUrl: pageUrl,
            items: items
        )
    }

    private static func extractAwemeId(_ url: String) -> String? {
        for pattern in awemeIdPatterns {
            if let id = pattern.firstGroup(in: url), !id.isEmpty { return id }
        }
        return nil
    }

    private static func findAweme(_ root: [String: Any]) -> [String: Any]? {
        let loaderData = root.dict("loaderData") ?? root
        for key in loaderData.keys {
            guard let page = loaderData.dict(key) else { continue }
            for resultKey in loaderResultKeys {
                guard let itemList = page.dict(resultKey)?.array("item_list") else { continue }
                for rawItem in itemList {
                    if let item = rawItem as? [String: Any], isAweme(item) { return item }
                }
            }
        }
        var visited = 0
        return findAwemeRecursive(loaderData, depth: 0, visited: &visited)
    }

    private static func findAwemeRecursive(_ node: Any, depth: Int, visited: inout Int) -> [String: Any]? {
        if depth > 12 || visited > 8000 { return nil }
        visited += 1
        if let dictionary = node as? [String: Any] {
            if isAweme(dictionary) { return dictionary }
            for value in dictionary.values {
                if let found = findAwemeRecursive(value, depth: depth + 1, visited: &visited) { return found }
            }
        } else if let array = node as? [Any] {
            for value in array {
                if let found = findAwemeRecursive(value, depth: depth + 1, visited: &visited) { return found }
            }
        }
        return nil
    }

    private static func isAweme(_ object: [String: Any]) -> Bool {
        (object.hasValue("aweme_id") || object.hasValue("awemeId"))
            && (object.hasValue("video") || object.hasValue("images"))
    }

    private static func extractImages(_ aweme: [String: Any], title: String) -> [MediaItem] {
        guard let images = aweme.array("images") else { return [] }
        var seen = Set<String>()
        var items: [MediaItem] = []
        for rawImage in images {
            guard let image = rawImage as? [String: Any] else { continue }
            var urls: [String] = []
            var localSeen = Set<String>()
            for raw in image.strings("url_list") {
                guard let url = HtmlUtil.normalizeUrl(raw), localSeen.insert(url).inserted else { continue }
                urls.append(url)
            }
            guard let primary = urls.first, seen.insert(primary).inserted else { continue }
            let index = items.count + 1
            items.append(
                MediaItem(
                    id: "douyin-img-\(index)",
                    platform: .douyin,
                    type: .image,
                    url: primary,
                    backupUrls: Array(urls.dropFirst()),
                    thumbnailUrl: primary,
                    nameHint: "\(title)_图\(index)",
                    width: image.intOrNull("width").flatMap { $0 > 0 ? $0 : nil },
                    height: image.intOrNull("height").flatMap { $0 > 0 ? $0 : nil },
                    fileExtension: guessImageExtension(primary)
                )
            )
        }
        return items
    }

    private static func extractVideo(_ aweme: [String: Any], title: String) -> MediaItem? {
        guard let video = aweme.dict("video") else { return nil }
        let defaultAddr = video.dict("play_addr")
        var candidates: [(addr: [String: Any], urls: [String])] = []
        if let defaultAddr {
            let urls = playUrls(defaultAddr)
            if !urls.isEmpty { candidates.append((defaultAddr, urls)) }
        }
        if let bitRates = video.array("bit_rate") {
            for rawBitRate in bitRates {
                guard let bitRate = rawBitRate as? [String: Any], let addr = bitRate.dict("play_addr") else { continue }
                let urls = playUrls(addr)
                if !urls.isEmpty { candidates.append((addr, urls)) }
            }
        }
        guard let first = candidates.first, let primary = first.urls.first else { return nil }

        let primaryAddr = first.addr
        var backups: [String] = []
        var seen = Set<String>([primary])
        for candidate in candidates {
            for url in candidate.urls where seen.insert(url).inserted {
                backups.append(url)
            }
        }

        let cover = coverUrl(video)
        let size = primaryAddr.longOrNull("data_size").flatMap { $0 > 0 ? $0 : nil }
            ?? defaultAddr?.longOrNull("data_size").flatMap { $0 > 0 ? $0 : nil }
        let width = video.intOrNull("width").flatMap { $0 > 0 ? $0 : nil }
            ?? primaryAddr.intOrNull("width").flatMap { $0 > 0 ? $0 : nil }
        let height = video.intOrNull("height").flatMap { $0 > 0 ? $0 : nil }
            ?? primaryAddr.intOrNull("height").flatMap { $0 > 0 ? $0 : nil }
        return MediaItem(
            id: "douyin-video-1",
            platform: .douyin,
            type: .video,
            url: primary,
            backupUrls: backups,
            thumbnailUrl: cover,
            nameHint: "\(title)_视频",
            sizeBytes: size,
            width: width,
            height: height,
            durationMs: video.longOrNull("duration").flatMap { $0 > 0 ? $0 : nil },
            fileExtension: "mp4"
        )
    }

    private static func playUrls(_ addr: [String: Any]?) -> [String] {
        guard let addr else { return [] }
        var urls: [String] = []
        var seen = Set<String>()
        for raw in addr.strings("url_list") {
            guard let normalized = HtmlUtil.normalizeUrl(raw) else { continue }
            // Removing the watermark is what changing playwm -> play accomplishes.
            let clean = normalized.replacingOccurrences(of: "playwm", with: "play")
            if seen.insert(clean).inserted { urls.append(clean) }
        }
        if !urls.isEmpty { return urls }
        guard let uri = addr.stringOrNull("uri") else { return [] }
        let constructed = "https://aweme.snssdk.com/aweme/v1/play/?video_id=\(uri)&ratio=1080p&line=0"
        return HtmlUtil.normalizeUrl(constructed).map { [$0] } ?? []
    }

    private static func coverUrl(_ video: [String: Any]) -> String? {
        for key in ["cover", "origin_cover", "dynamic_cover"] {
            guard let cover = video.dict(key) else { continue }
            for raw in cover.strings("url_list") {
                if let url = HtmlUtil.normalizeUrl(raw) { return url }
            }
        }
        if let thumbs = video.array("big_thumbs") {
            for rawThumb in thumbs {
                guard let thumb = rawThumb as? [String: Any] else { continue }
                for raw in thumb.strings("url_list") {
                    if let url = HtmlUtil.normalizeUrl(raw) { return url }
                }
            }
        }
        return nil
    }

    private static func describeNoData(_ html: String, pageUrl: String) -> String {
        if verifyMarkers.contains(where: { html.range(of: $0, options: .caseInsensitive) != nil }) {
            return "抖音页面要求验证码/登录验证，请稍后重试，或在手机浏览器中打开分享链接后再试。"
        }
        if extractAwemeId(pageUrl) == nil {
            return "抖音分享短链可能已失效，或落地页不是作品页面；请重新复制抖音分享链接。"
        }
        return "未能从抖音页面提取作品数据：作品可能已删除、设为私密，或页面结构已发生变化。"
    }

    private static func guessImageExtension(_ url: String) -> String {
        let lower = url.lowercased()
        if lower.contains("webp") { return "webp" }
        if pngRegex.contains(in: lower) { return "png" }
        if gifRegex.contains(in: lower) { return "gif" }
        return "jpg"
    }
}
