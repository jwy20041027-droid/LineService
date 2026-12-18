import Foundation

/// A successful parse, shown on the "解析记录" segment of the History tab.
struct ParseHistoryEntry: Codable, Identifiable, Equatable {
    let id: String
    let platform: Platform
    let title: String
    let author: String?
    let pageUrl: String
    let itemCount: Int
    let imageCount: Int
    let videoCount: Int
    let firstItemId: String?
    let firstItemType: MediaType?
    let firstItemUrl: String?
    let firstThumbnailUrl: String?
    let firstItemNameHint: String?
    let createdAt: Date
}

/// One file download attempt (success or failure), shown on the "下载记录" segment.
struct DownloadHistoryEntry: Codable, Identifiable, Equatable {
    let id: String
    let mediaId: String
    let platform: Platform
    let itemType: MediaType
    let pageTitle: String
    let itemNameHint: String
    let pageUrl: String
    let status: String
    let location: String?
    let sizeBytes: Int64?
    let message: String?
    let createdAt: Date
}

/// UserDefaults-backed history. Only metadata is stored; media itself lives in the Photos library.
enum HistoryStore {
    private static let parseKey = "linksaver.history.parse.v1"
    private static let downloadKey = "linksaver.history.download.v1"

    static func loadParseEntries() -> [ParseHistoryEntry] {
        guard let data = UserDefaults.standard.data(forKey: parseKey),
              let entries = try? JSONDecoder().decode([ParseHistoryEntry].self, from: data) else {
            return []
        }
        return entries.sorted { $0.createdAt > $1.createdAt }
    }

    static func saveParseEntries(_ entries: [ParseHistoryEntry]) {
        guard let data = try? JSONEncoder().encode(entries) else { return }
        UserDefaults.standard.set(data, forKey: parseKey)
    }

    static func loadDownloadEntries() -> [DownloadHistoryEntry] {
        guard let data = UserDefaults.standard.data(forKey: downloadKey),
              let entries = try? JSONDecoder().decode([DownloadHistoryEntry].self, from: data) else {
            return []
        }
        return entries.sorted { $0.createdAt > $1.createdAt }
    }

    static func saveDownloadEntries(_ entries: [DownloadHistoryEntry]) {
        guard let data = try? JSONEncoder().encode(entries) else { return }
        UserDefaults.standard.set(data, forKey: downloadKey)
    }

    static func makeParseEntry(from parsed: ParsedMedia) -> ParseHistoryEntry {
        let first = parsed.items.first
        return ParseHistoryEntry(
            id: UUID().uuidString,
            platform: parsed.platform,
            title: parsed.title,
            author: parsed.author,
            pageUrl: parsed.pageUrl,
            itemCount: parsed.items.count,
            imageCount: parsed.items.filter { $0.type == .image }.count,
            videoCount: parsed.items.filter { $0.type == .video }.count,
            firstItemId: first?.id,
            firstItemType: first?.type,
            firstItemUrl: first?.url,
            firstThumbnailUrl: first?.thumbnailUrl,
            firstItemNameHint: first?.nameHint,
            createdAt: Date()
        )
    }
}
