import Foundation
import SwiftUI
import Combine

/// Per-item download state shown on each media row.
enum DownloadState: Equatable {
    case queued
    case downloading(downloaded: Int64, total: Int64?)
    case success(location: String, bytes: Int64)
    case failed(message: String)
}

/// A tiny async semaphore so at most two files download at once (matching the Android app).
actor AsyncSemaphore {
    private var available: Int
    private var waiters: [CheckedContinuation<Void, Never>] = []

    init(_ permits: Int) {
        available = max(0, permits)
    }

    func wait() async {
        if available > 0 {
            available -= 1
            return
        }
        await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
            waiters.append(continuation)
        }
    }

    func signal() {
        if waiters.isEmpty {
            available += 1
        } else {
            let next = waiters.removeFirst()
            next.resume()
        }
    }
}

/// App-wide state and actions. Mirrors the Android MainViewModel: parse a share link, keep the
/// selection, download selected items with progress/retry, persist history and settings.
@MainActor
final class AppViewModel: ObservableObject {
    @Published var selectedTab: Int = 0
    @Published var input: String = ""
    @Published var parsing: Bool = false
    @Published var result: ParsedMedia?
    @Published var parseError: String?
    @Published var selectedIDs: Set<String> = []
    @Published var downloads: [String: DownloadState] = [:]
    @Published var parseHistory: [ParseHistoryEntry] = []
    @Published var downloadHistory: [DownloadHistoryEntry] = []
    @Published var showPermissionAlert: Bool = false

    @Published var settings: AppSettings {
        didSet {
            if settings != oldValue {
                SettingsStore.save(settings)
            }
        }
    }

    private var parseTask: Task<Void, Never>?
    private var parseRequestID = UUID()
    private let photoSaver = PhotoLibrarySaver.shared

    init() {
        settings = SettingsStore.load()
        parseHistory = HistoryStore.loadParseEntries()
        downloadHistory = HistoryStore.loadDownloadEntries()
    }

    // MARK: - Derived state

    /// Platform recognized in the current input, used for the live "识别为…" badge.
    var detectedLink: LinkInfo? {
        LinkExtractor.find(input)
    }

    var items: [MediaItem] {
        result?.items ?? []
    }

    var selectedItems: [MediaItem] {
        items.filter { selectedIDs.contains($0.id) }
    }

    var selectedCount: Int {
        selectedItems.count
    }

    var allSelected: Bool {
        let all = items
        return !all.isEmpty && all.allSatisfy { selectedIDs.contains($0.id) }
    }

    var activeDownloadCount: Int {
        downloads.values.filter { state in
            switch state {
            case .queued, .downloading: return true
            case .success, .failed: return false
            }
        }.count
    }

    var hasFailedDownloads: Bool {
        downloads.values.contains { state in
            if case .failed = state { return true }
            return false
        }
    }

    // MARK: - Parsing

    func parse() {
        parseTask?.cancel()
        let query = input.trimmed
        guard !query.isEmpty else {
            parseError = "请先粘贴分享链接或分享文案。"
            return
        }
        guard LinkExtractor.find(query) != nil else {
            parseError = "没有识别到支持的平台链接。支持微信公众号文章、小红书和抖音的分享链接。"
            result = nil
            selectedIDs = []
            downloads = [:]
            return
        }

        let requestID = UUID()
        parseRequestID = requestID
        parsing = true
        parseError = nil
        result = nil
        selectedIDs = []
        downloads = [:]

        parseTask = Task { [weak self] in
            do {
                let parsed = try await ParserRepository.parse(url: query)
                guard !Task.isCancelled, let self, self.parseRequestID == requestID else { return }
                self.applyParsedResult(parsed)
                self.parsing = false
            } catch {
                guard !Task.isCancelled, let self, self.parseRequestID == requestID else { return }
                self.parseError = ParserRepository.friendlyMessage(error)
                self.parsing = false
            }
        }
    }

    private func applyParsedResult(_ parsed: ParsedMedia) {
        result = parsed
        selectedIDs = Set(parsed.items.map { $0.id })
        downloads = [:]

        let entry = HistoryStore.makeParseEntry(from: parsed)
        parseHistory.removeAll { $0.pageUrl == entry.pageUrl && $0.title == entry.title }
        parseHistory.insert(entry, at: 0)
        if parseHistory.count > 60 {
            parseHistory = Array(parseHistory.prefix(60))
        }
        HistoryStore.saveParseEntries(parseHistory)
    }

    func clearInput() {
        input = ""
        parseError = nil
    }

    // MARK: - Selection

    func toggleSelection(_ id: String) {
        if selectedIDs.contains(id) {
            selectedIDs.remove(id)
        } else {
            selectedIDs.insert(id)
        }
    }

    func setAllSelected(_ selected: Bool) {
        guard let result else { return }
        selectedIDs = selected ? Set(result.items.map { $0.id }) : []
    }

    // MARK: - Downloading

    func downloadSelected() {
        guard let result else { return }
        // Items already queued/downloading keep their task; re-adding them would reset their
        // progress and could write the same media to Photos twice.
        let chosen = result.items.filter { item in
            guard selectedIDs.contains(item.id) else { return false }
            switch downloads[item.id] {
            case .queued, .downloading: return false
            default: return true
            }
        }
        guard !chosen.isEmpty else { return }
        Task { [weak self] in
            await self?.download(chosen, result: result)
        }
    }

    func retryDownload(_ item: MediaItem) {
        guard let result else { return }
        Task { [weak self] in
            await self?.download([item], result: result)
        }
    }

    func retryFailed() {
        guard let result else { return }
        let failedItems = result.items.filter { item in
            if case .failed = downloads[item.id] { return true }
            return false
        }
        guard !failedItems.isEmpty else { return }
        Task { [weak self] in
            await self?.download(failedItems, result: result)
        }
    }

    /// Runs a batch with at most two simultaneous downloads. Permission and album creation
    /// happen once up front so every item in the batch shares the same outcome handling.
    private func download(_ batch: [MediaItem], result: ParsedMedia) async {
        for item in batch {
            downloads[item.id] = .queued
        }

        let status = await photoSaver.requestAuthorizationIfNeeded()
        guard status == .authorized || status == .limited else {
            showPermissionAlert = true
            let message = PhotoSaveError.denied.errorDescription ?? "没有相册写入权限。"
            for item in batch {
                downloads[item.id] = .failed(message: message)
                recordDownload(item, result: result, status: "failed", location: nil, sizeBytes: nil, message: message)
            }
            return
        }

        let album = SettingsStore.normalizeAlbumName(settings.albumName)
        do {
            try await photoSaver.ensureAlbum(named: album)
        } catch {
            let message = MediaDownloader.friendlyMessage(error)
            for item in batch {
                downloads[item.id] = .failed(message: message)
                recordDownload(item, result: result, status: "failed", location: nil, sizeBytes: nil, message: message)
            }
            return
        }

        let gate = AsyncSemaphore(2)
        await withTaskGroup(of: Void.self) { group in
            for item in batch {
                group.addTask { [weak self] in
                    await gate.wait()
                    await self?.downloadOne(item, result: result, album: album)
                    await gate.signal()
                }
            }
            await group.waitForAll()
        }
    }

    /// Tries the primary URL and then each CDN backup URL for download failures. A failure while
    /// writing Photos (for example revoked permission) is not retried with another URL.
    private func downloadOne(_ item: MediaItem, result: ParsedMedia, album: String) async {
        downloads[item.id] = .downloading(downloaded: 0, total: item.sizeBytes)
        var lastMessage = "下载失败，请重试。"
        let urls = [item.url] + item.backupUrls

        for url in urls {
            do {
                let file = try await MediaDownloader.download(
                    url: url,
                    platform: item.platform,
                    fileExtension: item.fileExtension ?? "bin",
                    onProgress: { [weak self] downloaded, total in
                        Task { @MainActor in
                            guard let self else { return }
                            if case .downloading = self.downloads[item.id] {
                                self.downloads[item.id] = .downloading(
                                    downloaded: downloaded,
                                    total: total ?? item.sizeBytes
                                )
                            }
                        }
                    }
                )

                do {
                    let location = try await photoSaver.save(
                        fileURL: file.fileURL,
                        mediaType: item.type,
                        albumName: album
                    )
                    try? FileManager.default.removeItem(at: file.fileURL)
                    downloads[item.id] = .success(location: location, bytes: file.bytes)
                    recordDownload(
                        item,
                        result: result,
                        status: "success",
                        location: location,
                        sizeBytes: file.bytes,
                        message: nil
                    )
                } catch {
                    try? FileManager.default.removeItem(at: file.fileURL)
                    let message = MediaDownloader.friendlyMessage(error)
                    downloads[item.id] = .failed(message: message)
                    recordDownload(item, result: result, status: "failed", location: nil, sizeBytes: nil, message: message)
                }
                return
            } catch {
                lastMessage = MediaDownloader.friendlyMessage(error)
            }
        }

        downloads[item.id] = .failed(message: lastMessage)
        recordDownload(item, result: result, status: "failed", location: nil, sizeBytes: nil, message: lastMessage)
    }

    private func recordDownload(
        _ item: MediaItem,
        result: ParsedMedia,
        status: String,
        location: String?,
        sizeBytes: Int64?,
        message: String?
    ) {
        let entry = DownloadHistoryEntry(
            id: UUID().uuidString,
            mediaId: item.id,
            platform: item.platform,
            itemType: item.type,
            pageTitle: result.title,
            itemNameHint: item.nameHint,
            pageUrl: result.pageUrl,
            status: status,
            location: location,
            sizeBytes: sizeBytes,
            message: message,
            createdAt: Date()
        )
        downloadHistory.insert(entry, at: 0)
        if downloadHistory.count > 120 {
            downloadHistory = Array(downloadHistory.prefix(120))
        }
        HistoryStore.saveDownloadEntries(downloadHistory)
    }

    // MARK: - History actions

    func reparseHistoryEntry(_ entry: ParseHistoryEntry) {
        input = entry.pageUrl
        selectedTab = 0
        parse()
    }

    func deleteParseHistoryEntry(_ entry: ParseHistoryEntry) {
        parseHistory.removeAll { $0.id == entry.id }
        HistoryStore.saveParseEntries(parseHistory)
    }

    func deleteDownloadHistoryEntry(_ entry: DownloadHistoryEntry) {
        downloadHistory.removeAll { $0.id == entry.id }
        HistoryStore.saveDownloadEntries(downloadHistory)
    }

    func clearParseHistory() {
        parseHistory = []
        HistoryStore.saveParseEntries([])
    }

    func clearDownloadHistory() {
        downloadHistory = []
        HistoryStore.saveDownloadEntries([])
    }

    // MARK: - Settings

    func setThemeMode(_ mode: ThemeMode) {
        settings.themeMode = mode
    }

    /// Returns the normalized album name that was actually stored, so the Settings field can
    /// show the user what will be used when the input contained forbidden characters.
    @discardableResult
    func setAlbumName(_ raw: String) -> String {
        let name = SettingsStore.normalizeAlbumName(raw)
        settings.albumName = name
        return name
    }

    func resetAlbumName() {
        settings.albumName = AppSettings.defaultAlbumName
    }
}
