import Foundation

/// Finds the first supported platform URL inside arbitrary share text.
///
/// Share texts look like:
///   7.87 复制打开抖音，看看【xxx的作品】... https://v.douyin.com/nWzAJk8H0-E/ 08/12 ...
///   微信公众号文章链接 https://mp.weixin.qq.com/s/xxxx
///   【标题 - 小红书】 http://xhslink.com/o/xxxx，复制本条信息...
///
/// Only the URL is needed; full-width punctuation, quotes and trailing Chinese text are not
/// part of the URL. Scheme-less share domains are also accepted and upgraded to HTTPS.
enum LinkExtractor {
    private static let urlChars = "[A-Za-z0-9\\-._~:/?#\\[\\]@!$&'()*+,;=%]"
    private static let urlRegex = RxRegex("https?://\(urlChars)+", options: [.caseInsensitive])
    private static let bareUrlRegex = RxRegex(
        "(?i)(?<![A-Za-z0-9@./-])(?:[A-Za-z0-9-]+\\.)*(?:mp\\.weixin\\.qq\\.com|xiaohongshu\\.com|xhslink\\.com|xhslink\\.cn|douyin\\.com|iesdouyin\\.com)/\(urlChars)*",
        options: []
    )
    private static let trailing = Set(".,;:!?)]}>，。；：！？、）】》」』\"'")
    private static let zeroWidthRegex = RxRegex("[\\u200B\\uFEFF\\u200C]", options: [])

    private struct Candidate {
        let start: Int
        let end: Int
        let url: String
    }

    /// Returns the first supported link in `text`, or nil when none is present.
    static func find(_ text: String) -> LinkInfo? {
        for candidate in candidates(text) {
            guard let platform = classify(candidate.url) else { continue }
            return LinkInfo(platform: platform, url: candidate.url)
        }
        return nil
    }

    static func findUrl(_ text: String) -> String? {
        find(text)?.url
    }

    /// True when `text` appears to contain any supported platform link.
    static func hasSupportedLink(_ text: String) -> Bool {
        find(text) != nil
    }

    /// Lists every supported, de-duplicated URL found in `text`, in order of appearance.
    static func findAll(_ text: String) -> [LinkInfo] {
        var result: [LinkInfo] = []
        var seen = Set<String>()
        for candidate in candidates(text) {
            guard let platform = classify(candidate.url) else { continue }
            if seen.insert(candidate.url).inserted {
                result.append(LinkInfo(platform: platform, url: candidate.url))
            }
        }
        return result
    }

    private static func candidates(_ text: String) -> [Candidate] {
        let normalized = zeroWidthRegex.replacingMatches(in: text, with: "")
        var schemeCandidates: [Candidate] = []
        var schemeRanges: [NSRange] = []

        for match in urlRegex.matches(in: normalized) {
            guard let raw = match.group(0), let cleaned = cleanCandidate(raw) else { continue }
            let range = match.range
            schemeCandidates.append(Candidate(start: range.location, end: range.location + range.length, url: cleaned))
            schemeRanges.append(range)
        }

        var all = schemeCandidates
        for match in bareUrlRegex.matches(in: normalized) {
            let range = match.range
            let end = range.location + range.length
            if schemeRanges.contains(where: { range.location >= $0.location && end <= $0.location + $0.length }) {
                continue
            }
            guard let raw = match.group(0), let cleaned = cleanCandidate("https://" + raw) else { continue }
            all.append(Candidate(start: range.location, end: end, url: cleaned))
        }

        all.sort { $0.start < $1.start }
        var result: [Candidate] = []
        var seen = Set<String>()
        for candidate in all where seen.insert(candidate.url).inserted {
            result.append(candidate)
        }
        return result
    }

    private static func cleanCandidate(_ raw: String) -> String? {
        var value = raw.trimmed
        guard !value.isEmpty else { return nil }
        while let last = value.last, trailing.contains(last) {
            value.removeLast()
        }
        // Remove unmatched trailing ')' left over from markdown links like [text](url).
        while value.hasSuffix(")"), value.filter({ $0 == ")" }).count > value.filter({ $0 == "(" }).count {
            value.removeLast()
        }
        guard let normalized = HtmlUtil.normalizeUrl(value) else { return nil }
        value = normalized
        while let last = value.last, trailing.contains(last) {
            value.removeLast()
        }
        return value
    }

    private static func classify(_ url: String) -> Platform? {
        guard let host = HtmlUtil.hostOf(url) else { return nil }
        if HtmlUtil.hostMatches(host, "mp.weixin.qq.com") { return .wechat }
        if HtmlUtil.hostMatches(host, "xhslink.com") || HtmlUtil.hostMatches(host, "xhslink.cn")
            || HtmlUtil.hostMatches(host, "xiaohongshu.com") {
            return .xhs
        }
        if HtmlUtil.hostMatches(host, "douyin.com") || HtmlUtil.hostMatches(host, "iesdouyin.com") {
            return .douyin
        }
        return nil
    }
}
