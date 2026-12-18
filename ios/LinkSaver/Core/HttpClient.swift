import Foundation

/// Minimal async HTTP client used by the parsers.
///
/// iOS provides URLSession, so the Android version's HttpURLConnection/OkHttp trade-off does
/// not apply here. Redirects are still followed manually (with HTTP upgraded to HTTPS) so the
/// final URL and errors match the Android implementation exactly.
enum HttpClient {
    // Desktop UA: WeChat article pages return the complete article (including videos) to it.
    static let uaDesktop = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    // iOS UA: used for Douyin/XHS share pages and as the default UA on iOS.
    static let uaIOS = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.6 Mobile/15E148 Safari/604.1"

    private static let maxHtmlBytes = 24 * 1024 * 1024
    private static let defaultTimeoutMs = 20_000

    static func get(
        _ url: String,
        headers: [String: String] = [:],
        maxRedirects: Int = 8,
        timeoutMs: Int = defaultTimeoutMs
    ) async throws -> HttpResponse {
        var current = url
        var redirects = 0

        while true {
            guard let requestURL = URL(string: current) else {
                throw ParseError("链接格式无效")
            }
            guard let scheme = requestURL.scheme?.lowercased(), scheme == "https" || scheme == "http" else {
                throw ParseError("不支持的链接协议")
            }
            var request = URLRequest(url: requestURL, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: Double(timeoutMs) / 1000.0)
            request.httpMethod = "GET"
            applyDefaultHeaders(to: &request, provided: headers)

            let configuration = URLSessionConfiguration.ephemeral
            configuration.timeoutIntervalForRequest = Double(timeoutMs) / 1000.0
            configuration.timeoutIntervalForResource = Double(timeoutMs) / 1000.0 * 2
            configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
            configuration.httpCookieStorage = nil
            configuration.httpShouldSetCookies = false
            let blocker = RedirectBlocker()
            let session = URLSession(configuration: configuration, delegate: blocker, delegateQueue: nil)
            defer { session.finishTasksAndInvalidate() }

            let data: Data
            let response: URLResponse
            do {
                (data, response) = try await session.data(for: request)
            } catch {
                throw error
            }
            guard let http = response as? HTTPURLResponse else {
                throw ParseError("服务器返回了无法识别的响应")
            }
            let status = http.statusCode
            let location = http.value(forHTTPHeaderField: "Location")

            if (300..<400).contains(status), status != 304, let location, !location.trimmed.isEmpty {
                if redirects >= maxRedirects { throw ParseError("重定向次数过多") }
                let cleaned = location.trimmed.replacingOccurrences(of: " ", with: "%20")
                guard let base = URL(string: current),
                      let resolved = URL(string: cleaned, relativeTo: base)?.absoluteURL else {
                    throw ParseError("服务器返回了无效的跳转地址")
                }
                var next = resolved
                if next.scheme?.lowercased() == "http", var components = URLComponents(url: next, resolvingAgainstBaseURL: false) {
                    components.scheme = "https"
                    if let https = components.url { next = https }
                }
                current = next.absoluteString
                redirects += 1
                continue
            }

            if !(200..<300).contains(status) {
                throw HttpStatusError(status: status, url: current)
            }
            if data.count > maxHtmlBytes {
                throw ParseError("服务器响应内容过大")
            }
            return HttpResponse(
                finalUrl: current,
                status: status,
                body: data,
                contentType: http.value(forHTTPHeaderField: "Content-Type")
            )
        }
    }

    private static func applyDefaultHeaders(to request: inout URLRequest, provided: [String: String]) {
        let lower = Set(provided.keys.map { $0.lowercased() })
        if !lower.contains("user-agent") { request.setValue(uaIOS, forHTTPHeaderField: "User-Agent") }
        if !lower.contains("accept") { request.setValue("*/*", forHTTPHeaderField: "Accept") }
        if !lower.contains("accept-language") { request.setValue("zh-CN,zh;q=0.9,en;q=0.8", forHTTPHeaderField: "Accept-Language") }
        if !lower.contains("connection") { request.setValue("close", forHTTPHeaderField: "Connection") }
        for (key, value) in provided {
            request.setValue(value, forHTTPHeaderField: key)
        }
    }
}

struct HttpResponse {
    let finalUrl: String
    let status: Int
    let body: Data
    let contentType: String?

    func text() -> String {
        String(data: body, encoding: .utf8) ?? String(decoding: body, as: UTF8.self)
    }
}

/// Blocks URLSession's automatic redirect handling so HttpClient can follow each hop itself,
/// preserve the chosen headers, upgrade HTTP targets to HTTPS and report the final URL.
private final class RedirectBlocker: NSObject, URLSessionTaskDelegate {
    func urlSession(
        _ session: URLSession,
        task: URLSessionTask,
        willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest,
        completionHandler: @escaping (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }
}
