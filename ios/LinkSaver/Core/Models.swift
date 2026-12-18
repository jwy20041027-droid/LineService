import Foundation

/// The three share-link platforms supported by the app.
enum Platform: String, Codable, CaseIterable, Sendable {
    case wechat
    case xhs
    case douyin

    var displayName: String {
        switch self {
        case .wechat: return "微信公众号"
        case .xhs: return "小红书"
        case .douyin: return "抖音"
        }
    }

    var iconName: String {
        switch self {
        case .wechat: return "message.fill"
        case .xhs: return "book.closed.fill"
        case .douyin: return "music.note"
        }
    }
}

enum MediaType: String, Codable, Sendable {
    case image
    case video

    var label: String {
        switch self {
        case .image: return "图片"
        case .video: return "视频"
        }
    }

    var iconName: String {
        switch self {
        case .image: return "photo"
        case .video: return "video"
        }
    }
}

/// One downloadable image/video extracted from a shared page.
///
/// The fields mirror the Kotlin model used by the Android version so the two parsers
/// behave identically. `sizeBytes` is only what the page reported (never a guess).
struct MediaItem: Identifiable, Codable, Hashable, Sendable {
    let id: String
    let platform: Platform
    let type: MediaType
    let url: String
    let backupUrls: [String]
    let thumbnailUrl: String?
    let nameHint: String
    let sizeBytes: Int64?
    let width: Int?
    let height: Int?
    let durationMs: Int64?
    let fileExtension: String?
    let qualityLabel: String?

    init(
        id: String,
        platform: Platform,
        type: MediaType,
        url: String,
        backupUrls: [String] = [],
        thumbnailUrl: String? = nil,
        nameHint: String = "",
        sizeBytes: Int64? = nil,
        width: Int? = nil,
        height: Int? = nil,
        durationMs: Int64? = nil,
        fileExtension: String? = nil,
        qualityLabel: String? = nil
    ) {
        self.id = id
        self.platform = platform
        self.type = type
        self.url = url
        self.backupUrls = backupUrls
        self.thumbnailUrl = thumbnailUrl
        self.nameHint = nameHint
        self.sizeBytes = sizeBytes
        self.width = width
        self.height = height
        self.durationMs = durationMs
        self.fileExtension = fileExtension
        self.qualityLabel = qualityLabel
    }
}

struct ParsedMedia: Identifiable, Codable, Equatable, Sendable {
    var id: String { pageUrl + "|" + title }
    let platform: Platform
    let title: String
    let author: String?
    let pageUrl: String
    let items: [MediaItem]
    let warnings: [String]

    init(
        platform: Platform,
        title: String,
        author: String?,
        pageUrl: String,
        items: [MediaItem],
        warnings: [String] = []
    ) {
        self.platform = platform
        self.title = title
        self.author = author
        self.pageUrl = pageUrl
        self.items = items
        self.warnings = warnings
    }
}

struct LinkInfo: Equatable, Sendable {
    let platform: Platform
    let url: String
}

/// A user-facing, expected parsing failure (bad link, expired token, unsupported content...).
struct ParseError: LocalizedError, Equatable {
    let message: String

    init(_ message: String) {
        self.message = message
    }

    var errorDescription: String? { message }
}

/// A non-2xx HTTP response after redirects were followed.
struct HttpStatusError: LocalizedError, Equatable {
    let status: Int
    let url: String

    var errorDescription: String? { "HTTP \(status)" }
}

extension String {
    var trimmed: String {
        trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
