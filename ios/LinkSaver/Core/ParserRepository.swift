import Foundation

/// Picks the parser for a share link/text and turns low-level failures into readable Chinese messages.
///
/// The Kotlin version is also a small dispatcher; on iOS the platform check still lives in
/// LinkExtractor so share texts with passwords/noise are handled the same way as on Android.
enum ParserRepository {
    static func parse(url: String) async throws -> ParsedMedia {
        let trimmed = url.trimmed
        guard !trimmed.isEmpty else {
            throw ParseError("请先粘贴分享链接或分享文案。")
        }
        let links = LinkExtractor.findAll(trimmed)
        guard let supported = links.first else {
            throw ParseError("没有识别到支持的平台链接。支持微信公众号文章、小红书和抖音的分享链接。")
        }
        switch supported.platform {
        case .wechat:
            return try await WechatParser.parse(url: supported.url)
        case .xhs:
            return try await XhsParser.parse(url: supported.url)
        case .douyin:
            return try await DouyinParser.parse(url: supported.url)
        }
    }

    /// User-facing description for an error thrown while parsing.
    static func friendlyMessage(_ error: Error) -> String {
        if let parseError = error as? ParseError {
            return parseError.message
        }
        if let httpError = error as? HttpStatusError {
            switch httpError.status {
            case 403:
                return "服务器拒绝了请求（HTTP 403）。分享链接可能已过期，请重新获取后再试。"
            case 404:
                return "页面不存在或内容已被删除（HTTP 404）。"
            case 429:
                return "请求过于频繁（HTTP 429），请稍后再试。"
            default:
                return "服务器返回了错误（HTTP \(httpError.status)），请稍后重试。"
            }
        }
        let nsError = error as NSError
        if nsError.domain == NSURLErrorDomain {
            switch nsError.code {
            case NSURLErrorTimedOut:
                return "网络请求超时，请检查网络后重试。"
            case NSURLErrorNotConnectedToInternet, NSURLErrorNetworkConnectionLost, NSURLErrorDataNotAllowed:
                return "当前网络不可用，请检查网络连接后重试。"
            case NSURLErrorCannotFindHost, NSURLErrorCannotConnectToHost, NSURLErrorDNSLookupFailed:
                return "无法连接到服务器，请检查网络或稍后重试。"
            case NSURLErrorSecureConnectionFailed, NSURLErrorServerCertificateUntrusted, NSURLErrorServerCertificateHasBadDate:
                return "HTTPS 安全连接失败，请检查系统时间与网络环境。"
            default:
                break
            }
        }
        return "解析失败：\(error.localizedDescription)"
    }
}
