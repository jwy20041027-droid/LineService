import Foundation

/// Per-platform request headers. Page requests use the user agent that was verified to return
/// server-rendered content; media requests add a platform Referer to avoid hotlink protection.
enum RequestHeaders {
    static func forWechatHtml() -> [String: String] {
        [
            "User-Agent": HttpClient.uaDesktop,
            "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Referer": "https://mp.weixin.qq.com/"
        ]
    }

    static func forXhsHtml() -> [String: String] {
        [
            "User-Agent": HttpClient.uaIOS,
            "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Referer": "https://www.xiaohongshu.com/"
        ]
    }

    static func forDouyinHtml() -> [String: String] {
        [
            "User-Agent": HttpClient.uaIOS,
            "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Referer": "https://www.douyin.com/"
        ]
    }

    static func forMedia(_ platform: Platform) -> [String: String] {
        let referer: String
        switch platform {
        case .wechat: referer = "https://mp.weixin.qq.com/"
        case .xhs: referer = "https://www.xiaohongshu.com/"
        case .douyin: referer = "https://www.douyin.com/"
        }
        return [
            "User-Agent": HttpClient.uaIOS,
            "Accept": "*/*",
            "Referer": referer
        ]
    }
}
