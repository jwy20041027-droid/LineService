import Foundation

/// A file downloaded to the app's temporary directory, ready to be added to Photos.
struct DownloadedFile {
    let fileURL: URL
    let bytes: Int64
    let contentType: String
}

enum DownloadError: LocalizedError, Equatable {
    case invalidURL
    case invalidResponse
    case badStatus(Int)
    case invalidContent(String)
    case emptyFile
    case tooLarge
    case saveFailed(String)

    var errorDescription: String? {
        switch self {
        case .invalidURL:
            return "下载地址无效。"
        case .invalidResponse:
            return "服务器返回了无法识别的响应。"
        case .badStatus(let status):
            if status == 403 {
                return "服务器拒绝了下载请求（HTTP 403）。资源地址可能已过期，请重新解析后再试。"
            }
            if status == 404 {
                return "资源不存在或已失效（HTTP 404）。"
            }
            return "下载失败：服务器返回 HTTP \(status)。"
        case .invalidContent(let type):
            return "返回的内容不是图片或视频（\(type)），可能链接已失效或需要验证。"
        case .emptyFile:
            return "下载完成但文件为空，请重试。"
        case .tooLarge:
            return "文件超过 512 MB，应用暂不支持保存这么大的文件。"
        case .saveFailed(let message):
            return "临时文件写入失败：\(message)"
        }
    }
}

/// Downloads one media URL to a temporary file while reporting byte progress.
///
/// Why this is local (not a server): all three platforms publish direct image/video URLs.
/// On iOS, Photos is written through PHPhotoLibrary after the bytes are on disk; a
/// URLSessionDownloadTask keeps memory low even for large videos and gives precise progress.
enum MediaDownloader {
    static let maxBytes: Int64 = 512 * 1024 * 1024

    static func download(
        url: String,
        platform: Platform,
        fileExtension: String,
        onProgress: @escaping (Int64, Int64?) -> Void
    ) async throws -> DownloadedFile {
        let downloader = FileDownloader()
        return try await downloader.download(
            url: url,
            headers: RequestHeaders.forMedia(platform),
            fileExtension: fileExtension,
            onProgress: onProgress
        )
    }

    static func friendlyMessage(_ error: Error) -> String {
        if let downloadError = error as? DownloadError {
            return downloadError.errorDescription ?? "下载失败，请重试。"
        }
        if let photoError = error as? PhotoSaveError {
            return photoError.errorDescription ?? "保存到相册失败，请重试。"
        }
        let nsError = error as NSError
        if nsError.domain == NSURLErrorDomain {
            switch nsError.code {
            case NSURLErrorTimedOut:
                return "下载超时，请检查网络后重试。"
            case NSURLErrorNotConnectedToInternet, NSURLErrorNetworkConnectionLost, NSURLErrorDataNotAllowed:
                return "网络不可用，下载已中断。请检查网络后重试。"
            case NSURLErrorCannotFindHost, NSURLErrorCannotConnectToHost, NSURLErrorDNSLookupFailed:
                return "无法连接到资源服务器，请稍后重试。"
            case NSURLErrorCancelled:
                return "下载已取消。"
            default:
                break
            }
        }
        return "下载失败：\(error.localizedDescription)"
    }
}

/// One download task. URLSession's delegate queue keeps the callbacks off the main thread;
/// the caller (AppViewModel) hops to the main actor when updating UI state.
private final class FileDownloader: NSObject, URLSessionDownloadDelegate {
    private var session: URLSession!
    private var continuation: CheckedContinuation<DownloadedFile, Error>?
    private var progressHandler: ((Int64, Int64?) -> Void)?
    private var pendingResult: Result<DownloadedFile, Error>?
    private var fileExtension = "bin"
    private var hasFinished = false

    override init() {
        super.init()
        let configuration = URLSessionConfiguration.ephemeral
        configuration.timeoutIntervalForRequest = 30
        configuration.timeoutIntervalForResource = 300
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        configuration.httpCookieStorage = nil
        configuration.httpShouldSetCookies = false
        let queue = OperationQueue()
        queue.maxConcurrentOperationCount = 1
        queue.qualityOfService = .utility
        session = URLSession(configuration: configuration, delegate: self, delegateQueue: queue)
    }

    func download(
        url: String,
        headers: [String: String],
        fileExtension: String,
        onProgress: @escaping (Int64, Int64?) -> Void
    ) async throws -> DownloadedFile {
        guard let requestURL = URL(string: url),
              let scheme = requestURL.scheme?.lowercased(),
              scheme == "https" || scheme == "http" else {
            throw DownloadError.invalidURL
        }
        self.fileExtension = fileExtension.trimmed.isEmpty ? "bin" : fileExtension.trimmed
        var request = URLRequest(url: requestURL, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 30)
        request.httpMethod = "GET"
        let lower = Set(headers.keys.map { $0.lowercased() })
        if !lower.contains("user-agent") {
            request.setValue(HttpClient.uaIOS, forHTTPHeaderField: "User-Agent")
        }
        if !lower.contains("accept") {
            request.setValue("*/*", forHTTPHeaderField: "Accept")
        }
        for (key, value) in headers {
            request.setValue(value, forHTTPHeaderField: key)
        }
        progressHandler = onProgress

        return try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<DownloadedFile, Error>) in
            self.continuation = continuation
            let task = self.session.downloadTask(with: request)
            task.resume()
        }
    }

    func urlSession(
        _ session: URLSession,
        downloadTask: URLSessionDownloadTask,
        didWriteData bytesWritten: Int64,
        totalBytesWritten: Int64,
        totalBytesExpectedToWrite: Int64
    ) {
        if pendingResult != nil { return }
        if totalBytesExpectedToWrite > MediaDownloader.maxBytes || totalBytesWritten > MediaDownloader.maxBytes {
            pendingResult = .failure(DownloadError.tooLarge)
            downloadTask.cancel()
            return
        }
        let total: Int64? = totalBytesExpectedToWrite > 0 ? totalBytesExpectedToWrite : nil
        progressHandler?(totalBytesWritten, total)
    }

    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard pendingResult == nil else { return }
        guard let http = downloadTask.response as? HTTPURLResponse else {
            pendingResult = .failure(DownloadError.invalidResponse)
            return
        }
        guard (200..<300).contains(http.statusCode) else {
            pendingResult = .failure(DownloadError.badStatus(http.statusCode))
            return
        }
        let rawType = (http.value(forHTTPHeaderField: "Content-Type") ?? "").lowercased()
        let mime = rawType.components(separatedBy: ";").first?.trimmed ?? ""
        if mime.hasPrefix("text/") || mime.contains("html") || mime.contains("json") {
            pendingResult = .failure(DownloadError.invalidContent(mime.isEmpty ? "未知类型" : mime))
            return
        }

        let destination = FileManager.default.temporaryDirectory
            .appendingPathComponent("linksaver-\(UUID().uuidString).\(fileExtension)")
        do {
            try? FileManager.default.removeItem(at: destination)
            try FileManager.default.copyItem(at: location, to: destination)
            let attributes = try FileManager.default.attributesOfItem(atPath: destination.path)
            let size = (attributes[.size] as? NSNumber)?.int64Value ?? 0
            guard size > 0 else {
                try? FileManager.default.removeItem(at: destination)
                pendingResult = .failure(DownloadError.emptyFile)
                return
            }
            guard size <= MediaDownloader.maxBytes else {
                try? FileManager.default.removeItem(at: destination)
                pendingResult = .failure(DownloadError.tooLarge)
                return
            }
            pendingResult = .success(DownloadedFile(fileURL: destination, bytes: size, contentType: mime))
        } catch {
            pendingResult = .failure(DownloadError.saveFailed(error.localizedDescription))
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        if let result = pendingResult {
            finish(result)
        } else if let error {
            finish(.failure(error))
        } else {
            finish(.failure(DownloadError.invalidResponse))
        }
    }

    private func finish(_ result: Result<DownloadedFile, Error>) {
        guard !hasFinished else { return }
        hasFinished = true
        let callback = continuation
        continuation = nil
        progressHandler = nil
        session.finishTasksAndInvalidate()
        callback?.resume(with: result)
    }
}
